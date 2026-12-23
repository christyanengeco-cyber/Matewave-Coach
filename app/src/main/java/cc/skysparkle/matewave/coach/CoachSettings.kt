package cc.skysparkle.matewave.coach

import android.content.Context

/**
 * Non-secret coach settings. The API key itself lives encrypted in [CoachSecrets]; here are the
 * endpoint, model and the player's consent to send game dossiers to the AI.
 */
object CoachSettings {
    private const val PREFS = "coach_settings"
    private const val KEY_BASE_URL = "base_url"
    private const val KEY_MODEL = "model"
    private const val KEY_CLOUD = "cloud_enabled"

    const val DEFAULT_BASE_URL = "https://tokenharbor.ai/v1"
    const val DEFAULT_MODEL = "deepseek-v4.1-flash-1214"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun baseUrl(context: Context): String =
        prefs(context).getString(KEY_BASE_URL, DEFAULT_BASE_URL)?.takeIf { it.isNotBlank() } ?: DEFAULT_BASE_URL

    fun setBaseUrl(context: Context, value: String) {
        prefs(context).edit().putString(KEY_BASE_URL, value.trim()).apply()
    }

    fun model(context: Context): String =
        prefs(context).getString(KEY_MODEL, DEFAULT_MODEL)?.takeIf { it.isNotBlank() } ?: DEFAULT_MODEL

    fun setModel(context: Context, value: String) {
        prefs(context).edit().putString(KEY_MODEL, value.trim()).apply()
    }

    /** The player allows game dossiers to be sent to the AI endpoint. Off until turned on. */
    fun cloudEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_CLOUD, false)

    fun setCloudEnabled(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_CLOUD, value).apply()
    }

    fun apiKey(context: Context): String? = CoachSecrets.load(context)

    fun saveApiKey(context: Context, apiKey: String) = CoachSecrets.save(context, apiKey)

    fun clearApiKey(context: Context) = CoachSecrets.clear(context)

    fun hasApiKey(context: Context): Boolean = CoachSecrets.has(context)

    /** AI features can run: consent given, key saved, endpoint and model filled in. */
    fun isReady(context: Context): Boolean =
        cloudEnabled(context) && hasApiKey(context) &&
            baseUrl(context).startsWith("https://") && model(context).isNotBlank()
}
