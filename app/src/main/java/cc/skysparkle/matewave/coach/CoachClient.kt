package cc.skysparkle.matewave.coach

import android.content.res.Resources
import cc.skysparkle.matewave.R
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

    data class ToolCall(val id: String, val name: String, val arguments: String)

    data class Turn(
        val content: String,
        val toolCalls: List<ToolCall> = emptyList(),
        /** Hidden reasoning of a thinking model; sent back with tool calls when present. */
        val reasoning: String? = null
    )

    private class ApiError(val httpCode: Int, message: String) : IllegalStateException(message)

    /** Builds the completions URL from a base URL such as `https://tokenharbor.ai/v1`. */
    fun endpoint(baseUrl: String): String {
        val trimmed = baseUrl.trim().trimEnd('/')
        return if (trimmed.endsWith("/chat/completions")) trimmed else "$trimmed/chat/completions"
    }

    /** One-shot completion with no tools, used for the game review JSON. */
    suspend fun complete(
        baseUrl: String,
        model: String,
        apiKey: String,
        messages: List<CoachMessage>,
        temperature: Double = 0.3,
        res: Resources? = null
    ): Result<String> = turn(
        baseUrl, model, apiKey,
        messages.map { msg -> message(msg.role, msg.content) },
        tools = null, temperature = temperature, res = res
    ).mapCatching { reply ->
        if (reply.content.isBlank()) {
            throw IllegalStateException(coachText(res, R.string.coach_text_empty_answer, "The API returned an empty answer."))
        }
        reply.content
    }

    /** One chat turn with optional tools; the caller runs the tool calls and asks again. */
    suspend fun turn(
        baseUrl: String,
        model: String,
        apiKey: String,
        messages: List<JSONObject>,
        tools: JSONArray? = null,
        temperature: Double = 0.3,
        reasoningEffort: String? = null,
        res: Resources? = null
    ): Result<Turn> = withContext(Dispatchers.IO) {
        runCatching {
            require(apiKey.isNotBlank()) {
                coachText(res, R.string.coach_text_api_key_missing, "Add your API key in Coach settings first.")
            }
            require(model.isNotBlank()) {
                coachText(res, R.string.coach_text_model_missing, "Set a model name in Coach settings first.")
            }
            val url = endpoint(baseUrl)
            require(url.startsWith("https://")) {
                coachText(res, R.string.coach_text_https_required, "The base URL must start with https://")
            }
            val body = JSONObject().apply {
                put("model", model.trim())
                put("temperature", temperature)
                put("stream", false)
                if (reasoningEffort != null) {
                    // Live chat asks for the model's reasoning at this effort; the provider default applies otherwise.
                    put("reasoning_effort", reasoningEffort)
                } else {
                    // Coach answers are short and tool-checked; no need to pay for hidden reasoning tokens.
                    put("thinking", JSONObject().put("type", "disabled"))
                }
                put("messages", JSONArray(messages))
                if (tools != null) {
                    put("tools", tools)
                    put("tool_choice", "auto")
                }
            }
            val text = try {
                post(url, body, apiKey, res)
            } catch (e: ApiError) {
                // Some proxies reject the thinking switch with a 400; retry once without it.
                if (e.httpCode == 400 || e.httpCode == 422) {
                    body.remove("thinking")
                    body.remove("reasoning_effort")
                    try {
                        post(url, body, apiKey, res)
                    } catch (second: ApiError) {
                        throw IllegalStateException(second.message)
                    }
                } else {
                    throw e
                }
            }
            parseTurn(text, res)
        }
    }

    private fun post(url: String, body: JSONObject, apiKey: String, res: Resources?): String {
        val connection = URL(url).openConnection() as HttpsURLConnection
        try {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("Authorization", "Bearer ${apiKey.trim()}")
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }

            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val detail = runCatching {
                    JSONObject(text).optJSONObject("error")?.optString("message")
                }.getOrNull()?.takeIf { it.isNotBlank() }
                throw ApiError(
                    code,
                    detail?.take(300) ?: coachText(res, R.string.coach_text_http_error, "The API answered with HTTP %1\$d.", code)
                )
            }
            return text
        } finally {
            connection.disconnect()
        }
    }

    private fun parseTurn(text: String, res: Resources?): Turn {
        val message = JSONObject(text)
            .optJSONArray("choices")?.optJSONObject(0)
            ?.optJSONObject("message")
        val raw = message?.optString("content").orEmpty()
        val content = if (raw == "null") "" else raw.trim()
        val calls = ArrayList<ToolCall>()
        val array = message?.optJSONArray("tool_calls")
        if (array != null) {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val function = item.optJSONObject("function") ?: continue
                val name = function.optString("name").takeIf { it.isNotBlank() } ?: continue
                val arguments = function.optString("arguments").takeIf { it.isNotBlank() } ?: "{}"
                calls.add(ToolCall(item.optString("id").takeIf { it.isNotBlank() } ?: "call_$i", name, arguments))
            }
        }
        if (content.isEmpty() && calls.isEmpty()) {
            throw IllegalStateException(coachText(res, R.string.coach_text_empty_answer, "The API returned an empty answer."))
        }
        val rawReasoning = message?.optString("reasoning_content")?.takeIf { it.isNotBlank() }
            ?: message?.optString("reasoning").orEmpty()
        val reasoning = if (rawReasoning == "null") "" else rawReasoning
        return Turn(content, calls, reasoning.takeIf { it.isNotBlank() })
    }

    fun message(role: String, content: String, reasoning: String? = null): JSONObject =
        JSONObject().put("role", role).put("content", content).apply {
            if (reasoning != null) put("reasoning_content", reasoning)
        }

    /** Assistant message that requested [calls]; sent back so the model can read the tool results. */
    fun assistantToolMessage(content: String, calls: List<ToolCall>, reasoning: String? = null): JSONObject =
        JSONObject().apply {
            put("role", "assistant")
            put("content", content)
            if (reasoning != null) put("reasoning_content", reasoning)
            put("tool_calls", JSONArray().apply {
                for (call in calls) {
                    put(JSONObject().apply {
                        put("id", call.id)
                        put("type", "function")
                        put("function", JSONObject().put("name", call.name).put("arguments", call.arguments))
                    })
                }
            })
        }

    fun toolMessage(call: ToolCall, content: String): JSONObject =
        JSONObject().put("role", "tool").put("tool_call_id", call.id).put("content", content)
}
