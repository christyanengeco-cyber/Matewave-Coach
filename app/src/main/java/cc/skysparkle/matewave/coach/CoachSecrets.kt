package cc.skysparkle.matewave.coach

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The coach API key encrypted with an AES/GCM key from the Android KeyStore, the same way the
 * Lichess token is kept. The preference holds only ciphertext and never leaves the device
 * (it is in Backup.DEVICE_ONLY).
 */
object CoachSecrets {
    private const val PREFS = "coach_secrets"
    private const val KEY_API = "api_key"
    private const val KEY_ALIAS = "matewave_coach_api_key"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun save(context: Context, apiKey: String) {
        val key = apiKey.trim()
        if (key.isEmpty()) {
            prefs(context).edit().remove(KEY_API).apply()
            return
        }
        val encrypted = runCatching { encrypt(key) }.getOrNull() ?: return
        prefs(context).edit().putString(KEY_API, encrypted).apply()
    }

    fun load(context: Context): String? {
        val stored = prefs(context).getString(KEY_API, null) ?: return null
        return runCatching { decrypt(stored) }.getOrNull()
    }

    fun clear(context: Context) {
        prefs(context).edit().remove(KEY_API).apply()
    }

    fun has(context: Context): Boolean = prefs(context).contains(KEY_API)

    private fun secretKey(): SecretKey {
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
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val data = cipher.iv + cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(data, Base64.NO_WRAP)
    }

    private fun decrypt(stored: String): String {
        val data = Base64.decode(stored, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, data, 0, 12))
        return String(cipher.doFinal(data, 12, data.size - 12), Charsets.UTF_8)
    }
}
