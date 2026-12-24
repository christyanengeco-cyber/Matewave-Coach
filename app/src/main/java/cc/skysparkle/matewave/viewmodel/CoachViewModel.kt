package cc.skysparkle.matewave.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cc.skysparkle.matewave.R
import cc.skysparkle.matewave.analysis.GameReview
import cc.skysparkle.matewave.analysis.PositionScore
import cc.skysparkle.matewave.analysis.ReviewAnalyzer
import cc.skysparkle.matewave.analysis.ReviewSource
import cc.skysparkle.matewave.coach.CoachChatMessage
import cc.skysparkle.matewave.coach.CoachClient
import cc.skysparkle.matewave.coach.CoachDossier
import cc.skysparkle.matewave.coach.CoachDossierBuilder
import cc.skysparkle.matewave.coach.CoachPrompts
import cc.skysparkle.matewave.coach.CoachSettings
import cc.skysparkle.matewave.coach.CoachTemplates
import cc.skysparkle.matewave.coach.CoachTools
import cc.skysparkle.matewave.coach.PgnImport
import cc.skysparkle.matewave.coach.local.LocalCoachModel
import cc.skysparkle.matewave.engine.Board
import cc.skysparkle.matewave.lichess.LichessCloud
import cc.skysparkle.matewave.openings.OpeningBook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * State of the Coach screen: one imported or reviewed game, Stockfish's facts (via the dossier),
 * the offline template comments and the chat with the coach.
 */
class CoachViewModel(app: Application) : AndroidViewModel(app) {

    data class CoachUiState(
        val analyzing: Boolean = false,
        val progress: Float = 0f,
        val review: GameReview? = null,
        val dossier: CoachDossier? = null,
        val error: String? = null,
        val comments: Map<Int, String> = emptyMap(),
        val offlineSummary: String = "",
        val selectedPly: Int? = null,
        val chat: List<CoachChatMessage> = emptyList(),
        val chatBusy: Boolean = false
    ) {
        val summary: String
            get() = offlineSummary.takeIf { it.isNotBlank() }
                ?: dossier?.let { CoachTemplates.summary(it) }
                ?: ""
    }

    private val _state = MutableStateFlow(CoachUiState())
    val state: StateFlow<CoachUiState> = _state

    private fun str(id: Int, vararg args: Any): String =
        getApplication<Application>().getString(id, *args)

    /** Language name for the AI answers, e.g. "Portuguese" on a Portuguese phone. */
    private fun answerLanguage(): String {
        val tag = getApplication<Application>().resources.configuration.locales[0]
        return runCatching {
            java.util.Locale.forLanguageTag(tag.language).getDisplayLanguage(java.util.Locale.ENGLISH)
        }.getOrDefault("English").takeIf { it.isNotBlank() } ?: "English"
    }

    private var analysisJob: Job? = null
    private var syncJob: Job? = null
    private var chatJob: Job? = null

    /** Parses a pasted PGN and reviews it with Stockfish, filling comments as each move is scored. */
    fun importPgn(text: String) {
        if (text.isBlank()) {
            _state.update { it.copy(error = str(R.string.coach_pgn_empty)) }
            return
        }
        analysisJob?.cancel()
        syncJob?.cancel()
        chatJob?.cancel()
        _state.value = CoachUiState(analyzing = true)
        val imported = try {
            PgnImport.parse(text, getApplication<Application>().resources)
        } catch (e: IllegalArgumentException) {
            _state.update { it.copy(analyzing = false, error = e.message ?: str(R.string.coach_text_err_read_pgn)) }
            return
        }
        val meta = imported.meta
        val source = ReviewSource(
            startBoard = imported.startBoard,
            sans = imported.sans,
            finalStatus = imported.finalStatus,
            timedOutSide = imported.timedOutSide,
            resignedSide = imported.resignedSide,
            whiteName = meta.white,
            blackName = meta.black,
            key = "pgn:${text.hashCode()}:${imported.moves.size}"
        )
        analyze(source, imported)
    }

    /** Loads a reviewed game for the coach; starts over when it is another game or first load. */
    fun openReview(review: GameReview) {
        analysisJob?.cancel()
        syncJob?.cancel()
        chatJob?.cancel()
        val dossier = CoachDossierBuilder.from(review)
        _state.value = CoachUiState(
            analyzing = !review.done,
            progress = if (review.done) 1f else review.progress,
            review = review,
            dossier = dossier,
            comments = templateComments(dossier),
            offlineSummary = offlineSummary(dossier)
        )
    }

    /**
     * Keeps the coach in step with the review screen: a newer [review] of the same game updates
     * the dossier and comments (even before the review ends) without losing the chat.
     */
    fun syncReview(review: GameReview) {
        val current = _state.value
        if (current.review === review) return
        if (!sameGame(current.review, review)) {
            openReview(review)
            return
        }
        syncJob?.cancel()
        syncJob = viewModelScope.launch {
            val built = withContext(Dispatchers.Default) {
                val dossier = CoachDossierBuilder.from(review)
                Triple(dossier, templateComments(dossier), offlineSummary(dossier))
            }
            _state.update { state ->
                if (!sameGame(state.review, review)) return@update state
                state.copy(
                    analyzing = !review.done,
                    progress = if (review.done) 1f else review.progress,
                    review = review,
                    dossier = built.first,
                    comments = built.second,
                    offlineSummary = built.third
                )
            }
        }
    }

