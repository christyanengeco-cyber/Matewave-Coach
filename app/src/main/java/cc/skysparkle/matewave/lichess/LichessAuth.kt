package cc.skysparkle.matewave.lichess

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URL
import java.net.URLEncoder
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.net.ssl.HttpsURLConnection

/**
 * "Log in with Lichess": the OAuth authorization code flow with PKCE, as Lichess documents it for
 * public apps (no registration, no client secret). The browser shows Lichess's own page, so the
 * password never passes through the app. The access token is kept encrypted with a key from the
 * Android keystore and never leaves the device (it is not part of backups).
 */
object LichessAuth {
    const val CLIENT_ID = "matewave"
    const val REDIRECT_URI = "cc.skysparkle.matewave://lichess-auth"
    private const val BASE = "https://lichess.org"

    /** What the app asks for: play and challenges, puzzles, and following players. */
    private val SCOPES = listOf(
        "board:play", "challenge:read", "challenge:write",
        "puzzle:read", "puzzle:write", "follow:read", "follow:write"
    )

    private const val PREFS = "lichess_auth"
    private const val KEY_TOKEN = "token"
    private const val KEY_USER = "user"
    private const val KEY_VERIFIER = "pkce_verifier"
    private const val KEY_STATE = "pkce_state"
    private const val KEY_ALIAS = "matewave_lichess_token"

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Opens Lichess's sign-in page in the browser; the answer comes back through [handleRedirect]. */
    fun startSignIn(context: Context) {
        val intent = Intent(Intent.ACTION_VIEW, authorizeUri(context)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    /** The Lichess page that asks the player to allow the app; a new sign-in each call. */
    fun authorizeUri(context: Context): Uri {
        val random = SecureRandom()
        val verifier = base64Url(ByteArray(64).also(random::nextBytes))
        val state = base64Url(ByteArray(16).also(random::nextBytes))
        val challenge = base64Url(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))
        prefs(context).edit().putString(KEY_VERIFIER, verifier).putString(KEY_STATE, state).apply()
        val uri = Uri.parse("$BASE/oauth").buildUpon()
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("client_id", CLIENT_ID)
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("scope", SCOPES.joinToString(" "))
            .appendQueryParameter("state", state)
            .build()
        return uri
    }

    fun isRedirect(uri: Uri?): Boolean =
        uri != null && uri.scheme == "cc.skysparkle.matewave" && uri.host == "lichess-auth"

    /**
     * Finishes the sign-in from the page Lichess sent the browser back to. Returns the user name
     * on success, null if the sign-in was cancelled or did not match the one started here.
     */
    suspend fun handleRedirect(context: Context, uri: Uri): String? {
        val p = prefs(context)
        val expectedState = p.getString(KEY_STATE, null) ?: return null
        val verifier = p.getString(KEY_VERIFIER, null) ?: return null
        p.edit().remove(KEY_STATE).remove(KEY_VERIFIER).apply()
        if (uri.getQueryParameter("state") != expectedState) return null
        val code = uri.getQueryParameter("code") ?: return null
        val token = exchange(code, verifier) ?: return null
        saveToken(context, token)
        val user = runCatching { LichessClient.account(context) }.getOrNull()
        if (user == null) {
            clearLocal(context)
            return null
        }
        p.edit().putString(KEY_USER, user.username).apply()
        return user.username
    }

    private suspend fun exchange(code: String, verifier: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val conn = URL("$BASE/api/token").openConnection() as HttpsURLConnection
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.connectTimeout = 10_000
            conn.readTimeout = 15_000
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            conn.setRequestProperty("User-Agent", LichessClient.USER_AGENT)
            val body = listOf(
                "grant_type" to "authorization_code",
                "code" to code,
                "code_verifier" to verifier,
                "redirect_uri" to REDIRECT_URI,
                "client_id" to CLIENT_ID
            ).joinToString("&") { (k, v) -> k + "=" + URLEncoder.encode(v, "UTF-8") }
            conn.outputStream.use { it.write(body.toByteArray()) }
            try {
                if (conn.responseCode != 200) return@runCatching null
                val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                json.optString("access_token").takeIf { it.isNotEmpty() }
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    /** Signs out here and revokes the token on Lichess. */
    suspend fun signOut(context: Context) {
        runCatching { LichessClient.delete(context, "/api/token") }
        clearLocal(context)
    }

    private fun clearLocal(context: Context) {
        prefs(context).edit().remove(KEY_TOKEN).remove(KEY_USER).apply()
    }

    /** The Lichess user name of the signed-in player, or null. */
    fun username(context: Context): String? =
        prefs(context).getString(KEY_USER, null)?.takeIf { prefs(context).contains(KEY_TOKEN) }

    fun signedIn(context: Context): Boolean = username(context) != null

    fun token(context: Context): String? {
        val stored = prefs(context).getString(KEY_TOKEN, null) ?: return null
        return runCatching { decrypt(stored) }.getOrNull()
    }

    /** The token no longer works (revoked on Lichess or expired): sign out locally. */
    fun onUnauthorized(context: Context) {
        clearLocal(context)
        LichessAccount.onSignedOut()
    }

    private fun saveToken(context: Context, token: String) {
        prefs(context).edit().putString(KEY_TOKEN, encrypt(token)).apply()
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val data = cipher.iv + cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(data, Base64.NO_WRAP)
    }

    private fun decrypt(stored: String): String {
        val data = Base64.decode(stored, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, data, 0, 12))
        return String(cipher.doFinal(data, 12, data.size - 12), Charsets.UTF_8)
    }

    private fun base64Url(bytes: ByteArray): String =
        Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
}
