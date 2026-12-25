package cc.skysparkle.matewave.coach

import android.app.Application
import cc.skysparkle.matewave.R
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

/**
 * Runs the coach chat: the model checks the board with tools, writes a draft, then reviews the
 * draft once against the board and engine before it is returned. Shared by the Coach screen and
 * the training arena.
 */
object CoachChat {

    private const val MAX_MAIN_CALLS = 5
    private const val MAX_TOTAL_CALLS = 8

    suspend fun answer(
        context: Application,
        baseUrl: String,
        model: String,
        apiKey: String,
        dossier: CoachDossier,
        ply: Int,
        system: String,
        prompt: String
    ): String {
        val res = context.resources
        val tools = CoachTools.definitions()
        val messages = ArrayList<JSONObject>()
        messages.add(CoachClient.message("system", system))
        messages.add(CoachClient.message("user", prompt))
        var calls = 0
        suspend fun step(): Result<CoachClient.Turn> {
            calls++
            val result = CoachClient.turn(baseUrl, model, apiKey, messages, tools, temperature = 0.7, res = res)
            // A cancelled question (the player asked again) must stop here, not update the chat.
            val error = result.exceptionOrNull()
            if (error is CancellationException) throw error
            return result
        }
        var draft = ""
        while (calls < MAX_MAIN_CALLS) {
            val turn = step().getOrElse { error ->
                return context.getString(
                    R.string.coach_text_err_answer,
                    error.message ?: context.getString(R.string.coach_text_err_network)
                )
            }
            if (turn.toolCalls.isEmpty()) {
                draft = turn.content
                break
            }
            messages.add(CoachClient.assistantToolMessage(turn.content, turn.toolCalls))
            for (call in turn.toolCalls) {
                messages.add(CoachClient.toolMessage(call, CoachTools.run(dossier, ply, call.name, call.arguments)))
            }
        }
        if (draft.isBlank()) {
            return context.getString(R.string.coach_text_err_answer, context.getString(R.string.coach_text_err_network))
        }
        // Self-review: fix any unchecked claim before the answer reaches the player.
        messages.add(CoachClient.message("assistant", draft))
        messages.add(CoachClient.message("user", CoachPrompts.selfReviewPrompt()))
        var reviewed = ""
        while (calls < MAX_TOTAL_CALLS) {
            val turn = step().getOrElse { return draft }
            if (turn.toolCalls.isEmpty()) {
                reviewed = turn.content
                break
            }
            messages.add(CoachClient.assistantToolMessage(turn.content, turn.toolCalls))
            for (call in turn.toolCalls) {
                messages.add(CoachClient.toolMessage(call, CoachTools.run(dossier, ply, call.name, call.arguments)))
            }
        }
        return reviewed.takeIf { it.isNotBlank() } ?: draft
    }
}