    private fun sameGame(a: GameReview?, b: GameReview): Boolean =
        a != null &&
            a.startBoard.toFen() == b.startBoard.toFen() &&
            a.sans == b.sans &&
            a.whiteName == b.whiteName &&
            a.blackName == b.blackName &&
            a.finalStatus == b.finalStatus

    private fun analyze(source: ReviewSource, imported: PgnImport.ImportedGame?) {
        val context = getApplication<Application>()
        val analyzer = ReviewAnalyzer(source) { OpeningBook.bookDepth(it) }
        analysisJob = viewModelScope.launch {
            var misses = 0
            val cloud: suspend (Board) -> PositionScore? = { board ->
                if (misses >= 2) {
                    null
                } else {
                    LichessCloud.score(context, board).also { if (it == null) misses++ else misses = 0 }
                }
            }
            try {
                analyzer.run(cloud) { review ->
                    val built = withContext(Dispatchers.Default) {
                        val dossier = CoachDossierBuilder.from(review, imported)
                        Triple(dossier, templateComments(dossier), offlineSummary(dossier))
                    }
                    _state.update {
                        it.copy(
                            analyzing = !review.done,
                            progress = if (review.done) 1f else review.progress,
                            review = review,
                            dossier = built.first,
                            comments = built.second,
                            offlineSummary = built.third
                        )
                    }
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _state.update { it.copy(analyzing = false, error = e.message ?: str(R.string.coach_text_err_review)) }
            }
        }
    }

    private var localModel: LocalCoachModel? = null

    private fun localModel(): LocalCoachModel? {
        localModel?.let { return it }
        return LocalCoachModel.fromAsset(getApplication())?.also { localModel = it }
    }

    private fun templateComments(dossier: CoachDossier): Map<Int, String> {
        val model = localModel()
        val res = getApplication<Application>().resources
        return dossier.moves.associate { it.ply to (model?.comment(it) ?: CoachTemplates.comment(it, res)) }
    }

    private fun offlineSummary(dossier: CoachDossier): String =
        localModel()?.summary(dossier) ?: CoachTemplates.summary(dossier, getApplication<Application>().resources)

    /** Selects a move for the chat; the conversation history stays across moves. */
    fun selectMove(ply: Int?) {
        _state.update { it.copy(selectedPly = ply) }
    }

    /** Asks a question about the selected move. Without a key/review it answers from the template. */
    fun ask(question: String) {
        val state = _state.value
        val dossier = state.dossier ?: return
        val ply = state.selectedPly ?: return
        val text = question.trim()
        if (text.isEmpty()) return
        val context = getApplication<Application>()
        val withQuestion = state.chat + CoachChatMessage(true, text, ply)
        if (!CoachSettings.isReady(context)) {
            val move = dossier.moveAt(ply)
            val model = localModel()
            val answer = when {
                move == null -> context.getString(R.string.coach_text_select_move)
                model != null -> model.chatAnswer(move)
                else -> CoachTemplates.chatAnswer(move, context.resources) +
                    " " + context.getString(R.string.coach_text_offline_suffix)
            }
            _state.update { it.copy(chat = withQuestion + CoachChatMessage(false, answer, ply)) }
            return
        }
        val apiKey = CoachSettings.apiKey(context)
        if (apiKey.isNullOrBlank()) {
            _state.update {
                it.copy(chat = withQuestion + CoachChatMessage(false, context.getString(R.string.coach_text_err_no_key), ply))
            }
            return
        }
        chatJob?.cancel()
        _state.update { it.copy(chat = withQuestion, chatBusy = true) }
        val baseUrl = CoachSettings.baseUrl(context)
        val model = CoachSettings.model(context)
        val history = state.chat
        val system = CoachPrompts.system(answerLanguage())
        val prompt = CoachPrompts.chatPrompt(dossier, ply, text, history)
        chatJob = viewModelScope.launch {
            val answer = coachAnswer(context, baseUrl, model, apiKey, dossier, ply, system, prompt)
            _state.update { it.copy(chatBusy = false, chat = it.chat + CoachChatMessage(false, answer, ply)) }
        }
    }

    /**
     * Runs the coach chat: the model checks the board with tools, writes a draft, then reviews the
     * draft once against the board and engine before it is returned.
     */
    private suspend fun coachAnswer(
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
            return CoachClient.turn(baseUrl, model, apiKey, messages, tools, temperature = 0.7, res = res)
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

    private companion object {
        const val MAX_MAIN_CALLS = 5
        const val MAX_TOTAL_CALLS = 8
    }
}
