package cc.skysparkle.matewave.coach

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/**
 * Minimal client for an OpenAI-compatible `chat/completions` endpoint (TokenHarbor by default).
 * The API key is only put in the Authorization header; it is never logged or included in errors.
 */
object CoachClient {

    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 90_000

    /** Builds the completions URL from a base URL such as `https://tokenharbor.ai/v1`. */
    fun endpoint(baseUrl: String): String {
        val trimmed = baseUrl.trim().trimEnd('/')
        return if (trimmed.endsWith("/chat/completions")) trimmed else "$trimmed/chat/completions"
    }

    suspend fun complete(
        baseUrl: String,
        model: String,
        apiKey: String,
        messages: List<CoachMessage>,
        temperature: Double = 0.3
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(apiKey.isNotBlank()) { "Add your API key in Coach settings first." }
            require(model.isNotBlank()) { "Set a model name in Coach settings first." }
            val url = endpoint(baseUrl)
            require(url.startsWith("https://")) { "The base URL must start with https://" }

            val body = JSONObject().apply {
                put("model", model.trim())
                put("temperature", temperature)
                put("stream", false)
                put("messages", JSONArray().apply {
                    for (message in messages) {
                        put(JSONObject().apply {
                            put("role", message.role)
                            put("content", message.content)
                        })
                    }
                })
            }.toString()

            val connection = URL(url).openConnection() as HttpsURLConnection
            try {
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.connectTimeout = CONNECT_TIMEOUT_MS
                connection.readTimeout = READ_TIMEOUT_MS
                connection.setRequestProperty("Content-Type", "application/json")
                connection.setRequestProperty("Accept", "application/json")
                connection.setRequestProperty("Authorization", "Bearer ${apiKey.trim()}")
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }

                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                if (code !in 200..299) {
                    val detail = runCatching {
                        JSONObject(text).optJSONObject("error")?.optString("message")
                    }.getOrNull()?.takeIf { it.isNotBlank() }
                    throw IllegalStateException(detail?.take(300) ?: "The API answered with HTTP $code.")
                }
                val content = JSONObject(text)
                    .optJSONArray("choices")?.optJSONObject(0)
                    ?.optJSONObject("message")?.optString("content").orEmpty()
                if (content.isBlank()) throw IllegalStateException("The API returned an empty answer.")
                content
            } finally {
                connection.disconnect()
            }
        }
    }
}
