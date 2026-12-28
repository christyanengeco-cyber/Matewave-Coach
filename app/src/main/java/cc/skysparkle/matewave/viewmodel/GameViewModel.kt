package cc.skysparkle.matewave.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cc.skysparkle.matewave.ai.AiDifficulty
import cc.skysparkle.matewave.ai.ChessAI
import cc.skysparkle.matewave.ai.MaiaAI
import cc.skysparkle.matewave.ai.OpponentLevel
import cc.skysparkle.matewave.analysis.AnalysisSettings
import cc.skysparkle.matewave.analysis.MoveClassifier
import cc.skysparkle.matewave.analysis.MoveMark
import cc.skysparkle.matewave.analysis.PositionScore
import cc.skysparkle.matewave.analysis.Stockfish
import cc.skysparkle.matewave.audio.SoundManager
import cc.skysparkle.matewave.clock.ClockState
import cc.skysparkle.matewave.clock.GameClock
import cc.skysparkle.matewave.clock.TimeControl
import cc.skysparkle.matewave.coach.CoachChat
import cc.skysparkle.matewave.coach.CoachChatMessage
import cc.skysparkle.matewave.coach.CoachDossierBuilder
import cc.skysparkle.matewave.coach.CoachModePrefs
import cc.skysparkle.matewave.coach.CoachModeSettings
import cc.skysparkle.matewave.coach.CoachPrompts
import cc.skysparkle.matewave.coach.CoachSettings
import cc.skysparkle.matewave.coach.CoachTemplates
import cc.skysparkle.matewave.coach.VsCoachFeedback
import cc.skysparkle.matewave.coach.VsCoachHistory
import cc.skysparkle.matewave.coach.VsCoachNote
import cc.skysparkle.matewave.data.FriendsStore
import cc.skysparkle.matewave.data.GameSaveStore
import cc.skysparkle.matewave.data.LocalGameStore
import cc.skysparkle.matewave.data.SavedLocalGame
import cc.skysparkle.matewave.data.Profile
import cc.skysparkle.matewave.R
import cc.skysparkle.matewave.data.ProfileStore
import cc.skysparkle.matewave.data.SavedGame
import cc.skysparkle.matewave.engine.Board
import cc.skysparkle.matewave.engine.ChessEngine
import cc.skysparkle.matewave.engine.GameStatus
import cc.skysparkle.matewave.engine.Move
import cc.skysparkle.matewave.engine.Notation
import cc.skysparkle.matewave.engine.PieceColor
import cc.skysparkle.matewave.engine.PieceType
import cc.skysparkle.matewave.engine.opposite
import cc.skysparkle.matewave.network.ConnectionState
import cc.skysparkle.matewave.network.ConnectionTransport
import cc.skysparkle.matewave.network.GameMessage
import cc.skysparkle.matewave.network.NetworkLog
import cc.skysparkle.matewave.network.NetworkMetrics
import cc.skysparkle.matewave.network.PeerLimits
import cc.skysparkle.matewave.network.TransportType
import cc.skysparkle.matewave.puzzles.Puzzle
import cc.skysparkle.matewave.security.DeviceKeys
import cc.skysparkle.matewave.security.KnownPeers
import cc.skysparkle.matewave.security.SessionAuth
import cc.skysparkle.matewave.security.TrustResult
import cc.skysparkle.matewave.settings.Haptics
import cc.skysparkle.matewave.spectate.MAX_SPECTATORS
import cc.skysparkle.matewave.spectate.SpectatorAdvert
import cc.skysparkle.matewave.spectate.SpectatorBroadcaster
import cc.skysparkle.matewave.spectate.SpectatorClock
import cc.skysparkle.matewave.spectate.SpectatorHub
import cc.skysparkle.matewave.spectate.SpectatorPlayer
import cc.skysparkle.matewave.spectate.SpectatorResult
import cc.skysparkle.matewave.spectate.SpectatorResults
import cc.skysparkle.matewave.spectate.SpectatorSnapshot
import cc.skysparkle.matewave.stats.Stats
import cc.skysparkle.matewave.ui.components.isAcceptableIncomingImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class HandshakeState { DISCONNECTED, TRANSPORT_CONNECTED, AUTHENTICATING, PLAYING }

/** LOCAL: two players taking turns on this device. VS_COACH: against the AI, with a tip after each of my moves. */
enum class GameMode { VS_AI, PUZZLE, VS_PLAYER_NETWORK, LOCAL, VS_COACH }

data class GameUiState(
    val board: Board = Board.startPosition(),
    val selectedSquare: Int? = null,
    val legalTargetsFromSelected: List<Move> = emptyList(),
    /** Position the game started from; [moveSans] are the moves played since. */
    val startBoard: Board = Board.startPosition(),
    /** SAN of every move played since [startBoard], for the move list and opening name. */
    val moveSans: List<String> = emptyList(),
    val status: GameStatus = GameStatus.ONGOING,
    val myColor: PieceColor = PieceColor.WHITE,
    val mode: GameMode = GameMode.VS_AI,

    val gameStarted: Boolean = false,
    val aiDifficulty: AiDifficulty = AiDifficulty.MEDIUM,
    /** Non-null when the computer opponent is the human-like Maia bot at this Elo. */
    val maiaElo: Int? = null,

    val puzzle: Puzzle? = null,
    val puzzleMoveIndex: Int = 0,
    val puzzleSolved: Boolean = false,
    val puzzleFailedAttempt: Boolean = false,
    val puzzleStarted: Boolean = false,
    val puzzleAutoMoving: Boolean = false,
    val puzzleHintFrom: Int? = null,
    val puzzleSolutionRevealed: Boolean = false,
    /** The puzzle path and level (1-based) the puzzle belongs to; null for a puzzle picked by rating. */
    val puzzlePath: cc.skysparkle.matewave.puzzles.PuzzlePath? = null,
    val puzzleLevel: Int = 0,
    val timedOutSide: PieceColor? = null,
    val resignedSide: PieceColor? = null,
    val connectionState: ConnectionState = ConnectionState.DISCONNECTED,

    val opponentUntrusted: Boolean = false,
    val opponentUnverified: Boolean = false,
    val handshake: HandshakeState = HandshakeState.DISCONNECTED,
    val newPeerFingerprint: String? = null,

    val lastMove: Move? = null,
    /** A move set up while the opponent thinks; it is played as soon as it is legal. */
    val premove: Move? = null,
    val pendingPromotion: PendingPromotion? = null,

    val chatMessages: List<ChatEntry> = emptyList(),
    val unreadChatCount: Int = 0,
    val drawOfferSentByMe: Boolean = false,
    val drawOfferFromOpponent: Boolean = false,

    val opponentProfile: Profile? = null,
    val opponentLeft: Boolean = false,
    val rematchOfferedByMe: Boolean = false,
    val opponentNotice: OpponentNotice? = null,
    val opponentLeftMidGame: Boolean = false,
    val rematchOfferFromOpponent: Boolean = false,

    val activeTransport: TransportType? = null,

    /** Spectators watching this LAN game, shown to both players. */
    val spectatorCount: Int = 0,

    /** Stockfish's mark for each of [moveSans], null until that move is analysed. */
    val moveMarks: List<MoveMark?> = emptyList(),

    /** The note shown in the "Vs Coach" card: latest, or first unread with confirm-reading on. */
    val coachNote: VsCoachNote? = null,
    /** Every coach note of the game by ply, for the history dialog. */
    val coachNotes: List<VsCoachNote?> = emptyList(),
    /** Highest ply whose note the player already confirmed reading. */
    val coachReadPly: Int = -1,
    /** Latest ply whose card the player dismissed without confirm-reading. */
    val coachDismissPly: Int = -1,

    /** "Vs Coach": there is a move of mine to take back / a move to restore after undo. */
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    /** White's winning chance (0..100) in the current position, from Stockfish; null until known. */
    val whiteWin: Double? = null,
    /** Engine's best move in SAN for each of [moveSans], from the position before it. */
    val moveBestSans: List<String?> = emptyList()
) {
    /** True when the opponent is the Maia net; below 1100 the weakened classic engine plays. */
    val humanBot: Boolean
        get() = maiaElo != null && maiaElo >= OpponentLevel.MAIA_MIN_ELO
}

data class PendingPromotion(val from: Int, val to: Int)

data class ChatEntry(
    val text: String?,
    val imageBase64: String?,
    val fromMe: Boolean
)

enum class OpponentNotice { DRAW_DECLINED, REMATCH_DECLINED }

/** An unfinished game against the AI that can be continued from the home screen. */
data class ResumeInfo(
    val moveNumber: Int,
    val myTurn: Boolean,
    val myMillis: Long?,
    /** A game between two people on one phone; [myTurn] then means White is to move. */
    val local: Boolean = false
)

/**
 * Game state for every mode: vs AI, puzzles and network play.
 *
 * Network flow: connect, exchange signed profiles with ephemeral ECDH keys, derive a
 * session secret, then send every game message encrypted and authenticated through
 * [SessionAuth]. Incoming messages are handled on the main thread in arrival order.
 */
class GameViewModel : ViewModel() {
    private var appContext: android.content.Context? = null
    private var knownPeers: KnownPeers? = null

    fun init(context: android.content.Context) {
        if (appContext != null) return
        val app = context.applicationContext
        appContext = app
        knownPeers = KnownPeers(app)
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { cc.skysparkle.matewave.openings.OpeningBook.load(app) }
            // Six thousand puzzles: read once in the background so opening a puzzle does not wait.
            runCatching { cc.skysparkle.matewave.puzzles.PuzzleRepository.byId(app, 0) }
            val local = LocalGameStore.load(app)
            withContext(Dispatchers.Main) {
                _localResumable.value = local?.let { localResumeInfoOf(it) }
                _localIsLatest.value = LocalGameStore.latestIsLocal(app)
            }
        }
        scheduleAnalysis()
        // Every finished game goes into "My games".
        viewModelScope.launch {
            var lastStatus = _uiState.value.status
            _uiState.collect { state ->
                val ended = lastStatus == GameStatus.ONGOING && state.status != GameStatus.ONGOING
                lastStatus = state.status
                if (ended) recordHistory(state)
            }
        }
    }

    private fun recordHistory(state: GameUiState) {
        val context = appContext ?: return
        if (state.mode == GameMode.PUZZLE || state.moveSans.isEmpty()) return
        val board = state.board
        val whiteWon: Boolean? = when (state.status) {
            GameStatus.CHECKMATE -> board.sideToMove == PieceColor.BLACK
            GameStatus.RESIGNATION -> state.resignedSide?.let { it == PieceColor.BLACK }
            GameStatus.TIMEOUT -> state.timedOutSide?.let { it == PieceColor.BLACK }
            else -> null
        }
        val decisive = state.status in setOf(GameStatus.CHECKMATE, GameStatus.RESIGNATION, GameStatus.TIMEOUT)
        val result = if (decisive && whiteWon != null) (if (whiteWon) "1-0" else "0-1") else "1/2-1/2"
        val ending = when (state.status) {
            GameStatus.CHECKMATE -> "mate"
            GameStatus.RESIGNATION -> "resign"
            GameStatus.TIMEOUT -> "outoftime"
            GameStatus.STALEMATE -> "stalemate"
            GameStatus.DRAW_REPETITION -> "repetition"
            GameStatus.DRAW_50_MOVES -> "fifty"
            GameStatus.DRAW_MATERIAL -> "material"
            else -> "draw"
        }
        val profile = ProfileStore.get()
        val opponent = when (state.mode) {
            GameMode.VS_AI -> when {
                state.humanBot -> context.getString(R.string.game_maia_name, state.maiaElo ?: OpponentLevel.MAIA_MIN_ELO)
                state.maiaElo != null -> context.getString(R.string.game_ai_name, state.maiaElo.toString())
                else -> context.getString(
                    R.string.game_ai_name,
                    context.getString(cc.skysparkle.matewave.ui.screens.difficultyName(state.aiDifficulty))
                )
            }
            GameMode.VS_COACH -> context.getString(
                R.string.game_ai_name,
                context.getString(cc.skysparkle.matewave.ui.screens.difficultyName(state.aiDifficulty))
            )
            GameMode.LOCAL -> null
            else -> state.opponentProfile?.name ?: context.getString(R.string.game_opponent)
        }
        val opponentRating = when (state.mode) {
            GameMode.VS_AI -> state.maiaElo ?: ProfileStore.aiNominalElo(state.aiDifficulty)
            GameMode.VS_COACH -> ProfileStore.aiNominalElo(state.aiDifficulty)
            GameMode.LOCAL -> null
            // Only a Lichess rating is shown for another player.
            else -> state.opponentProfile?.takeIf { it.rated }?.elo
        }
        val myRating = if (profile.rated) profile.elo else null
        val local = state.mode == GameMode.LOCAL
        val meWhite = state.myColor == PieceColor.WHITE
        val whiteName = if (local) context.getString(R.string.color_white) else if (meWhite) profile.name else opponent ?: "?"
        val blackName = if (local) context.getString(R.string.color_black) else if (meWhite) opponent ?: "?" else profile.name
        val start = state.startBoard
        val entry = cc.skysparkle.matewave.data.HistoryEntry(
            id = "local:" + System.currentTimeMillis(),
            source = when (state.mode) {
                GameMode.VS_AI, GameMode.VS_COACH -> cc.skysparkle.matewave.data.GameSource.AI
                GameMode.LOCAL -> cc.skysparkle.matewave.data.GameSource.LOCAL
                else -> cc.skysparkle.matewave.data.GameSource.NEARBY
            },
            playedAt = System.currentTimeMillis(),
            whiteName = whiteName,
            blackName = blackName,
            whiteRating = if (local) null else if (meWhite) myRating else opponentRating,
            blackRating = if (local) null else if (meWhite) opponentRating else myRating,
            result = result,
            ending = ending,
            myColor = if (local) null else if (meWhite) "white" else "black",
            sans = state.moveSans,
            initialFen = if (Notation.isStandardStart(start)) null else start.toFen(),
            opening = cc.skysparkle.matewave.openings.OpeningBook.openingName(state.moveSans)?.name,
            speed = lastTimeLabel()
        )
        viewModelScope.launch(Dispatchers.IO) { cc.skysparkle.matewave.data.GameHistory.add(context, entry) }
    }

    /** The time control of the game that just ended, e.g. "5+3". */
    private fun lastTimeLabel(): String? {
        val tc = when (_uiState.value.mode) {
            GameMode.LOCAL -> lastLocalTime
            GameMode.VS_AI, GameMode.VS_COACH -> lastVsAiSettings?.third
            else -> lastNetworkTimeControl
        } ?: return null
        if (tc.initialSeconds == Int.MAX_VALUE) return null
        return "${tc.initialSeconds / 60}+${tc.incrementSeconds}"
    }

    private val _uiState = MutableStateFlow(GameUiState())
    val uiState: StateFlow<GameUiState> = _uiState

    /**
     * The game's clock, kept out of [uiState] so its ticks redraw only the clocks. Cleared with
     * every new game state; a new clock shows itself once set up.
     */
    private val _clockState = MutableStateFlow<ClockState?>(null)
    val clockState: StateFlow<ClockState?> = _clockState

    private val _resumable = MutableStateFlow<ResumeInfo?>(null)
    private val _localResumable = MutableStateFlow<ResumeInfo?>(null)
    private val _localIsLatest = MutableStateFlow(false)

    /**
     * The saved game to continue from the home screen, or null: the game against the AI or the
     * one on one phone, whichever was played last.
     */
    val resumable: StateFlow<ResumeInfo?> =
        combine(_resumable, _localResumable, _localIsLatest) { ai, local, localLatest ->
            if (local != null && (localLatest || ai == null)) local else ai
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private var clock: GameClock? = null
    private var clockCollectorJob: Job? = null
    private var transport: ConnectionTransport? = null

    /** Position keys after every move, the start included, for threefold repetition. */
    private val fenHistory = mutableListOf<String>()

    /** UCI of every move since the start, saved so a resumed game keeps its move list. */
    private val moveLog = mutableListOf<String>()

    private var lastVsAiSettings: Triple<AiDifficulty, PieceColor, TimeControl>? = null
    private var lastVsAiMaiaElo: Int? = null
    private var maiaAI: MaiaAI? = null
    private var lastVsAiRandomColor = false
    private var lastLocalTime: TimeControl? = null
    private var aiJob: Job? = null

    /** Seconds the computer may wait before answering, from the setup screen. */
    private var aiDelaySeconds = 0
    private val aiRandom = java.util.Random()

    private var lastNetworkTimeControl: TimeControl? = null
    private var isNetworkHost: Boolean = false
    private var unsubscribeMessages: (() -> Unit)? = null
    private var heartbeat: cc.skysparkle.matewave.network.Heartbeat? = null
    private var connectionWatcher: Job? = null
    private var networkResultRecorded = false
    private var opponentFlagJob: Job? = null
    private var handshakeTimeoutJob: Job? = null
    private var pendingLeave: Pair<Job, ConnectionTransport>? = null
    private var sessionAuth: SessionAuth? = null
    private var ephemeralKeys: java.security.KeyPair? = null
    private var sessionGeneration = 0
    private var networkGameId: String = ""
    private var pendingOpponentImages: Pair<String?, String?>? = null

    // The player picked in the nearby list; whoever answers must be that player.
    private var expectedOpponentUserId: String? = null
    private var currentPly: Int = 0

    // Spectating: the host serves spectators, both players announce the game's tag.
    private var spectators: SpectatorBroadcaster? = null
    private var spectatorWatcher: Job? = null
    private var spectatorCountJob: Job? = null
    private var spectatingDecided = false
    private var spectateTag: String = ""
    private var spectatorPlayers: Pair<SpectatorPlayer, SpectatorPlayer>? = null
    private var spectatorPlayersKey: String = ""
    private var lastSentSpectatorCount = 0

    init {
        if (GameSaveStore.isLoaded()) {
            GameSaveStore.load()?.let { saved -> restoreSaved(saved) }
        } else {
            // Not read yet: read it in the background instead of making the first screen wait.
            val untouched = _uiState.value
            viewModelScope.launch {
                val saved = withContext(Dispatchers.IO) { GameSaveStore.load() } ?: return@launch
                if (_uiState.value === untouched) restoreSaved(saved)
            }
        }
    }

    // region History

    private fun resetHistory(start: Board) {
        fenHistory.clear()
        moveLog.clear()
        fenHistory.add(Notation.positionKey(start))
        coachAnswerCache.clear()
    }

    /**
     * Rebuilds a saved game. The move list is replayed from the start when it was saved;
     * otherwise, or if it does not lead to the saved position, the bare position is used.
     */
    private fun restoreSaved(saved: SavedGame): Boolean {
        val savedBoard = runCatching { Board.fromFen(saved.fen) }.getOrNull() ?: return false
        val difficulty = AiDifficulty.entries.find { it.name == saved.difficultyName } ?: AiDifficulty.MEDIUM
        val myColor = if (saved.myColorWhite) PieceColor.WHITE else PieceColor.BLACK
        val timeControl = TimeControl("", saved.initialSeconds, saved.incrementSeconds)

        var start = Board.startPosition()
        var board = start
        val sans = ArrayList<String>()
        val ucis = ArrayList<String>()
        val keys = arrayListOf(Notation.positionKey(board))
        var lastMove: Move? = null
        var replayed = saved.movesUci.isNotBlank()
        if (replayed) {
            for (uci in saved.movesUci.trim().split(' ')) {
                val move = Notation.fromUci(board, uci)
                if (move == null) { replayed = false; break }
                sans.add(Notation.toSan(board, move))
                board = ChessEngine.applyMove(board, move)
                ucis.add(move.toUci())
                keys.add(Notation.positionKey(board))
                lastMove = move
            }
            if (replayed && Notation.positionKey(board) != Notation.positionKey(savedBoard)) replayed = false
        }
        if (!replayed) {
            start = savedBoard
            board = savedBoard
            sans.clear(); ucis.clear(); keys.clear()
            keys.add(Notation.positionKey(board))
            lastMove = null
        }

        cancelAi()
        disposeClock()
        fenHistory.clear(); fenHistory.addAll(keys)
        moveLog.clear(); moveLog.addAll(ucis)
        lastVsAiSettings = Triple(difficulty, myColor, timeControl)
        lastVsAiMaiaElo = saved.maiaElo
        _clockState.value = null
        _uiState.value = GameUiState(
            board = board,
            startBoard = start,
            moveSans = sans,
            mode = GameMode.VS_AI,
            myColor = myColor,
            aiDifficulty = difficulty,
            maiaElo = saved.maiaElo,
            gameStarted = true,
            lastMove = lastMove
        )
        setupClock(
            timeControl,
            startSide = board.sideToMove,
            restoreWhiteMillis = saved.whiteMillis,
            restoreBlackMillis = saved.blackMillis
        )
        clock?.stop()
        _resumable.value = resumeInfoOf(_uiState.value)
        scheduleAnalysis()
        return true
    }

    private fun resumeInfoOf(state: GameUiState): ResumeInfo {
        val unlimited = lastVsAiSettings?.third?.initialSeconds == Int.MAX_VALUE
        val millis = if (unlimited) null else (clock?.state?.value ?: _clockState.value)?.let {
            if (state.myColor == PieceColor.WHITE) it.whiteMillis else it.blackMillis
        }
        return ResumeInfo(state.board.fullmoveNumber, state.board.sideToMove == state.myColor, millis)
    }

    private fun persistIfResumable() {
        val state = _uiState.value
        // The untouched initial state is no game: saving it would offer a game nobody started.
        if (state.mode != GameMode.VS_AI || state.status != GameStatus.ONGOING || !state.gameStarted) return
        val clockState = clock?.state?.value
        GameSaveStore.save(
            SavedGame(
                fen = state.board.toFen(),
                myColorWhite = state.myColor == PieceColor.WHITE,
                difficultyName = state.aiDifficulty.name,
                initialSeconds = lastVsAiSettings?.third?.initialSeconds ?: TimeControl.RAPID_10_0.initialSeconds,
                incrementSeconds = lastVsAiSettings?.third?.incrementSeconds ?: 0,
                whiteMillis = clockState?.whiteMillis ?: -1,
                blackMillis = clockState?.blackMillis ?: -1,
                movesUci = if (Notation.isStandardStart(state.startBoard)) moveLog.joinToString(" ") else "",
                maiaElo = state.maiaElo
            )
        )
        _resumable.value = resumeInfoOf(state)
        appContext?.let { LocalGameStore.markAiLatest(it) }
        _localIsLatest.value = false
    }

    private fun clearSavedGame() {
        GameSaveStore.clear()
        _resumable.value = null
    }

    private fun localResumeInfoOf(game: SavedLocalGame): ResumeInfo {
        val plies = game.movesUci.trim().split(' ').count { it.isNotEmpty() }
        val whiteToMove = plies % 2 == 0
        val millis = if (game.initialSeconds == Int.MAX_VALUE) null
        else (if (whiteToMove) game.whiteMillis else game.blackMillis).takeIf { it >= 0 }
        return ResumeInfo(plies / 2 + 1, whiteToMove, millis, local = true)
    }

    /** Keeps the game on one phone after every move, so it survives leaving the screen or the app. */
    private fun persistLocal() {
        val context = appContext ?: return
        val state = _uiState.value
        if (state.mode != GameMode.LOCAL || state.status != GameStatus.ONGOING) return
        // Saved as moves from the start; a game with no move yet is not worth offering.
        if (moveLog.isEmpty() || !Notation.isStandardStart(state.startBoard)) return
        val tc = lastLocalTime ?: return
        val cs = clock?.state?.value
        val game = SavedLocalGame(
            movesUci = moveLog.joinToString(" "),
            initialSeconds = tc.initialSeconds,
            incrementSeconds = tc.incrementSeconds,
            whiteMillis = cs?.whiteMillis ?: -1,
            blackMillis = cs?.blackMillis ?: -1
        )
        LocalGameStore.save(context, game)
        _localResumable.value = localResumeInfoOf(game)
        _localIsLatest.value = true
    }

    private fun clearLocal() {
        appContext?.let { LocalGameStore.clear(it) }
        _localResumable.value = null
        _localIsLatest.value = false
    }

    // endregion

    // region Moves

    fun onSquareClicked(square: Int) {
        val state = _uiState.value
        if (state.status != GameStatus.ONGOING) return
        if (state.pendingPromotion != null) return
        if (state.mode == GameMode.PUZZLE && (!state.puzzleStarted || state.puzzleAutoMoving)) return
        // On one phone both sides are played here; otherwise only my own side, or a premove.
        if (state.mode != GameMode.LOCAL && state.board.sideToMove != state.myColor) {
            if (premovesAllowed(state)) onPremoveClick(state, square)
            return
        }
        if (state.mode == GameMode.VS_PLAYER_NETWORK && !canSendGameMessages()) return

        val selected = state.selectedSquare
        if (selected == null) {
            val legal = ChessEngine.legalMovesFrom(state.board, square)
            if (legal.isNotEmpty()) {
                _uiState.value = state.copy(selectedSquare = square, legalTargetsFromSelected = legal)
            }
            return
        }

        if (selected == square) {
            _uiState.value = state.copy(selectedSquare = null, legalTargetsFromSelected = emptyList())
            return
        }

        val chosen = state.legalTargetsFromSelected.filter { it.to == square }
        if (chosen.isEmpty()) {
            val legal = ChessEngine.legalMovesFrom(state.board, square)
            _uiState.value = state.copy(
                selectedSquare = if (legal.isNotEmpty()) square else null,
                legalTargetsFromSelected = legal
            )
            return
        }

        if (chosen.size > 1) {
            _uiState.value = state.copy(
                pendingPromotion = PendingPromotion(from = selected, to = square),
                selectedSquare = null,
                legalTargetsFromSelected = emptyList()
            )
            return
        }

        makeMove(chosen.first())
    }

    fun choosePromotion(pieceType: PieceType) {
        val state = _uiState.value
        val pending = state.pendingPromotion ?: return
        val move = ChessEngine.legalMovesFrom(state.board, pending.from)
            .find { it.to == pending.to && it.promotion == pieceType }
        _uiState.value = state.copy(pendingPromotion = null)
        if (move != null) makeMove(move)
    }

    fun cancelPromotion() {
        _uiState.value = _uiState.value.copy(pendingPromotion = null)
    }

    /**
     * A move made on the electronic board: played as two taps would play it, so every mode
     * (puzzles included) checks it the same way. A promotion takes the piece the board shows.
     */
    fun playBoardMove(move: Move) {
        if (_uiState.value.selectedSquare != null) {
            _uiState.value = _uiState.value.copy(selectedSquare = null, legalTargetsFromSelected = emptyList())
        }
        onSquareClicked(move.from)
        onSquareClicked(move.to)
        if (_uiState.value.pendingPromotion != null) choosePromotion(move.promotion ?: PieceType.QUEEN)
    }

    private fun makeMove(move: Move, sendToNetwork: Boolean = true) {
        val state = _uiState.value
        val movedSide = state.board.sideToMove
        val isCapture = state.board.squares[move.to] != null || move.isEnPassant
        val san = Notation.toSan(state.board, move)
        val newBoard = ChessEngine.applyMove(state.board, move)
        // In "Vs Coach" the step for undo is my move together with the coach's reply.
        val coachStep = state.mode == GameMode.VS_COACH && state.status == GameStatus.ONGOING &&
            movedSide == state.myColor
        if (coachStep) {
            undoStack.addLast(snapshotCoachPosition(state))
            if (undoStack.size > MAX_COACH_HISTORY) undoStack.removeFirst()
            redoStack.clear()
        }
        fenHistory.add(Notation.positionKey(newBoard))
        moveLog.add(move.toUci())
        val status = ChessEngine.gameStatus(newBoard, fenHistory)
        if (isCapture) SoundManager.playCapture() else SoundManager.playMove()

        when {
            status != GameStatus.ONGOING || ChessEngine.isInCheck(newBoard, newBoard.sideToMove) -> Haptics.alert()
            isCapture -> Haptics.capture()
            else -> Haptics.move()
        }

        val coachPrefs = if (state.mode == GameMode.VS_COACH) {
            appContext?.let { CoachModeSettings.load(it) } ?: CoachModePrefs()
        } else null
        _uiState.value = state.copy(
            board = newBoard,
            selectedSquare = null,
            legalTargetsFromSelected = emptyList(),
            moveSans = state.moveSans + san,
            status = status,
            lastMove = move,
            // Without confirm-reading the previous note goes away with the new move; the new one replaces it.
            coachNote = if (coachPrefs != null && !coachPrefs.confirmRead) null else state.coachNote,
            coachDismissPly = if (coachPrefs != null && !coachPrefs.confirmRead) {
                maxOf(state.coachDismissPly, state.moveSans.size - 1)
            } else state.coachDismissPly,
            canUndo = if (state.mode == GameMode.VS_COACH) undoStack.isNotEmpty() else state.canUndo,
            canRedo = if (state.mode == GameMode.VS_COACH) redoStack.isNotEmpty() else state.canRedo
        )
        scheduleAnalysis()

        if (status == GameStatus.ONGOING) clock?.onMoveMade(movedSide) else clock?.stop()

        val result = resultFor(status, newBoard, state.myColor)
        when (state.mode) {
            GameMode.VS_AI -> {
                if (result != null) recordAiResult(state.aiDifficulty, result, state.maiaElo)
                if (status == GameStatus.ONGOING) {
                    persistIfResumable()
                    triggerAiMoveIfNeeded()
                } else {
                    clearSavedGame()
                }
            }
            GameMode.PUZZLE -> handlePuzzleMove(move, state, status)
            // A game between two people on one phone changes no rating or statistics.
            GameMode.LOCAL -> if (status == GameStatus.ONGOING) persistLocal() else clearLocal()
            GameMode.VS_PLAYER_NETWORK -> {
                if (sendToNetwork) {
                    val remaining = clock?.state?.value?.let {
                        if (movedSide == PieceColor.WHITE) it.whiteMillis else it.blackMillis
                    } ?: 0L
                    currentPly += 1
                    sendGameMessage(GameMessage.MoveMsg(move.toUci(), remaining, networkGameId, currentPly))
                }
                if (result != null) applyNetworkResultElo(result)
            }
            GameMode.VS_COACH -> {
                if (result != null) recordAiResult(state.aiDifficulty, result)
                val prefs = coachPrefs ?: CoachModePrefs()
                val ply = state.moveSans.size
                if (movedSide == state.myColor) {
                    val book = Notation.isStandardStart(state.startBoard) &&
                        cc.skysparkle.matewave.openings.OpeningBook.bookDepth(state.moveSans + san) > ply
                    if (prefs.coachNote) {
                        requestCoachNote(state.board, move, newBoard, ply, state.moveMarks.getOrNull(ply), book)
                    }
                } else if (prefs.opponentWarnings) {
                    requestOpponentNote(state.board, move, newBoard, ply)
                }
                if (status == GameStatus.ONGOING) triggerAiMoveIfNeeded()
            }
        }

        // The opponent has moved: a premove set meanwhile is played now.
        if (status == GameStatus.ONGOING && movedSide != state.myColor &&
            (state.mode == GameMode.VS_AI || state.mode == GameMode.VS_COACH || state.mode == GameMode.VS_PLAYER_NETWORK)
        ) {
            playPremove()
        }
    }

    // region Premoves

    private fun premovesAllowed(state: GameUiState): Boolean {
        val context = appContext ?: return false
        if (!cc.skysparkle.matewave.settings.BoardAppearance(context).premoves) return false
        return when (state.mode) {
            GameMode.VS_AI, GameMode.VS_COACH -> true
            GameMode.VS_PLAYER_NETWORK -> canSendGameMessages()
            else -> false
        }
    }

    /**
     * Taps while the opponent is to move, as on Lichess: pick one of my pieces, then a square it
     * could go to once it is my turn. Any tap cancels a premove that is already set.
     */
    private fun onPremoveClick(state: GameUiState, square: Int) {
        val base = if (state.premove != null) state.copy(premove = null) else state
        val selected = base.selectedSquare
        if (selected != null && selected != square) {
            val chosen = base.legalTargetsFromSelected.filter { it.to == square }
            if (chosen.isNotEmpty()) {
                // A pawn premoved to the last rank becomes a queen.
                val move = chosen.firstOrNull { it.promotion == null || it.promotion == PieceType.QUEEN } ?: chosen.first()
                Haptics.select()
                _uiState.value = base.copy(premove = move, selectedSquare = null, legalTargetsFromSelected = emptyList())
                return
            }
        }
        val piece = base.board.pieceAt(square)
        _uiState.value = if (selected != square && piece != null && piece.color == base.myColor) {
            val targets = premoveTargets(base.board, square, base.myColor)
            base.copy(selectedSquare = square.takeIf { targets.isNotEmpty() }, legalTargetsFromSelected = targets)
        } else {
            base.copy(selectedSquare = null, legalTargetsFromSelected = emptyList())
        }
    }

    /** Where the piece on [from] could go if it were my move now. */
    private fun premoveTargets(board: Board, from: Int, me: PieceColor): List<Move> =
        ChessEngine.legalMovesFrom(board.copy(sideToMove = me, enPassantTarget = null), from)

    /** Plays the premove right after the opponent's move, or drops it if it is no longer legal. */
    private fun playPremove() {
        val premove = _uiState.value.premove ?: return
        viewModelScope.launch {
            // A moment for the opponent's move to show before the answer slides in.
            delay(PREMOVE_DELAY_MS)
            val now = _uiState.value
            if (now.premove != premove) return@launch
            _uiState.value = now.copy(premove = null)
            if (now.status != GameStatus.ONGOING || now.board.sideToMove != now.myColor) return@launch
            if (now.mode == GameMode.VS_PLAYER_NETWORK && !canSendGameMessages()) return@launch
            val candidates = ChessEngine.legalMovesFrom(now.board, premove.from).filter { it.to == premove.to }
            val move = candidates.firstOrNull { it.promotion == premove.promotion } ?: candidates.firstOrNull()
            if (move != null) makeMove(move)
        }
    }

    // endregion

    /** My score for a finished game (1 win, 0.5 draw, 0 loss), or null while it goes on. */
    private fun resultFor(status: GameStatus, board: Board, myColor: PieceColor): Double? = when (status) {
        GameStatus.CHECKMATE -> if (board.sideToMove != myColor) 1.0 else 0.0
        GameStatus.STALEMATE, GameStatus.DRAW_50_MOVES, GameStatus.DRAW_REPETITION,
        GameStatus.DRAW_MATERIAL -> 0.5
        else -> null
    }

    private fun recordAiResult(difficulty: AiDifficulty, result: Double, maiaElo: Int? = null) {
        Stats.recordResult(result)
        ProfileStore.applyEloDelta(maiaElo ?: ProfileStore.aiNominalElo(difficulty), result)
    }

    // endregion

    // region Against the AI

    fun startVsAi(
        difficulty: AiDifficulty,
        myColor: PieceColor,
        timeControl: TimeControl,
        randomColor: Boolean = false,
        maiaElo: Int? = null
    ) = startAiGame(difficulty, myColor, timeControl, randomColor, GameMode.VS_AI, maiaElo)

    /** Vs Coach: the same game against the AI, with a short offline note after each of my moves. */
    fun startVsCoach(
        difficulty: AiDifficulty,
        myColor: PieceColor,
        timeControl: TimeControl,
        randomColor: Boolean = false
    ) = startAiGame(difficulty, myColor, timeControl, randomColor, GameMode.VS_COACH)

    private fun startAiGame(
        difficulty: AiDifficulty,
        myColor: PieceColor,
        timeControl: TimeControl,
        randomColor: Boolean,
        mode: GameMode,
        maiaElo: Int? = null
    ) {
        lastVsAiRandomColor = randomColor
        lastVsAiMaiaElo = maiaElo
        // The thought delay is a setup choice; reading it here keeps the callbacks unchanged.
        aiDelaySeconds = appContext?.let { cc.skysparkle.matewave.settings.LastGameSetup(it).aiDelaySeconds } ?: 0
        cancelAi()
        // A coach game is casual and is not saved over the resumable game against the AI.
        if (mode == GameMode.VS_AI) clearSavedGame()
        undoStack.clear()
        redoStack.clear()
        resetCoachChat()
        val start = Board.startPosition()
        resetHistory(start)
        lastVsAiSettings = Triple(difficulty, myColor, timeControl)
        _clockState.value = null
        _uiState.value = GameUiState(
            board = start,
            startBoard = start,
            mode = mode,
            aiDifficulty = difficulty,
            maiaElo = maiaElo,
            myColor = myColor,
            gameStarted = true
        )
        setupClock(timeControl)
        persistIfResumable()
        if (myColor == PieceColor.BLACK) triggerAiMoveIfNeeded()
    }

    fun rematchVsAi() {
        val settings = lastVsAiSettings ?: return
        val color = if (lastVsAiRandomColor) {
            listOf(PieceColor.WHITE, PieceColor.BLACK).random()
        } else settings.second
        if (_uiState.value.mode == GameMode.VS_COACH) {
            startVsCoach(settings.first, color, settings.third, randomColor = lastVsAiRandomColor)
        } else {
            startVsAi(settings.first, color, settings.third, randomColor = lastVsAiRandomColor, maiaElo = lastVsAiMaiaElo)
        }
    }

    /** Continues the saved game against the AI, reloading it if another mode was played meanwhile. */
    fun resumeVsAi(): Boolean {
        val current = _uiState.value
        if (current.mode != GameMode.VS_AI || current.status != GameStatus.ONGOING) {
            val saved = GameSaveStore.load() ?: return false
            if (!restoreSaved(saved)) return false
        }
        val state = _uiState.value
        clock?.start(state.board.sideToMove)
        triggerAiMoveIfNeeded()
        return true
    }

    private fun cancelAi() {
        aiJob?.cancel()
        aiJob = null
    }

    private fun triggerAiMoveIfNeeded() {
        val state = _uiState.value
        if (state.mode != GameMode.VS_AI && state.mode != GameMode.VS_COACH) return
        if (state.status != GameStatus.ONGOING) return
        if (state.board.sideToMove == state.myColor) return
        if (aiJob?.isActive == true) return
        val boardAtStart = state.board
        val history = fenHistory.toSet()
        val aiColor = boardAtStart.sideToMove
        val clockMillis = clock?.state?.value?.let {
            if (aiColor == PieceColor.WHITE) it.whiteMillis else it.blackMillis
        }
        val incrementMillis = (lastVsAiSettings?.third?.incrementSeconds ?: 0) * 1000L
        val maiaElo = state.maiaElo
        val humanBot = state.humanBot
        aiJob = viewModelScope.launch {
            // A human-like pause first, never longer than the clock allows.
            val legalCount = withContext(Dispatchers.Default) { ChessEngine.legalMoves(boardAtStart).size }
            val wanted = OpponentLevel.delayMillis(aiDelaySeconds, legalCount, aiRandom)
            val pause = clockMillis?.let { remaining -> minOf(wanted, (remaining - 1000).coerceAtLeast(0)) } ?: wanted
            if (pause > 0) delay(pause)
            if (!isActive || _uiState.value.board !== boardAtStart) return@launch
            val move = withContext(Dispatchers.Default) {
                // Stops thinking as soon as the game is left or the move is no longer wanted.
                val human = if (humanBot) {
                    maiaOrNull()?.bestMove(
                        boardAtStart, maiaElo ?: OpponentLevel.MAIA_MIN_ELO,
                        opponentElo = ProfileStore.get().elo.coerceIn(600, 2800),
                        isCancelled = { !isActive }
                    )
                } else null
                // Maia is a policy net: when it cannot run, a weak engine level keeps the game playable.
                human ?: run {
                    val engineMove = ChessAI.bestMove(
                        boardAtStart,
                        when {
                            humanBot -> fallbackDifficulty(maiaElo ?: OpponentLevel.MAIA_MIN_ELO)
                            maiaElo != null -> AiDifficulty.EASY
                            else -> state.aiDifficulty
                        },
                        history, clockMillis, incrementMillis,
                        isCancelled = { !isActive }
                    )
                    // Below Maia's floor the classic engine is weakened to the chosen rating.
                    if (maiaElo != null && !humanBot) {
                        OpponentLevel.weakMove(boardAtStart, maiaElo, engineMove, aiRandom)
                    } else engineMove
                }
            }
            val now = _uiState.value
            if (now.board !== boardAtStart || (now.mode != GameMode.VS_AI && now.mode != GameMode.VS_COACH) ||
                now.status != GameStatus.ONGOING) return@launch
            if (move != null) makeMove(move)
        }
    }

    private fun maiaOrNull(): MaiaAI? = appContext?.let { context ->
        maiaAI ?: MaiaAI(context).also { maiaAI = it }
    }

    /** Engine level used when Maia cannot run, close to the chosen Maia Elo. */
    private fun fallbackDifficulty(maiaElo: Int): AiDifficulty = when {
        maiaElo <= 1100 -> AiDifficulty.EASY
        maiaElo <= 1500 -> AiDifficulty.MEDIUM
        else -> AiDifficulty.HARD
    }

    // endregion

    // region Vs Coach

    /**
     * One position of a "Vs Coach" game, kept so undo takes back my move and the coach's reply
     * together and redo puts them back.
     */
    private data class CoachPosition(
        val board: Board,
        val sans: List<String>,
        val ucis: List<String>,
        val keys: List<String>,
        val lastMove: Move?,
        val marks: List<MoveMark?>,
        val bestSans: List<String?>,
        val coachNote: VsCoachNote?,
        val coachNotes: List<VsCoachNote?>,
        val coachReadPly: Int,
        val coachDismissPly: Int,
        val whiteWin: Double?,
        val whiteMillis: Long,
        val blackMillis: Long
    )

    private val undoStack = ArrayDeque<CoachPosition>()
    private val redoStack = ArrayDeque<CoachPosition>()

    private fun snapshotCoachPosition(state: GameUiState): CoachPosition {
        val clockState = clock?.state?.value
        return CoachPosition(
            board = state.board,
            sans = state.moveSans,
            ucis = moveLog.toList(),
            keys = fenHistory.toList(),
            lastMove = state.lastMove,
            marks = state.moveMarks,
            bestSans = state.moveBestSans,
            coachNote = state.coachNote,
            coachNotes = state.coachNotes,
            coachReadPly = state.coachReadPly,
            coachDismissPly = state.coachDismissPly,
            whiteWin = state.whiteWin,
            whiteMillis = clockState?.whiteMillis ?: -1L,
            blackMillis = clockState?.blackMillis ?: -1L
        )
    }

    /** "Vs Coach": takes back my last move and the coach's reply, cancelling a reply still thinking. */
    fun undoMove() {
        val state = _uiState.value
        if (state.mode != GameMode.VS_COACH || state.status != GameStatus.ONGOING) return
        val target = undoStack.removeLastOrNull() ?: return
        cancelAi()
        redoStack.addLast(snapshotCoachPosition(state))
        if (redoStack.size > MAX_COACH_HISTORY) redoStack.removeFirst()
        restoreCoachPosition(target, state)
    }

    /** "Vs Coach": plays back a move pair taken back by [undoMove]. */
    fun redoMove() {
        val state = _uiState.value
        if (state.mode != GameMode.VS_COACH || state.status != GameStatus.ONGOING) return
        val target = redoStack.removeLastOrNull() ?: return
        cancelAi()
        undoStack.addLast(snapshotCoachPosition(state))
        if (undoStack.size > MAX_COACH_HISTORY) undoStack.removeFirst()
        restoreCoachPosition(target, state)
        // An undone pair may have been taken back while the coach was still thinking.
        triggerAiMoveIfNeeded()
    }

    private fun restoreCoachPosition(pos: CoachPosition, previous: GameUiState) {
        analysisJob?.cancel()
        analysisJob = null
        fenHistory.clear(); fenHistory.addAll(pos.keys)
        moveLog.clear(); moveLog.addAll(pos.ucis)
        // Keep every score already found for the kept moves; only the new or refed plies are searched.
        if (analysisStart === previous.startBoard) {
            val keep = minOf(analysisSans.size, pos.sans.size)
            val samePrefix = keep > 0 && pos.sans.subList(0, keep) == analysisSans.subList(0, keep) ||
                keep == 0 && analysisSans.isEmpty()
            if (!samePrefix) {
                analysisStart = null
                analysisBoards.clear(); analysisMoves.clear(); analysisSans.clear(); positionScores.clear()
            } else {
                while (analysisMoves.size > pos.sans.size) analysisMoves.removeAt(analysisMoves.size - 1)
                while (analysisSans.size > pos.sans.size) analysisSans.removeAt(analysisSans.size - 1)
                while (analysisBoards.size > pos.sans.size + 1) {
                    analysisBoards.removeAt(analysisBoards.size - 1)
                    positionScores.removeAt(positionScores.size - 1)
                }
            }
        }
        _uiState.value = previous.copy(
            board = pos.board,
            selectedSquare = null,
            legalTargetsFromSelected = emptyList(),
            premove = null,
            pendingPromotion = null,
            moveSans = pos.sans,
            status = GameStatus.ONGOING,
            lastMove = pos.lastMove,
            moveMarks = pos.marks,
            moveBestSans = pos.bestSans,
            whiteWin = pos.whiteWin,
            coachNote = pos.coachNote,
            coachNotes = pos.coachNotes.take(pos.sans.size),
            coachReadPly = pos.coachReadPly.coerceAtMost(pos.sans.size - 1),
            coachDismissPly = pos.coachDismissPly.coerceAtMost(pos.sans.size - 1),
            canUndo = undoStack.isNotEmpty(),
            canRedo = redoStack.isNotEmpty()
        )
        val current = clock
        if (current != null) {
            current.restore(pos.whiteMillis, pos.blackMillis)
            current.start(pos.board.sideToMove)
        }
        scheduleAnalysis()
    }

    /** Re-runs the background analysis after the "Vs Coach" display settings changed. */
    fun refreshCoachMode() {
        val state = _uiState.value
        if (state.mode != GameMode.VS_COACH) return
        val prefs = appContext?.let { CoachModeSettings.load(it) } ?: CoachModePrefs()
        val card = coachCardFor(state, prefs)
        if (card != state.coachNote) _uiState.value = state.copy(coachNote = card)
        analysisJob?.cancel()
        analysisJob = null
        scheduleAnalysis()
    }

    /** Confirms reading the note on screen; with confirm-reading off it just dismisses it. */
    fun confirmCoachNote() {
        val state = _uiState.value
        val note = state.coachNote ?: return
        if (state.mode != GameMode.VS_COACH) return
        val prefs = appContext?.let { CoachModeSettings.load(it) } ?: CoachModePrefs()
        if (!prefs.confirmRead) {
            dismissCoachNote()
            return
        }
        val updated = state.copy(coachReadPly = maxOf(state.coachReadPly, note.ply))
        _uiState.value = updated.copy(coachNote = coachCardFor(updated, prefs))
    }

    fun dismissCoachNote() {
        val state = _uiState.value
        val note = state.coachNote ?: return
        val prefs = appContext?.let { CoachModeSettings.load(it) } ?: CoachModePrefs()
        if (prefs.confirmRead) {
            confirmCoachNote()
            return
        }
        val updated = state.copy(coachDismissPly = maxOf(state.coachDismissPly, note.ply))
        _uiState.value = updated.copy(coachNote = coachCardFor(updated, prefs))
    }

    /** Note the card should show right now, from the history and the display settings. */
    private fun coachCardFor(state: GameUiState, prefs: CoachModePrefs): VsCoachNote? =
        VsCoachHistory.cardNote(
            notes = state.coachNotes,
            plies = state.moveSans.size,
            confirmRead = prefs.confirmRead,
            readPly = state.coachReadPly,
            dismissPly = state.coachDismissPly,
            allowed = { prefAllowsNote(it, state, prefs) }
        )

    private fun prefAllowsNote(note: VsCoachNote, state: GameUiState, prefs: CoachModePrefs): Boolean {
        val mine = VsCoachHistory.isPlayerPly(note.ply, state.startBoard.sideToMove, state.myColor)
        return if (mine) prefs.coachNote else prefs.opponentWarnings
    }

    /** Stores a note by ply and refreshes the card; an older line's note never overwrites a newer one. */
    private fun applyCoachNote(note: VsCoachNote) {
        val current = _uiState.value
        if (current.mode != GameMode.VS_COACH) return
        val notes = current.coachNotes.toMutableList()
        while (notes.size <= note.ply) notes.add(null)
        notes[note.ply] = note
        val prefs = appContext?.let { CoachModeSettings.load(it) } ?: CoachModePrefs()
        val updated = current.copy(coachNotes = notes)
        _uiState.value = updated.copy(coachNote = coachCardFor(updated, prefs))
    }

    /**
     * Writes the note about my move off the main thread and shows it only if the game is still
     * the same. A slow note never holds the move or the AI's answer.
     */
    private fun requestCoachNote(
        before: Board,
        move: Move,
        after: Board,
        ply: Int,
        mark: MoveMark?,
        book: Boolean
    ) {
        val startBoard = _uiState.value.startBoard
        val res = appContext?.resources
        val san = Notation.toSan(before, move)
        viewModelScope.launch {
            val note = withContext(Dispatchers.Default) {
                VsCoachFeedback.note(ply, before, move, after, mark = mark, bookMove = book, res = res)
            }
            val current = _uiState.value
            if (current.mode != GameMode.VS_COACH || current.startBoard !== startBoard) return@launch
            // Drop it if the move was undone.
            if (current.moveSans.getOrNull(ply) != san) return@launch
            // Analysis may have scored the move while this note was being written.
            val finalMark = current.moveMarks.getOrNull(ply) ?: mark
            val bestSan = current.moveBestSans.getOrNull(ply)
            val upgraded = if (finalMark != mark || bestSan != null) {
                withContext(Dispatchers.Default) {
                    VsCoachFeedback.note(ply, before, move, after, mark = finalMark, bestSan = bestSan, bookMove = book, res = res)
                }
            } else note
            applyCoachNote(upgraded)
        }
    }

    /** Writes the note about the coach's move (checks, captures and material threats), offline. */
    private fun requestOpponentNote(before: Board, move: Move, after: Board, ply: Int) {
        val startBoard = _uiState.value.startBoard
        val res = appContext?.resources
        val san = Notation.toSan(before, move)
        viewModelScope.launch {
            val note = withContext(Dispatchers.Default) {
                VsCoachFeedback.opponentNote(ply, before, move, after, res = res)
            }
            val current = _uiState.value
            if (current.mode != GameMode.VS_COACH || current.startBoard !== startBoard) return@launch
            // Drop it if the move was undone.
            if (current.moveSans.getOrNull(ply) != san) return@launch
            applyCoachNote(note)
        }
    }

    // region Coach AI chat

    private val _coachChat = MutableStateFlow<List<CoachChatMessage>>(emptyList())
    val coachChat: StateFlow<List<CoachChatMessage>> = _coachChat
    private val _coachChatBusy = MutableStateFlow(false)
    val coachChatBusy: StateFlow<Boolean> = _coachChatBusy
    private var coachChatJob: Job? = null
    /** Answers already given in this game (same move + same question), kept across dialog closes. */
    private val coachAnswerCache = HashMap<String, String>()

    /** Clears the on-demand AI chat when the dialog opens or the game changes. */
    fun resetCoachChat() {
        coachChatJob?.cancel()
        coachChatJob = null
        _coachChat.value = emptyList()
        _coachChatBusy.value = false
    }

    /** Focus of the on-demand chat: my last move, or the last move when I have not moved yet. */
    fun coachChatFocus(): Int {
        val state = _uiState.value
        val mine = VsCoachHistory.lastPlayerPly(state.moveSans.size, state.startBoard.sideToMove, state.myColor)
        return if (mine >= 0) mine else state.moveSans.lastIndex
    }

    /** Asks the AI coach about the current game; without a key it answers from the offline template. */
    fun askCoach(question: String) {
        val state = _uiState.value
        val context = appContext ?: return
        if (state.mode != GameMode.VS_COACH || state.moveSans.isEmpty()) return
        val text = question.trim()
        if (text.isEmpty()) return
        val app = context.applicationContext as? android.app.Application ?: return
        val focus = coachChatFocus()
        val withQuestion = _coachChat.value + CoachChatMessage(true, text, focus)
        val cacheKey = "$focus|${state.moveSans.getOrNull(focus).orEmpty()}|$text"
        coachAnswerCache[cacheKey]?.let { cached ->
            _coachChat.value = withQuestion + CoachChatMessage(false, cached, focus)
            return
        }
        val me = ProfileStore.get().name.ifBlank { "Player" }
        val dossier = CoachDossierBuilder.fromGame(
            startBoard = state.startBoard,
            sans = state.moveSans,
            marks = state.moveMarks,
            bestSans = state.moveBestSans,
            playerColor = state.myColor,
            whiteName = if (state.myColor == PieceColor.WHITE) me else "Coach",
            blackName = if (state.myColor == PieceColor.BLACK) me else "Coach"
        ) ?: return
        if (!CoachSettings.isReady(context)) {
            val move = dossier.moveAt(focus)
            val answer = if (move == null) {
                context.getString(R.string.coach_text_select_move)
            } else {
                CoachTemplates.chatAnswer(move, context.resources) + " " +
                    context.getString(R.string.coach_text_offline_suffix)
            }
            if (move != null) coachAnswerCache[cacheKey] = answer
            _coachChat.value = withQuestion + CoachChatMessage(false, answer, focus)
            return
        }
        val apiKey = CoachSettings.apiKey(context)
        if (apiKey.isNullOrBlank()) {
            _coachChat.value = withQuestion +
                CoachChatMessage(false, context.getString(R.string.coach_text_err_no_key), focus)
            return
        }
        coachChatJob?.cancel()
        val history = _coachChat.value
        _coachChat.value = withQuestion
        _coachChatBusy.value = true
        val system = CoachPrompts.system(answerLanguage(context))
        val prompt = CoachPrompts.chatPrompt(dossier, focus, text, history)
        val baseUrl = CoachSettings.baseUrl(context)
        val model = CoachSettings.model(context)
        coachChatJob = viewModelScope.launch {
            val answer = CoachChat.answer(app, baseUrl, model, apiKey, dossier, focus, system, prompt)
            val errPrefix = context.getString(R.string.coach_text_err_answer).substringBefore("%1")
            if (errPrefix.isNotBlank() && !answer.startsWith(errPrefix)) {
                coachAnswerCache[cacheKey] = answer
            }
            _coachChatBusy.value = false
            _coachChat.value = _coachChat.value + CoachChatMessage(false, answer, focus)
        }
    }

    private fun answerLanguage(context: android.content.Context): String {
        val tag = context.resources.configuration.locales[0]
        return runCatching {
            java.util.Locale.forLanguageTag(tag.language).getDisplayLanguage(java.util.Locale.ENGLISH)
        }.getOrDefault("English").takeIf { it.isNotBlank() } ?: "English"
    }

    // endregion

    // endregion

    // region Two players on one phone

    fun startLocal(timeControl: TimeControl) {
        cancelAi()
        val start = Board.startPosition()
        resetHistory(start)
        lastLocalTime = timeControl
        _clockState.value = null
        _uiState.value = GameUiState(
            board = start,
            startBoard = start,
            mode = GameMode.LOCAL,
            myColor = PieceColor.WHITE,
            gameStarted = true
        )
        setupClock(timeControl)
    }

    fun rematchLocal() {
        startLocal(lastLocalTime ?: return)
    }

    /** Both players agree to a draw at the board. */
    fun agreeLocalDraw() {
        val state = _uiState.value
        if (state.mode != GameMode.LOCAL || state.status != GameStatus.ONGOING) return
        clock?.stop()
        _uiState.value = state.copy(status = GameStatus.DRAW_AGREEMENT)
        clearLocal()
    }

    /** Continues the saved game on one phone; false if there is none or it cannot be replayed. */
    fun resumeLocal(): Boolean {
        val current = _uiState.value
        if (current.mode == GameMode.LOCAL && current.status == GameStatus.ONGOING && current.gameStarted) {
            clock?.start(current.board.sideToMove)
            return true
        }
        val context = appContext ?: return false
        val saved = LocalGameStore.load(context) ?: return false
        val start = Board.startPosition()
        var board = start
        val sans = ArrayList<String>()
        val ucis = ArrayList<String>()
        val keys = arrayListOf(Notation.positionKey(board))
        var lastMove: Move? = null
        for (uci in saved.movesUci.trim().split(' ').filter { it.isNotEmpty() }) {
            val move = Notation.fromUci(board, uci)
            if (move == null) { clearLocal(); return false }
            sans.add(Notation.toSan(board, move))
            board = ChessEngine.applyMove(board, move)
            ucis.add(move.toUci())
            keys.add(Notation.positionKey(board))
            lastMove = move
        }
        if (ChessEngine.gameStatus(board, keys) != GameStatus.ONGOING) { clearLocal(); return false }

        cancelAi()
        disposeClock()
        fenHistory.clear(); fenHistory.addAll(keys)
        moveLog.clear(); moveLog.addAll(ucis)
        val timeControl = TimeControl("", saved.initialSeconds, saved.incrementSeconds)
        lastLocalTime = timeControl
        _clockState.value = null
        _uiState.value = GameUiState(
            board = board,
            startBoard = start,
            moveSans = sans,
            mode = GameMode.LOCAL,
            myColor = PieceColor.WHITE,
            gameStarted = true,
            lastMove = lastMove
        )
        setupClock(
            timeControl,
            startSide = board.sideToMove,
            restoreWhiteMillis = saved.whiteMillis,
            restoreBlackMillis = saved.blackMillis
        )
        scheduleAnalysis()
        return true
    }

    /** Continues whichever saved game the home screen offers. */
    fun resumeLatest(): Boolean =
        if (resumable.value?.local == true) resumeLocal() else resumeVsAi()

    // endregion

    // region Puzzles

    /** Opens [level] of [path]; false if that level is still locked or missing. */
    fun startPathLevel(path: cc.skysparkle.matewave.puzzles.PuzzlePath, level: Int): Boolean {
        val context = appContext ?: return false
        if (!cc.skysparkle.matewave.puzzles.PuzzlePaths.isOpen(context, path, level)) return false
        val puzzle = cc.skysparkle.matewave.puzzles.PuzzlePaths.puzzle(context, path, level) ?: return false
        startPuzzle(puzzle, path, level)
        return true
    }

    fun startPuzzle(
        puzzle: Puzzle,
        path: cc.skysparkle.matewave.puzzles.PuzzlePath? = null,
        level: Int = 0
    ) {
        cancelAi()
        disposeClock()
        val board = runCatching { Board.fromFen(puzzle.fen) }.getOrNull() ?: return
        // A new attempt, even of the same puzzle, gets its own result.
        reportedPuzzle = null
        resetHistory(board)
        _clockState.value = null
        _uiState.value = GameUiState(
            board = board,
            startBoard = board,
            mode = GameMode.PUZZLE,
            myColor = board.sideToMove,
            puzzle = puzzle,
            puzzleMoveIndex = 0,
            puzzleStarted = true,
            gameStarted = true,
            puzzlePath = path,
            puzzleLevel = level
        )
    }

    private fun handlePuzzleMove(move: Move, before: GameUiState, statusAfter: GameStatus) {
        val state = _uiState.value
        val puzzle = state.puzzle ?: return
        val expected = puzzle.solutionUci.getOrNull(state.puzzleMoveIndex)
        val playedUci = move.toUci()
        val isLastMove = state.puzzleMoveIndex == puzzle.solutionUci.size - 1

        val matches = (expected != null && (playedUci == expected || playedUci.dropLast(1) == expected)) ||
            (isLastMove && statusAfter == GameStatus.CHECKMATE)
        if (!matches) {
            reportPuzzle(puzzle, win = false)
            _uiState.value = state.copy(puzzleFailedAttempt = true, puzzleAutoMoving = true)
            val puzzleId = puzzle.id
            val index = state.puzzleMoveIndex
            val boardAfterWrong = state.board
            viewModelScope.launch {
                delay(600)
                val now = _uiState.value
                if (now.mode != GameMode.PUZZLE || now.puzzle?.id != puzzleId ||
                    now.puzzleMoveIndex != index || now.board !== boardAfterWrong
                ) return@launch
                fenHistory.removeLastOrNull()
                moveLog.removeLastOrNull()
                _uiState.value = now.copy(
                    board = before.board,
                    moveSans = before.moveSans,
                    lastMove = before.lastMove,
                    status = GameStatus.ONGOING,
                    puzzleAutoMoving = false
                )
            }
            return
        }
        val nextIndex = state.puzzleMoveIndex + 1
        if (nextIndex >= puzzle.solutionUci.size) {
            reportPuzzle(puzzle, win = true)
            Stats.markPuzzleSolved(puzzle.id)
            val path = state.puzzlePath
            val context = appContext
            if (path != null && context != null) {
                cc.skysparkle.matewave.puzzles.PuzzlePaths.markSolved(context, path, state.puzzleLevel)
            }
            _uiState.value = _uiState.value.copy(
                puzzleSolved = true,
                puzzleFailedAttempt = false,
                puzzleHintFrom = null
            )
            return
        }

        val replyMove = Notation.fromUci(_uiState.value.board, puzzle.solutionUci[nextIndex])
        _uiState.value = _uiState.value.copy(
            puzzleMoveIndex = nextIndex + 1,
            puzzleFailedAttempt = false,
            puzzleAutoMoving = replyMove != null,
            puzzleHintFrom = null
        )
        if (replyMove != null) {
            val puzzleId = puzzle.id
            val expectedIndex = nextIndex + 1
            val boardBeforeReply = _uiState.value.board
            viewModelScope.launch {
                delay(500)
                val now = _uiState.value
                if (now.mode != GameMode.PUZZLE || now.puzzle?.id != puzzleId ||
                    now.puzzleMoveIndex != expectedIndex || now.board !== boardBeforeReply
                ) return@launch
                val wasCapture = now.board.squares[replyMove.to] != null || replyMove.isEnPassant
                val san = Notation.toSan(now.board, replyMove)
                val newBoard = ChessEngine.applyMove(now.board, replyMove)
                fenHistory.add(Notation.positionKey(newBoard))
                moveLog.add(replyMove.toUci())
                if (wasCapture) SoundManager.playCapture() else SoundManager.playMove()
                if (wasCapture) Haptics.capture() else Haptics.move()
                _uiState.value = now.copy(
                    board = newBoard,
                    moveSans = now.moveSans + san,
                    lastMove = replyMove,
                    puzzleAutoMoving = false
                )
            }
        }
    }

    fun showPuzzleHint() {
        val state = _uiState.value
        if (state.mode != GameMode.PUZZLE || !state.puzzleStarted || state.puzzleAutoMoving) return
        if (state.puzzleSolved) return
        val puzzle = state.puzzle ?: return
        val expected = puzzle.solutionUci.getOrNull(state.puzzleMoveIndex) ?: return
        val from = runCatching { Move.fromUci(expected).from }.getOrNull() ?: return
        // A hint counts as not solved, as on Lichess.
        reportPuzzle(puzzle, win = false)
        _uiState.value = state.copy(puzzleHintFrom = from)
    }

    /** The puzzle whose result went to Lichess already; one result per attempt. */
    private var reportedPuzzle: Puzzle? = null

    private fun reportPuzzle(puzzle: Puzzle, win: Boolean) {
        if (reportedPuzzle === puzzle) return
        reportedPuzzle = puzzle
        val id = puzzle.lichessId ?: return
        val context = appContext ?: return
        cc.skysparkle.matewave.lichess.LichessPuzzleSync.record(context, id, win)
    }

    fun revealPuzzleSolution() {
        val state = _uiState.value
        if (state.mode != GameMode.PUZZLE) return
        state.puzzle?.let { if (!state.puzzleSolved) reportPuzzle(it, win = false) }
        _uiState.value = state.copy(puzzleSolutionRevealed = true)
    }

    // endregion

    // region Network

    private fun outgoingDirection() = if (isNetworkHost) "H" else "G"
    private fun incomingDirection() = if (isNetworkHost) "G" else "H"

    private fun canSendGameMessages(): Boolean {
        val state = _uiState.value
        return sessionAuth != null &&
            transport != null &&
            state.connectionState == ConnectionState.CONNECTED &&
            state.handshake == HandshakeState.PLAYING
    }

    private fun sendGameMessage(message: GameMessage): Boolean {
        val auth = sessionAuth
        val transport = this.transport ?: return false
        if (auth == null) {
            NetworkLog.log("GAME", "Send cancelled: session not established")
            return false
        }
        val encrypted = auth.encrypt(message.toJson())
        if (encrypted == null) {
            NetworkLog.log("GAME", "Send cancelled: encryption failed")
            return false
        }
        val seq = auth.nextSeq()
        val tag = auth.tag("${outgoingDirection()}|$seq|$encrypted")
        if (tag == null) {
            NetworkLog.log("GAME", "Send cancelled: could not sign message")
            return false
        }
        transport.send(GameMessage.SignedMsg(encrypted, tag, seq))
        return true
    }

    private fun markReadyIfPossible() {
        if (sessionAuth == null) return
        if (_uiState.value.handshake == HandshakeState.PLAYING) return
        _uiState.value = _uiState.value.copy(
            handshake = HandshakeState.PLAYING,
            gameStarted = true
        )
        handshakeTimeoutJob?.cancel()
        handshakeTimeoutJob = null
        lastNetworkTimeControl?.let { setupClock(it) }

        val myProfile = ProfileStore.get()
        myProfile.avatarBase64?.let {
            sendGameMessage(GameMessage.ProfileImagesMsg(avatarBase64 = it, gameId = networkGameId))
        }
        // Backgrounds are large; over Bluetooth they would hold up the game for seconds.
        if (transport?.type != TransportType.BLUETOOTH) {
            myProfile.backgroundBase64?.let {
                sendGameMessage(GameMessage.ProfileImagesMsg(backgroundBase64 = it, gameId = networkGameId))
            }
        }
    }

    fun startVsPlayerNetwork(
        transport: ConnectionTransport,
        myColor: PieceColor,
        timeControl: TimeControl,
        isHost: Boolean,
        targetId: String? = null,
        expectedUserId: String? = null
    ) {
        pendingLeave?.let { (job, oldTransport) ->
            job.cancel()
            oldTransport.disconnect()
        }
        pendingLeave = null
        handshakeTimeoutJob?.cancel()
        handshakeTimeoutJob = null
        stopSpectating()
        cancelAi()
        // A paused game against the AI stays saved and can be continued later.
        persistIfResumable()
        disposeClock()
        val start = Board.startPosition()
        resetHistory(start)
        this.transport = transport
        lastNetworkTimeControl = timeControl
        isNetworkHost = isHost
        expectedOpponentUserId = expectedUserId?.takeIf { it.isNotBlank() }

        ephemeralKeys = DeviceKeys.generateEphemeral()

        sessionGeneration += 1
        networkResultRecorded = false
        opponentFlagJob?.cancel()
        opponentFlagJob = null
        networkGameId = if (isHost) java.util.UUID.randomUUID().toString() else ""
        currentPly = 0

        _clockState.value = null
        _uiState.value = GameUiState(
            board = start,
            startBoard = start,
            mode = GameMode.VS_PLAYER_NETWORK,
            myColor = myColor,
            gameStarted = false,
            connectionState = ConnectionState.CONNECTING,
            activeTransport = transport.type
        )

        cc.skysparkle.matewave.network.Transports.releaseForGame()

        unsubscribeMessages?.invoke()
        unsubscribeMessages = transport.addMessageListener { msg ->
            viewModelScope.launch(Dispatchers.Main) { handleNetworkMessage(msg) }
        }

        heartbeat?.stop()
        heartbeat = cc.skysparkle.matewave.network.Heartbeat(viewModelScope, transport).also { it.start() }

        spectatorWatcher = viewModelScope.launch { _uiState.collect { onStateForSpectators(it) } }

        var profileSent = false
        var connectedOnce = false
        val connectStartedAt = System.currentTimeMillis()
        pendingOpponentImages = null
        NetworkMetrics.connectStarted()

        if (isHost) {
            transport.startHosting()
        } else {
            transport.startDiscoveryAndConnect(targetId)
        }

        connectionWatcher?.cancel()
        connectionWatcher = viewModelScope.launch {
            transport.connectionState.collect { connState ->
                _uiState.value = _uiState.value.copy(
                    connectionState = connState,
                    activeTransport = transport.type
                )

                if (connState == ConnectionState.CONNECTED && !connectedOnce) {
                    connectedOnce = true
                    NetworkMetrics.connectSucceeded(System.currentTimeMillis() - connectStartedAt)
                }

                if (connState == ConnectionState.CONNECTED && !profileSent) {
                    handshakeTimeoutJob?.cancel()
                    handshakeTimeoutJob = viewModelScope.launch {
                        delay(HANDSHAKE_TIMEOUT_MS)
                        if (_uiState.value.handshake != HandshakeState.PLAYING) {
                            NetworkLog.log("GAME", "Handshake not completed in ${HANDSHAKE_TIMEOUT_MS / 1000} s, disconnected")
                            transport.disconnect()
                        }
                    }
                    profileSent = true
                    sendProfile(transport)
                    _uiState.value = _uiState.value.copy(handshake = HandshakeState.AUTHENTICATING)
                }

                _uiState.value = _uiState.value.copy(
                    handshake = when (connState) {
                        ConnectionState.CONNECTED ->
                            if (sessionAuth != null) HandshakeState.PLAYING
                            else HandshakeState.TRANSPORT_CONNECTED
                        else -> HandshakeState.DISCONNECTED
                    }
                )
                if (connState != ConnectionState.CONNECTED) {
                    handshakeTimeoutJob?.cancel()
                    handshakeTimeoutJob = null
                    profileSent = false
                    sessionAuth = null
                    sessionGeneration += 1
                    ephemeralKeys = DeviceKeys.generateEphemeral()
                }

                if (connState == ConnectionState.DISCONNECTED || connState == ConnectionState.FAILED) {
                    clock?.stop()
                    endNetworkSession()
                }
            }
        }
    }

    private fun sendProfile(transport: ConnectionTransport) {
        val profile = ProfileStore.get()
        val ctx = appContext
        val myEphemeral = ephemeralKeys?.let { DeviceKeys.encodePublic(it) } ?: ""
        val signedPayload = knownPeers?.profilePayload(
            profile.userId, profile.name, profile.elo, null, null, myEphemeral
        )
        transport.send(
            GameMessage.ProfileMsg(
                profile.userId, profile.name, null, null, profile.elo,
                publicKey = if (ctx != null) DeviceKeys.publicKey(ctx) ?: "" else "",
                initialSeconds = if (isNetworkHost) lastNetworkTimeControl?.initialSeconds ?: 0 else 0,
                incrementSeconds = if (isNetworkHost) lastNetworkTimeControl?.incrementSeconds ?: 0 else 0,
                ephemeralKey = myEphemeral,
                gameId = if (isNetworkHost) networkGameId else "",
                signature = if (ctx != null && signedPayload != null) DeviceKeys.sign(ctx, signedPayload) ?: "" else "",
                rated = profile.rated
            )
        )
    }

    /** The image if it may be shown and stored, otherwise null (and a log line). */
    private fun acceptedIncomingImage(base64: String): String? {
        if (base64.length <= MAX_CHAT_IMAGE_CHARS && isAcceptableIncomingImage(base64)) return base64
        NetworkLog.log("GAME", "Unreadable or oversized profile image rejected")
        return null
    }

    private fun belongsToCurrentGame(gameId: String): Boolean =
        gameId.isEmpty() || networkGameId.isEmpty() || gameId == networkGameId

    private fun requiresSignature(msg: GameMessage): Boolean = when (msg) {
        is GameMessage.ProfileMsg, is GameMessage.PingMsg, is GameMessage.SignedMsg -> false
        else -> true
    }

    private fun handleNetworkMessage(msg: GameMessage, verified: Boolean = false) {
        if (!verified && requiresSignature(msg)) {
            NetworkLog.log("GAME", "Unauthenticated message rejected: ${msg::class.simpleName}")
            return
        }
        when (msg) {
            is GameMessage.MoveMsg -> onOpponentMove(msg)
            is GameMessage.ResignMsg -> {
                if (!belongsToCurrentGame(msg.gameId)) return
                val state = _uiState.value
                if (state.status == GameStatus.ONGOING) {
                    clock?.stop()
                    _uiState.value = state.copy(status = GameStatus.RESIGNATION, resignedSide = state.myColor.opposite())
                    applyNetworkResultElo(1.0)
                }
            }
            is GameMessage.DrawOfferMsg -> {
                if (!belongsToCurrentGame(msg.gameId)) return
                val state = _uiState.value
                if (state.status != GameStatus.ONGOING) return
                when (msg.accept) {
                    null -> _uiState.value = state.copy(drawOfferFromOpponent = true)
                    true -> {
                        if (!state.drawOfferSentByMe) return
                        clock?.stop()
                        _uiState.value = state.copy(status = GameStatus.DRAW_AGREEMENT, drawOfferSentByMe = false)
                        applyNetworkResultElo(0.5)
                    }
                    false -> {
                        if (!state.drawOfferSentByMe) return
                        _uiState.value = state.copy(
                            drawOfferSentByMe = false,
                            opponentNotice = OpponentNotice.DRAW_DECLINED
                        )
                    }
                }
            }
            is GameMessage.ChatMsg -> {
                if (!belongsToCurrentGame(msg.gameId)) return
                if ((msg.text?.length ?: 0) > MAX_CHAT_TEXT_CHARS ||
                    (msg.imageBase64?.length ?: 0) > MAX_CHAT_IMAGE_CHARS
                ) {
                    NetworkLog.log("GAME", "Oversized chat message rejected")
                    return
                }
                if (msg.imageBase64 != null && !isAcceptableIncomingImage(msg.imageBase64)) {
                    NetworkLog.log("GAME", "Unreadable or oversized chat image rejected")
                    return
                }
                val state = _uiState.value
                _uiState.value = state.copy(
                    chatMessages = (state.chatMessages + ChatEntry(msg.text, msg.imageBase64, fromMe = false))
                        .takeLast(MAX_CHAT_ENTRIES),
                    unreadChatCount = state.unreadChatCount + 1
                )
            }
            is GameMessage.ProfileMsg -> onOpponentProfile(msg)
            is GameMessage.LeaveMsg -> {
                if (!belongsToCurrentGame(msg.gameId)) return
                val before = _uiState.value
                if (before.status == GameStatus.ONGOING && before.handshake == HandshakeState.PLAYING) {
                    applyNetworkResultElo(1.0)
                }
                opponentFlagJob?.cancel()
                val midGame = before.status == GameStatus.ONGOING
                _uiState.value = _uiState.value.copy(
                    opponentLeft = true,
                    opponentLeftMidGame = midGame,
                    status = if (midGame) GameStatus.RESIGNATION else before.status,
                    resignedSide = if (midGame) before.myColor.opposite() else before.resignedSide,
                    rematchOfferedByMe = false,
                    rematchOfferFromOpponent = false,
                    drawOfferSentByMe = false,
                    drawOfferFromOpponent = false
                )
                clock?.stop()
            }
            is GameMessage.RematchMsg -> {
                if (msg.gameId.isNotEmpty() && networkGameId.isNotEmpty() && msg.gameId != networkGameId) return
                val state = _uiState.value
                if (state.status == GameStatus.ONGOING && !state.opponentLeft) return
                when (msg.action) {
                    "offer" -> {
                        if (state.rematchOfferedByMe) {
                            // Both offered at once: the host starts the new game.
                            if (isNetworkHost) acceptRematchInternal()
                        } else {
                            _uiState.value = state.copy(rematchOfferFromOpponent = true)
                        }
                    }
                    "decline" -> _uiState.value = state.copy(
                        rematchOfferedByMe = false,
                        rematchOfferFromOpponent = false,
                        opponentNotice = if (state.rematchOfferedByMe) OpponentNotice.REMATCH_DECLINED else state.opponentNotice
                    )
                    "accept" -> {
                        if (!state.rematchOfferedByMe || msg.newGameId.isEmpty()) return
                        startRematch(newGameId = msg.newGameId, iAmWhiteNow = state.myColor == PieceColor.BLACK)
                    }
                }
            }
            is GameMessage.SignedMsg -> {
                val auth = sessionAuth
                if (auth == null) {
                    NetworkLog.log("GAME", "Signed envelope before session setup rejected")
                    return
                }
                if (!auth.verify("${incomingDirection()}|${msg.seq}|${msg.inner}", msg.tag)) {
                    NetworkLog.log("GAME", "Message with invalid authentication tag rejected")
                    _uiState.value = _uiState.value.copy(opponentUntrusted = true)
                    return
                }
                if (!auth.acceptSeq(msg.seq)) {
                    NetworkLog.log("GAME", "Replay of message #${msg.seq} rejected")
                    return
                }
                val decrypted = auth.decrypt(msg.inner)
                if (decrypted == null) {
                    NetworkLog.log("GAME", "Could not decrypt message, discarded")
                    return
                }
                runCatching { handleNetworkMessage(GameMessage.fromJson(decrypted), verified = true) }
            }
            is GameMessage.ProfileImagesMsg -> {
                if (!belongsToCurrentGame(msg.gameId)) return
                val avatar = msg.avatarBase64?.let(::acceptedIncomingImage)
                val background = msg.backgroundBase64?.let(::acceptedIncomingImage)
                if (avatar == null && background == null) return
                val current = _uiState.value.opponentProfile
                if (current == null) {
                    val prev = pendingOpponentImages
                    pendingOpponentImages = Pair(avatar ?: prev?.first, background ?: prev?.second)
                    return
                }
                val saved = FriendsStore.mergeOpponent(
                    userId = current.userId,
                    name = current.name,
                    elo = current.elo,
                    avatarBase64 = avatar,
                    backgroundBase64 = background
                )
                _uiState.value = _uiState.value.copy(
                    opponentProfile = current.copy(
                        avatarBase64 = saved.avatarBase64,
                        backgroundBase64 = saved.backgroundBase64
                    )
                )
            }
            is GameMessage.PingMsg -> Unit
            is GameMessage.SpectatorCountMsg -> {
                if (isNetworkHost) return
                _uiState.value = _uiState.value.copy(spectatorCount = msg.count.coerceIn(0, MAX_SPECTATORS))
            }
            is GameMessage.TimeoutMsg -> {
                if (!belongsToCurrentGame(msg.gameId)) return
                val state = _uiState.value
                if (state.status != GameStatus.ONGOING) return
                val flagged = if (msg.flaggedWhite) PieceColor.WHITE else PieceColor.BLACK
                if (flagged != state.myColor) {
                    declareNetworkTimeout(flagged, sendClaim = false)
                } else {
                    val mine = clock?.state?.value?.let {
                        if (state.myColor == PieceColor.WHITE) it.whiteMillis else it.blackMillis
                    } ?: 0L
                    if (mine <= CLOCK_TOLERANCE_MS) {
                        declareNetworkTimeout(flagged, sendClaim = false)
                    } else {
                        NetworkLog.log("GAME", "Rejected flag claim: our clock shows $mine ms left")
                    }
                }
            }
        }
    }

    private fun onOpponentMove(msg: GameMessage.MoveMsg) {
        val state = _uiState.value
        if (state.status != GameStatus.ONGOING) return

        if (msg.gameId.isNotEmpty()) {
            if (networkGameId.isEmpty()) {
                networkGameId = msg.gameId
            } else if (msg.gameId != networkGameId) {
                return
            }
        }

        if (msg.ply > 0 && msg.ply != currentPly + 1) {
            if (msg.ply <= currentPly) return
            NetworkLog.log("GAME", "Move gap: expected #${currentPly + 1}, got #${msg.ply}")
            return
        }

        val opponentColor = state.myColor.opposite()
        if (state.board.sideToMove != opponentColor) return

        val move = Notation.fromUci(state.board, msg.uci) ?: return
        currentPly = if (msg.ply > 0) msg.ply else currentPly + 1

        val limit = lastNetworkTimeControl?.let { it.initialSeconds * 1000L + 60_000L }
        val increment = lastNetworkTimeControl?.let { it.incrementSeconds * 1000L } ?: 0L
        // Our own clock has been running the opponent's time while they thought, so their claim
        // may not exceed it by more than the increment and network slack.
        val allowedMax = clock?.remainingMillis(opponentColor)
            ?.let { PeerLimits.maxOpponentClockAfterMove(it, increment, CLOCK_TOLERANCE_MS) }
            ?: limit ?: Long.MAX_VALUE
        if (msg.remainingMillisSelf >= 0 &&
            (limit == null || msg.remainingMillisSelf <= limit) &&
            msg.remainingMillisSelf <= allowedMax
        ) {
            // The reported time already includes the increment; makeMove below adds it again.
            clock?.applyRemoteTime(opponentColor, (msg.remainingMillisSelf - increment).coerceAtLeast(0))
        } else if (msg.remainingMillisSelf > 0) {
            NetworkLog.log("GAME", "Invalid clock value from opponent rejected: ${msg.remainingMillisSelf}")
        }

        opponentFlagJob?.cancel()
        opponentFlagJob = null
        makeMove(move, sendToNetwork = false)
    }

    private fun onOpponentProfile(msg: GameMessage.ProfileMsg) {
        val myGeneration = sessionGeneration
        if (sessionAuth != null) {
            NetworkLog.log("GAME", "Repeated profile in current session ignored")
            return
        }
        if (!PeerLimits.isPlausibleProfile(msg)) {
            // Nothing of it is stored: no key, no friend entry. The connection is closed.
            NetworkLog.log("GAME", "Profile with out-of-range fields rejected, disconnecting")
            transport?.disconnect()
            return
        }
        val peers = knownPeers
        if (peers == null) {
            NetworkLog.log("GAME", "Key store not ready, profile rejected")
            return
        }
        val trust = peers.verifyAndRemember(
            userId = msg.userId,
            publicKey = msg.publicKey.ifBlank { null },
            signedData = peers.profilePayload(
                msg.userId, msg.name, msg.elo,
                msg.avatarBase64, msg.backgroundBase64, msg.ephemeralKey
            ),
            signature = msg.signature.ifBlank { null }
        )
        if (trust == TrustResult.FIRST_SEEN && msg.publicKey.isNotBlank()) {
            _uiState.value = _uiState.value.copy(newPeerFingerprint = DeviceKeys.fingerprintOf(msg.publicKey))
        }
        if (trust == TrustResult.IMPERSONATION || trust == TrustResult.BAD_SIGNATURE) {
            _uiState.value = _uiState.value.copy(opponentUntrusted = true)
            return
        }

        val mine = ephemeralKeys
        val secret = if (mine != null && msg.ephemeralKey.isNotBlank()) {
            DeviceKeys.sharedSecretWith(mine, msg.ephemeralKey)
        } else {
            NetworkLog.log("GAME", "Opponent sent no session key (version ${msg.protocolVersion})")
            null
        }
        sessionAuth = secret?.let { SessionAuth(it) }

        if (myGeneration != sessionGeneration) {
            sessionAuth = null
            NetworkLog.log("GAME", "Profile processed after disconnect, discarded")
            return
        }
        if (!isNetworkHost && networkGameId.isEmpty() && msg.gameId.isNotEmpty()) {
            networkGameId = msg.gameId
        }
        if (!isNetworkHost && msg.initialSeconds > 0) {
            lastNetworkTimeControl = TimeControl(
                label = "",
                initialSeconds = msg.initialSeconds,
                incrementSeconds = msg.incrementSeconds
            )
        }
        markReadyIfPossible()

        val unexpected = expectedOpponentUserId?.let { it != msg.userId } == true
        if (unexpected) {
            NetworkLog.log("GAME", "Opponent is not the player picked in the nearby list")
        }
        _uiState.value = _uiState.value.copy(opponentUnverified = trust == TrustResult.UNSIGNED || unexpected)

        val pending = pendingOpponentImages
        pendingOpponentImages = null
        val saved = FriendsStore.mergeOpponent(
            userId = msg.userId,
            name = msg.name,
            elo = msg.elo,
            avatarBase64 = msg.avatarBase64?.let(::acceptedIncomingImage) ?: pending?.first,
            backgroundBase64 = msg.backgroundBase64?.let(::acceptedIncomingImage) ?: pending?.second,
            rated = msg.rated
        )
        _uiState.value = _uiState.value.copy(
            opponentProfile = Profile(
                msg.userId, msg.name, saved.avatarBase64, saved.backgroundBase64,
                msg.elo, levelChosen = true, rated = msg.rated
            )
        )
    }

    private fun endNetworkSession() {
        val state = _uiState.value
        // The players lost each other: spectators see the game end as interrupted.
        stopSpectating(if (state.status == GameStatus.ONGOING) SpectatorResults.interrupted else null)
        opponentFlagJob?.cancel()
        opponentFlagJob = null
        clock?.stop()
        heartbeat?.stop()
        sessionAuth = null
        ephemeralKeys = null
        unsubscribeMessages?.invoke()
        unsubscribeMessages = null
    }

    /**
     * Leaves the game screen. A network game is left for good (a loss if it was still going);
     * a game against the AI is only paused and saved.
     */
    fun leaveNetworkGame() {
        val state = _uiState.value

        if (state.mode != GameMode.VS_PLAYER_NETWORK) {
            cancelAi()
            clock?.stop()
            persistIfResumable()
            persistLocal()
            return
        }

        val leftMidGame = state.status == GameStatus.ONGOING && state.handshake == HandshakeState.PLAYING
        stopSpectating(if (leftMidGame) SpectatorResults.leftBy(state.myColor) else null)
        if (leftMidGame) {
            applyNetworkResultElo(0.0)
        }
        opponentFlagJob?.cancel()
        opponentFlagJob = null
        val leaveQueued = sendGameMessage(GameMessage.LeaveMsg(state.myColor == PieceColor.WHITE, networkGameId))
        handshakeTimeoutJob?.cancel()
        handshakeTimeoutJob = null
        clock?.stop()

        ephemeralKeys = null
        sessionAuth = null
        heartbeat?.stop()
        heartbeat = null
        unsubscribeMessages?.invoke()
        unsubscribeMessages = null
        connectionWatcher?.cancel()
        connectionWatcher = null

        val t = transport ?: return
        transport = null
        if (!leaveQueued) {
            t.disconnect()
            return
        }
        // Give the leave message a moment to go out before the connection is closed.
        val job = viewModelScope.launch {
            delay(LEAVE_FLUSH_MS)
            t.disconnect()
            pendingLeave = null
        }
        pendingLeave = job to t
    }

    fun offerRematch() {
        val state = _uiState.value
        if (state.status == GameStatus.ONGOING || state.rematchOfferedByMe) return
        if (!sendGameMessage(GameMessage.RematchMsg("offer", networkGameId))) return
        _uiState.value = _uiState.value.copy(rematchOfferedByMe = true)
    }

    fun declineRematch() {
        sendGameMessage(GameMessage.RematchMsg("decline", networkGameId))
        _uiState.value = _uiState.value.copy(rematchOfferFromOpponent = false)
    }

    fun acceptRematch() {
        if (!_uiState.value.rematchOfferFromOpponent) return
        acceptRematchInternal()
    }

    private fun acceptRematchInternal() {
        val newId = java.util.UUID.randomUUID().toString()
        if (!sendGameMessage(GameMessage.RematchMsg("accept", networkGameId, newId))) return
        startRematch(newGameId = newId, iAmWhiteNow = _uiState.value.myColor == PieceColor.BLACK)
    }

    private fun startRematch(newGameId: String, iAmWhiteNow: Boolean) {
        val state = _uiState.value
        val timeControl = lastNetworkTimeControl ?: TimeControl.BLITZ_5_0

        networkGameId = newGameId
        networkResultRecorded = false
        opponentFlagJob?.cancel()
        opponentFlagJob = null
        currentPly = 0
        val start = Board.startPosition()
        resetHistory(start)

        _clockState.value = null
        _uiState.value = GameUiState(
            board = start,
            startBoard = start,
            mode = GameMode.VS_PLAYER_NETWORK,
            myColor = if (iAmWhiteNow) PieceColor.WHITE else PieceColor.BLACK,
            gameStarted = true,
            connectionState = state.connectionState,
            opponentProfile = state.opponentProfile,
            handshake = state.handshake,
            activeTransport = state.activeTransport,
            opponentUnverified = state.opponentUnverified,
            chatMessages = state.chatMessages,
            spectatorCount = state.spectatorCount
        )
        setupClock(timeControl)
    }

    private fun declareNetworkTimeout(flagged: PieceColor, sendClaim: Boolean) {
        val state = _uiState.value
        if (state.status != GameStatus.ONGOING) return
        opponentFlagJob?.cancel()
        opponentFlagJob = null
        clock?.stop()
        // The flag loses only if the other side could still mate.
        val draw = !ChessEngine.canMate(state.board, flagged.opposite())
        _uiState.value = state.copy(
            status = if (draw) GameStatus.TIMEOUT_DRAW else GameStatus.TIMEOUT,
            timedOutSide = flagged
        )
        if (sendClaim) {
            sendGameMessage(GameMessage.TimeoutMsg(flagged == PieceColor.WHITE, networkGameId))
        }
        applyNetworkResultElo(
            when {
                draw -> 0.5
                flagged == state.myColor -> 0.0
                else -> 1.0
            }
        )
    }

    private fun applyNetworkResultElo(result: Double) {
        if (networkResultRecorded) return
        networkResultRecorded = true
        val opponentElo = _uiState.value.opponentProfile?.elo ?: 1200
        ProfileStore.applyEloDelta(opponentElo, result)
        // Network games count in the statistics and the rating graph, like games against the AI.
        Stats.recordResult(result)
    }

    fun resign() {
        val state = _uiState.value
        if (state.status != GameStatus.ONGOING) return
        clock?.stop()
        // On one phone the side to move gives up.
        val resigned = if (state.mode == GameMode.LOCAL) state.board.sideToMove else state.myColor
        _uiState.value = state.copy(status = GameStatus.RESIGNATION, resignedSide = resigned)
        when (state.mode) {
            GameMode.VS_PLAYER_NETWORK -> {
                sendGameMessage(GameMessage.ResignMsg(state.myColor == PieceColor.WHITE, networkGameId))
                applyNetworkResultElo(0.0)
            }
            GameMode.VS_AI, GameMode.VS_COACH -> {
                cancelAi()
                recordAiResult(state.aiDifficulty, 0.0, state.maiaElo)
                if (state.mode == GameMode.VS_AI) clearSavedGame()
            }
            GameMode.LOCAL -> clearLocal()
            GameMode.PUZZLE -> Unit
        }
    }

    fun offerDraw() {
        val state = _uiState.value
        if (state.mode != GameMode.VS_PLAYER_NETWORK || state.status != GameStatus.ONGOING || state.drawOfferSentByMe) return
        if (!sendGameMessage(GameMessage.DrawOfferMsg(null, networkGameId))) return
        _uiState.value = state.copy(drawOfferSentByMe = true)
    }

    fun respondToDrawOffer(accept: Boolean) {
        val state = _uiState.value
        if (!state.drawOfferFromOpponent || state.status != GameStatus.ONGOING) return
        if (!sendGameMessage(GameMessage.DrawOfferMsg(accept, networkGameId))) {
            _uiState.value = state.copy(drawOfferFromOpponent = false)
            return
        }
        if (accept) {
            clock?.stop()
            _uiState.value = state.copy(status = GameStatus.DRAW_AGREEMENT, drawOfferFromOpponent = false)
            applyNetworkResultElo(0.5)
        } else {
            _uiState.value = state.copy(drawOfferFromOpponent = false)
        }
    }

    fun dismissOpponentNotice() {
        if (_uiState.value.opponentNotice != null) {
            _uiState.value = _uiState.value.copy(opponentNotice = null)
        }
    }

    fun sendChatMessage(text: String) {
        val state = _uiState.value
        if (state.mode != GameMode.VS_PLAYER_NETWORK || text.isBlank()) return
        val trimmed = text.trim().take(MAX_CHAT_TEXT_CHARS)
        if (!sendGameMessage(GameMessage.ChatMsg(text = trimmed, gameId = networkGameId))) return
        _uiState.value = _uiState.value.copy(
            chatMessages = (_uiState.value.chatMessages + ChatEntry(trimmed, null, fromMe = true))
                .takeLast(MAX_CHAT_ENTRIES)
        )
    }

    fun sendChatImage(base64: String) {
        val state = _uiState.value
        if (state.mode != GameMode.VS_PLAYER_NETWORK) return
        if (base64.length > MAX_CHAT_IMAGE_CHARS) {
            NetworkLog.log("GAME", "Image too large to send")
            return
        }
        if (!sendGameMessage(GameMessage.ChatMsg(imageBase64 = base64, gameId = networkGameId))) return
        _uiState.value = _uiState.value.copy(
            chatMessages = (_uiState.value.chatMessages + ChatEntry(null, base64, fromMe = true))
                .takeLast(MAX_CHAT_ENTRIES)
        )
    }

    fun markChatRead() {
        _uiState.value = _uiState.value.copy(unreadChatCount = 0)
    }

    // endregion

    // region Spectators

    /**
     * Once a LAN game is under way, the host opens its spectator socket and both players announce
     * the game's tag; players who chose not to be visible on the network are not watchable.
     */
    private fun onStateForSpectators(state: GameUiState) {
        if (state.mode != GameMode.VS_PLAYER_NETWORK) return
        spectators?.update(spectatorSnapshot(state))
        if (spectatingDecided) return
        val live = state.handshake == HandshakeState.PLAYING &&
            state.connectionState == ConnectionState.CONNECTED &&
            state.activeTransport == TransportType.LAN
        if (!live) return
        val ctx = appContext ?: return
        spectatingDecided = true
        if (!cc.skysparkle.matewave.presence.PresenceSettings(ctx).announceEnabled) return
        spectateTag = SpectatorAdvert.tagOf(networkGameId)
        if (spectateTag.isEmpty()) return
        if (isNetworkHost) startSpectatorHub(ctx) else advertiseGame(ctx, SpectatorAdvert.State(spectateTag, 0))
    }

    private fun startSpectatorHub(ctx: android.content.Context) {
        val generation = sessionGeneration
        val hub = SpectatorHub(log = { NetworkLog.log("SPECTATE", it) })
        viewModelScope.launch {
            var serving = false
            try {
                // Spectators come over Wi-Fi; other interfaces (mobile data) are not listened on.
                val port = withContext(Dispatchers.IO) {
                    runCatching { hub.start(cc.skysparkle.matewave.share.LocalNetwork.wifiInet4()) }.getOrNull()
                }
                if (port == null) NetworkLog.log("SPECTATE", "Could not open the spectator port")
                // The game may have ended while the port was opening.
                if (port == null || generation != sessionGeneration || !spectatingDecided || spectateTag.isEmpty()) return@launch
                val broadcaster = SpectatorBroadcaster(hub)
                broadcaster.update(spectatorSnapshot(_uiState.value))
                spectators = broadcaster
                serving = true
                spectatorCountJob = viewModelScope.launch { hub.count.collect { onSpectatorCount(it) } }
                advertiseGame(ctx, SpectatorAdvert.State(spectateTag, port))
                NetworkLog.log("SPECTATE", "Spectators can join on port $port")
            } finally {
                if (!serving) hub.close()
            }
        }
    }

    private fun onSpectatorCount(count: Int) {
        if (_uiState.value.spectatorCount != count) {
            _uiState.value = _uiState.value.copy(spectatorCount = count)
        }
        if (count != lastSentSpectatorCount && canSendGameMessages() &&
            sendGameMessage(GameMessage.SpectatorCountMsg(count, networkGameId))
        ) {
            lastSentSpectatorCount = count
        }
    }

    private fun advertiseGame(ctx: android.content.Context, state: SpectatorAdvert.State) {
        if (SpectatorAdvert.update(state)) cc.skysparkle.matewave.network.Transports.lan(ctx).republishProfile()
    }

    /** Ends spectating for this session; [final] tells spectators how a game cut short ended. */
    private fun stopSpectating(final: SpectatorResult? = null) {
        spectatorWatcher?.cancel()
        spectatorWatcher = null
        spectatorCountJob?.cancel()
        spectatorCountJob = null
        spectators?.let { broadcaster ->
            val last = final?.let { spectatorSnapshot(_uiState.value).copy(result = it) }
            broadcaster.close(last)
        }
        spectators = null
        spectatingDecided = false
        spectateTag = ""
        spectatorPlayers = null
        spectatorPlayersKey = ""
        lastSentSpectatorCount = 0
        appContext?.let { ctx ->
            if (SpectatorAdvert.clear()) cc.skysparkle.matewave.network.Transports.lan(ctx).republishProfile()
        }
        if (_uiState.value.spectatorCount != 0) {
            _uiState.value = _uiState.value.copy(spectatorCount = 0)
        }
    }

    private fun spectatorSnapshot(state: GameUiState): SpectatorSnapshot {
        val opponent = state.opponentProfile
        val key = networkGameId + "|" + (opponent?.userId ?: "")
        val players = spectatorPlayers?.takeIf { spectatorPlayersKey == key } ?: run {
            val me = ProfileStore.get()
            // 0 hides the rating: only Lichess ratings are shown to others.
            val mine = SpectatorPlayer(me.userId, me.name, if (me.rated) me.elo else 0)
            val theirs = SpectatorPlayer(
                opponent?.userId ?: "", opponent?.name ?: "", opponent?.takeIf { it.rated }?.elo ?: 0
            )
            (if (state.myColor == PieceColor.WHITE) mine to theirs else theirs to mine).also {
                spectatorPlayers = it
                spectatorPlayersKey = key
            }
        }
        val timeControl = lastNetworkTimeControl
        return SpectatorSnapshot(
            gameId = networkGameId,
            white = players.first,
            black = players.second,
            movesUci = moveLog.toList(),
            initialSeconds = timeControl?.initialSeconds ?: 0,
            incrementSeconds = timeControl?.incrementSeconds ?: 0,
            clock = clock?.state?.value?.let { SpectatorClock(it.whiteMillis, it.blackMillis, it.running) },
            result = SpectatorResults.of(
                state.status, state.board.sideToMove, state.timedOutSide, state.resignedSide, state.opponentLeftMidGame
            )
        )
    }

    // endregion

    // region Clock

    private fun disposeClock() {
        clockCollectorJob?.cancel()
        clockCollectorJob = null
        clock?.stop()
        clock = null
    }

    private fun setupClock(
        timeControl: TimeControl,
        startSide: PieceColor = PieceColor.WHITE,
        restoreWhiteMillis: Long = -1,
        restoreBlackMillis: Long = -1
    ) {
        disposeClock()
        opponentFlagJob?.cancel()
        opponentFlagJob = null
        val newClock = GameClock(timeControl, viewModelScope)
        clock = newClock
        clockCollectorJob = viewModelScope.launch {
            newClock.state.collect { cs -> onClockTick(cs) }
        }
        if (restoreWhiteMillis >= 0 || restoreBlackMillis >= 0) {
            newClock.restore(restoreWhiteMillis, restoreBlackMillis)
        }
        newClock.start(startSide)
    }

    private fun onClockTick(cs: ClockState) {
        _clockState.value = cs
        val current = _uiState.value
        // Spectators get the clock as before, when it was part of the game state.
        if (spectatorWatcher?.isActive == true) onStateForSpectators(current)
        val flag = cs.flagged
        if (flag == null || current.status != GameStatus.ONGOING) return
        when (current.mode) {
            GameMode.VS_PLAYER_NETWORK -> {
                if (flag == current.myColor) {
                    declareNetworkTimeout(flag, sendClaim = true)
                } else if (opponentFlagJob?.isActive != true) {
                    // The opponent's move may still be on its way: wait a moment before claiming.
                    val plyAtFlag = currentPly
                    opponentFlagJob = viewModelScope.launch {
                        delay(OPPONENT_FLAG_GRACE_MS)
                        val st = _uiState.value
                        if (st.status == GameStatus.ONGOING &&
                            currentPly == plyAtFlag &&
                            clock?.state?.value?.flagged == flag
                        ) {
                            declareNetworkTimeout(flag, sendClaim = true)
                        }
                    }
                }
            }
            GameMode.VS_AI, GameMode.VS_COACH -> {
                cancelAi()
                val draw = !ChessEngine.canMate(current.board, flag.opposite())
                val result = when {
                    draw -> 0.5
                    flag == current.myColor -> 0.0
                    else -> 1.0
                }
                recordAiResult(current.aiDifficulty, result, current.maiaElo)
                if (current.mode == GameMode.VS_AI) clearSavedGame()
                _uiState.value = current.copy(
                    status = if (draw) GameStatus.TIMEOUT_DRAW else GameStatus.TIMEOUT,
                    timedOutSide = flag
                )
            }
            GameMode.LOCAL -> {
                val draw = !ChessEngine.canMate(current.board, flag.opposite())
                _uiState.value = current.copy(
                    status = if (draw) GameStatus.TIMEOUT_DRAW else GameStatus.TIMEOUT,
                    timedOutSide = flag
                )
                clearLocal()
            }
            GameMode.PUZZLE -> Unit
        }
    }

    // endregion

    // region Stockfish analysis

    private var analysisJob: Job? = null
    private var analysisStart: Board? = null
    private val analysisBoards = ArrayList<Board>()
    private val analysisMoves = ArrayList<Move>()
    private val analysisSans = ArrayList<String>()
    private val positionScores = ArrayList<PositionScore?>()

    private fun bookPliesOf(start: Board): Int = if (Notation.isStandardStart(start)) {
        cc.skysparkle.matewave.openings.OpeningBook.bookDepth(analysisSans)
    } else 0

    private fun analysisAllowed(): Boolean {
        val context = appContext ?: return false
        // "Vs Coach" asks for Stockfish when the evaluation bar, the marks or the upgraded note need it.
        if (_uiState.value.mode == GameMode.VS_COACH && CoachModeSettings.load(context).engineNeeded) return true
        return AnalysisSettings.enabled(context)
    }

    /**
     * The game on the board for the review screen, with the scores Stockfish already found while
     * it was played, so the review does not search those positions again.
     */
    fun reviewSource(): cc.skysparkle.matewave.analysis.ReviewSource? {
        val state = _uiState.value
        if (state.mode == GameMode.PUZZLE || state.moveSans.isEmpty()) return null
        val sameLine = analysisStart === state.startBoard && analysisSans == state.moveSans
        return cc.skysparkle.matewave.analysis.ReviewSource(
            startBoard = state.startBoard,
            sans = state.moveSans,
            finalStatus = state.status,
            timedOutSide = state.timedOutSide,
            resignedSide = state.resignedSide,
            flipped = state.mode != GameMode.LOCAL && state.myColor == PieceColor.BLACK,
            playerColor = if (state.mode != GameMode.LOCAL) state.myColor else null,
            knownScores = if (sameLine) positionScores.toList() else emptyList(),
            key = "current:" + System.identityHashCode(state.startBoard) + ":" + state.moveSans.size
        )
    }

    /** Marks the moves of the game in the background; a pass already running picks up new moves. */
    private fun scheduleAnalysis() {
        if (appContext == null) return
        if (_uiState.value.mode == GameMode.PUZZLE) return
        if (!analysisAllowed()) return
        if (analysisJob?.isActive == true) return
        analysisJob = viewModelScope.launch { runAnalysis() }
    }

    private suspend fun runAnalysis() {
        while (true) {
            val state = _uiState.value
            if (state.mode == GameMode.PUZZLE) return
            if (!syncAnalysisLine(state)) return
            if (!analysisAllowed()) return
            val start = state.startBoard
            val count = analysisMoves.size
            val bookPlies = bookPliesOf(start)

            // Positions before book moves need no score: those moves are marked as theory.
            val ply = (bookPlies..count).firstOrNull { positionScores[it] == null && terminalWin(it, state) == null }
            if (ply == null) {
                publishMarks(state, bookPlies)
                return
            }
            val eval = Stockfish.evaluate(analysisBoards[ply].toFen()) ?: return
            if (_uiState.value.startBoard !== start || analysisStart !== start) continue
            positionScores[ply] = MoveClassifier.scoreOf(eval)
            publishMarks(_uiState.value, bookPlies)
        }
    }

    /** Brings the analysed line up to the game's moves; false if they cannot be followed. */
    private fun syncAnalysisLine(state: GameUiState): Boolean {
        val sameGame = analysisStart === state.startBoard &&
            state.moveSans.size >= analysisSans.size &&
            state.moveSans.subList(0, analysisSans.size) == analysisSans
        if (!sameGame) {
            analysisStart = state.startBoard
            analysisBoards.clear(); analysisMoves.clear(); analysisSans.clear(); positionScores.clear()
            analysisBoards.add(state.startBoard)
            positionScores.add(null)
        }
        for (i in analysisSans.size until state.moveSans.size) {
            val board = analysisBoards.last()
            val move = Notation.fromSan(board, state.moveSans[i]) ?: return false
            analysisMoves.add(move)
            analysisSans.add(state.moveSans[i])
            analysisBoards.add(ChessEngine.applyMove(board, move))
            positionScores.add(null)
        }
        return true
    }

    /** The mover's winning chance when the game ended on reaching position [ply]; null otherwise. */
    private fun terminalWin(ply: Int, state: GameUiState): Double? {
        if (ply == 0) return null
        val board = analysisBoards[ply]
        if (ChessEngine.legalMoves(board).isEmpty()) {
            return if (ChessEngine.isInCheck(board, board.sideToMove)) 100.0 else 50.0
        }
        val drawn = state.status == GameStatus.DRAW_REPETITION || state.status == GameStatus.DRAW_50_MOVES ||
            state.status == GameStatus.DRAW_MATERIAL
        return if (drawn && ply == analysisMoves.size && state.moveSans.size == ply) 50.0 else null
    }

    private fun publishMarks(state: GameUiState, bookPlies: Int) {
        if (state.startBoard !== analysisStart) return
        val marks = ArrayList<MoveMark?>(analysisMoves.size)
        val bestSans = ArrayList<String?>(analysisMoves.size)
        for (i in analysisMoves.indices) {
            val before = positionScores[i]
            val after = positionScores[i + 1]
            val ended = if (after == null) terminalWin(i + 1, state) else null
            marks.add(
                when {
                    i < bookPlies -> MoveMark.BOOK
                    before == null || (after == null && ended == null) -> null
                    else -> MoveClassifier.classify(
                        analysisBoards[i], analysisMoves[i], before, after, ended,
                        inBook = false, previous = marks.getOrNull(i - 1)
                    )
                }
            )
            bestSans.add(
                before?.bestMove?.let { uci ->
                    Notation.fromUci(analysisBoards[i], uci)?.let { Notation.toSan(analysisBoards[i], it) }
                }
            )
        }
        val current = _uiState.value
        if (current.startBoard !== analysisStart || current.moveSans.size < marks.size) return
        val notes = upgradeCoachNotes(current, marks, bookPlies)
        val base = if (notes != null) current.copy(coachNotes = notes) else current
        val prefs = appContext?.let { CoachModeSettings.load(it) } ?: CoachModePrefs()
        val card = if (base.mode == GameMode.VS_COACH) coachCardFor(base, prefs) else base.coachNote
        val win = whiteWinNow(base)
        if (base.moveMarks != marks || base.coachNotes != current.coachNotes ||
            base.coachNote != card || base.moveBestSans != bestSans || base.whiteWin != win
        ) {
            _uiState.value = base.copy(
                moveMarks = marks, coachNote = card, moveBestSans = bestSans, whiteWin = win
            )
        }
    }

    /** White's winning chance in the current position: from the terminal result or the last scored ply. */
    private fun whiteWinNow(state: GameUiState): Double? {
        when (state.status) {
            GameStatus.CHECKMATE -> return if (state.board.sideToMove == PieceColor.WHITE) 0.0 else 100.0
            GameStatus.STALEMATE, GameStatus.DRAW_50_MOVES, GameStatus.DRAW_REPETITION,
            GameStatus.DRAW_MATERIAL, GameStatus.DRAW_AGREEMENT, GameStatus.TIMEOUT_DRAW -> return 50.0
            else -> {}
        }
        val startSide = state.startBoard.sideToMove
        for (ply in state.moveSans.size downTo 0) {
            val score = positionScores.getOrNull(ply) ?: continue
            val side = if (ply % 2 == 0) startSide else startSide.opposite()
            return if (side == PieceColor.WHITE) score.bestWin else 100.0 - score.bestWin
        }
        return null
    }

    /** Rewrites the stored coach notes with the Stockfish mark and best move once the analysis knows them. */
    private fun upgradeCoachNotes(
        state: GameUiState,
        marks: List<MoveMark?>,
        bookPlies: Int
    ): List<VsCoachNote?>? {
        if (state.mode != GameMode.VS_COACH || state.coachNotes.isEmpty()) return null
        var changed = false
        val out = ArrayList<VsCoachNote?>(maxOf(state.coachNotes.size, marks.size))
        for (i in state.coachNotes.indices) {
            val note = state.coachNotes[i]
            if (note == null) {
                out.add(null)
                continue
            }
            val mark = marks.getOrNull(i)
            if (note.opponent || note.ply != i || mark == null || i >= analysisMoves.size ||
                i + 1 >= analysisBoards.size
            ) {
                out.add(note)
                continue
            }
            val board = analysisBoards[i]
            val bestSan = positionScores.getOrNull(i)?.bestMove?.let { uci ->
                Notation.fromUci(board, uci)?.let { Notation.toSan(board, it) }
            }
            if (mark == note.mark && bestSan == note.bestSan) {
                out.add(note)
                continue
            }
            out.add(
                VsCoachFeedback.note(
                    i, board, analysisMoves[i], analysisBoards[i + 1],
                    mark = mark, bestSan = bestSan, bookMove = i < bookPlies, res = appContext?.resources
                )
            )
            changed = true
        }
        return if (changed) out else null
    }

    // endregion

    override fun onCleared() {
        analysisJob?.cancel()
        aiJob?.cancel()
        handshakeTimeoutJob?.cancel()
        opponentFlagJob?.cancel()
        pendingLeave?.first?.cancel()
        pendingLeave?.second?.disconnect()
        pendingLeave = null
        stopSpectating()
        persistIfResumable()
        clock?.stop()

        ephemeralKeys = null
        sessionAuth = null
        heartbeat?.stop()
        heartbeat = null
        unsubscribeMessages?.invoke()
        unsubscribeMessages = null
        connectionWatcher?.cancel()
        connectionWatcher = null
        transport?.disconnect()

        super.onCleared()
    }

    private companion object {
        const val MAX_COACH_HISTORY = 200
        const val MAX_CHAT_TEXT_CHARS = 8_000
        const val MAX_CHAT_IMAGE_CHARS = 400_000
        const val CLOCK_TOLERANCE_MS = 2_000L
        const val MAX_CHAT_ENTRIES = 200
        const val HANDSHAKE_TIMEOUT_MS = 20_000L
        const val OPPONENT_FLAG_GRACE_MS = 4_000L
        const val LEAVE_FLUSH_MS = 700L
        const val PREMOVE_DELAY_MS = 120L
    }
}
