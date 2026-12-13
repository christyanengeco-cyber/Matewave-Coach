package cc.skysparkle.matewave.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cc.skysparkle.matewave.analysis.ReviewSource
import cc.skysparkle.matewave.audio.SoundManager
import cc.skysparkle.matewave.clock.ClockState
import cc.skysparkle.matewave.engine.Board
import cc.skysparkle.matewave.engine.ChessEngine
import cc.skysparkle.matewave.engine.GameStatus
import cc.skysparkle.matewave.engine.Move
import cc.skysparkle.matewave.engine.PieceColor
import cc.skysparkle.matewave.engine.PieceType
import cc.skysparkle.matewave.lichess.LichessAccount
import cc.skysparkle.matewave.lichess.LichessAuth
import cc.skysparkle.matewave.lichess.LichessClient
import cc.skysparkle.matewave.lichess.LichessMoves
import cc.skysparkle.matewave.lichess.LichessUnauthorized
import cc.skysparkle.matewave.settings.Haptics
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject

data class LichessSide(val name: String, val rating: Int?, val title: String?, val provisional: Boolean)

data class LichessChatLine(val user: String, val text: String, val mine: Boolean)

data class LichessGameState(
    val gameId: String = "",
    val loading: Boolean = true,
    /** The stream dropped and is being reopened. */
    val reconnecting: Boolean = false,
    val myColor: PieceColor = PieceColor.WHITE,
    val white: LichessSide = LichessSide("?", null, null, false),
    val black: LichessSide = LichessSide("?", null, null, false),
    val speed: String = "",
    val rated: Boolean = false,
    /** Seconds and increment of a real-time game; null for correspondence. */
    val clockInitialMs: Long? = null,
    val clockIncrementMs: Long? = null,
    val startBoard: Board = Board.startPosition(),
    val board: Board = Board.startPosition(),
    val sans: List<String> = emptyList(),
    val moves: List<Move> = emptyList(),
    val lastMove: Move? = null,
    /** Lichess's status name: "started", "mate", "resign", "outoftime", "draw", "aborted", … */
    val status: String = "created",
    /** "white" or "black" once the game is won. */
    val winner: String? = null,
    val selectedSquare: Int? = null,
    val legalTargets: List<Move> = emptyList(),
    val premove: Move? = null,
    val pendingPromotion: PendingPromotion? = null,
    val drawOfferFromOpponent: Boolean = false,
    val drawOfferSent: Boolean = false,
    val takebackFromOpponent: Boolean = false,
    val takebackSent: Boolean = false,
    /** The opponent left; the player may claim the win after these seconds (0 = now). */
    val opponentGoneSeconds: Int? = null,
    val chat: List<LichessChatLine> = emptyList(),
    val unreadChat: Int = 0,
    /** A move or action Lichess refused, shown briefly. */
    val error: String? = null
) {
    val ongoing: Boolean get() = status == "started" || status == "created"
    val myTurn: Boolean get() = ongoing && board.sideToMove == myColor
    val me: LichessSide get() = if (myColor == PieceColor.WHITE) white else black
    val opponent: LichessSide get() = if (myColor == PieceColor.WHITE) black else white

    /** The app's status for badges and the review. */
    val gameStatus: GameStatus
        get() = when (status) {
            "started", "created" -> GameStatus.ONGOING
            "mate" -> GameStatus.CHECKMATE
            "resign", "noStart", "cheat" -> GameStatus.RESIGNATION
            "outoftime", "timeout" -> if (winner == null) GameStatus.TIMEOUT_DRAW else GameStatus.TIMEOUT
            "stalemate" -> GameStatus.STALEMATE
            else -> if (winner != null) GameStatus.RESIGNATION else GameStatus.DRAW_AGREEMENT
        }

    /** The side that lost by resignation or time, for the badges. */
    val loserSide: PieceColor?
        get() = when (winner) {
            "white" -> PieceColor.BLACK
            "black" -> PieceColor.WHITE
            else -> null
        }
}

/**
 * A game on Lichess through the Board API: the stream brings the moves and clocks, moves and
 * offers go back as requests. No engine help of any kind is shown while the game is on, as the
 * Lichess rules require.
 */
class LichessGameViewModel(app: Application) : AndroidViewModel(app) {
    private val context get() = getApplication<Application>()

    private val _state = MutableStateFlow(LichessGameState())
    val state: StateFlow<LichessGameState> = _state

    private val _clock = MutableStateFlow<ClockState?>(null)
    val clock: StateFlow<ClockState?> = _clock

    private var streamJob: Job? = null
    private var tickJob: Job? = null

    /** Server clock as last reported and when it arrived, for counting down between updates. */
    private var whiteMs = 0L
    private var blackMs = 0L
    private var clockAt = 0L

    /** The moves as the server last confirmed them, to fall back on if a sent move is refused. */
    private var serverMoves = ""

    fun open(gameId: String) {
        if (_state.value.gameId == gameId && streamJob?.isActive == true) return
        streamJob?.cancel()
        _state.value = LichessGameState(gameId = gameId)
        _clock.value = null
        serverMoves = ""
        finishedHandled = false
        firstState = true
        streamJob = viewModelScope.launch {
            var backoff = 1_000L
            while (isActive) {
                try {
                    LichessClient.gameStream(context, gameId).collect { event ->
                        backoff = 1_000L
                        if (_state.value.reconnecting) _state.value = _state.value.copy(reconnecting = false)
                        onEvent(event)
                    }
                    // The stream ends when the game is over.
                    if (!_state.value.ongoing) break
                } catch (e: LichessUnauthorized) {
                    break
                } catch (e: cc.skysparkle.matewave.lichess.LichessError) {
                    // No such game, or not one of the player's: nothing to wait for.
                    if (e.code in 400..499) {
                        _state.value = _state.value.copy(loading = false, status = "aborted")
                        break
                    }
                } catch (e: Exception) {
                    if (!_state.value.ongoing && !_state.value.loading) break
                }
                _state.value = _state.value.copy(reconnecting = true)
                delay(backoff)
                backoff = (backoff * 2).coerceAtMost(15_000L)
            }
        }
    }

    fun close() {
        streamJob?.cancel()
        tickJob?.cancel()
    }

    override fun onCleared() {
        close()
    }

    private fun onEvent(event: JSONObject) {
        when (event.optString("type")) {
            "gameFull" -> onGameFull(event)
            "gameState" -> onGameState(event)
            "chatLine" -> {
                if (event.optString("room") != "player") return
                val user = event.optString("username")
                val mine = user.equals(LichessAuth.username(context), ignoreCase = true)
                val s = _state.value
                _state.value = s.copy(
                    chat = s.chat + LichessChatLine(user, event.optString("text"), mine),
                    unreadChat = if (mine) s.unreadChat else s.unreadChat + 1
                )
            }
            "opponentGone" -> {
                val gone = event.optBoolean("gone", false)
                _state.value = _state.value.copy(
                    opponentGoneSeconds = if (gone) event.optInt("claimWinInSeconds", 0) else null
                )
            }
        }
    }

    private fun side(o: JSONObject?): LichessSide {
        if (o == null) return LichessSide("?", null, null, false)
        val name = o.optString("name").ifEmpty { o.optString("id") }.ifEmpty {
            if (o.has("aiLevel")) "Stockfish ${o.optInt("aiLevel")}" else "?"
        }
        return LichessSide(
            name = name,
            rating = if (o.has("rating") && !o.isNull("rating")) o.optInt("rating") else null,
            title = o.optString("title").takeIf { it.isNotEmpty() && it != "null" },
            provisional = o.optBoolean("provisional", false)
        )
    }

    private fun onGameFull(o: JSONObject) {
        val me = LichessAuth.username(context)?.lowercase()
        val white = o.optJSONObject("white")
        val black = o.optJSONObject("black")
        val myColor = if (black?.optString("id")?.lowercase() == me) PieceColor.BLACK else PieceColor.WHITE
        val clock = o.optJSONObject("clock")
        val start = LichessMoves.initialBoard(o.optString("initialFen"))
        _state.value = _state.value.copy(
            loading = false,
            myColor = myColor,
            white = side(white),
            black = side(black),
            speed = o.optString("speed"),
            rated = o.optBoolean("rated", false),
            clockInitialMs = clock?.optLong("initial"),
            clockIncrementMs = clock?.optLong("increment"),
            startBoard = start
        )
        o.optJSONObject("state")?.let { onGameState(it) }
    }

    private fun onGameState(o: JSONObject) {
        val s = _state.value
        val movesText = o.optString("moves")
        val replay = LichessMoves.replay(s.startBoard, movesText)
        val before = s.moves.size
        serverMoves = movesText
        val status = o.optString("status", s.status)
        val winner = o.optString("winner").takeIf { it.isNotEmpty() }
        val opponentIsWhite = s.myColor == PieceColor.BLACK
        val newMove = replay.moves.size > before
        _state.value = s.copy(
            board = replay.board,
            sans = replay.sans,
            moves = replay.moves,
            lastMove = replay.moves.lastOrNull(),
            status = status,
            winner = winner,
            drawOfferFromOpponent = if (opponentIsWhite) o.optBoolean("wdraw") else o.optBoolean("bdraw"),
            drawOfferSent = if (opponentIsWhite) o.optBoolean("bdraw") else o.optBoolean("wdraw"),
            takebackFromOpponent = if (opponentIsWhite) o.optBoolean("wtakeback") else o.optBoolean("btakeback"),
            takebackSent = if (opponentIsWhite) o.optBoolean("btakeback") else o.optBoolean("wtakeback"),
            selectedSquare = if (newMove) null else s.selectedSquare,
            legalTargets = if (newMove) emptyList() else s.legalTargets,
            error = null
        )
        val wasFirst = firstState
        firstState = false
        // The position the game was opened in makes no sound; every move after it does.
        if (newMove && !wasFirst) {
            val last = replay.moves.last()
            val prevBoard = replay.boards[replay.boards.size - 2]
            val capture = prevBoard.pieceAt(last.to) != null || last.isEnPassant
            // Only the opponent's moves sound here; the player's own moves sounded when made.
            if (prevBoard.sideToMove != s.myColor) {
                if (capture) SoundManager.playCapture() else SoundManager.playMove()
                if (capture) Haptics.capture() else Haptics.move()
            }
        }
        if (o.has("wtime")) {
            whiteMs = o.optLong("wtime")
            blackMs = o.optLong("btime")
            clockAt = System.currentTimeMillis()
            publishClock()
            startTicking()
        }
        if (!_state.value.ongoing) {
            tickJob?.cancel()
            publishClock()
            onFinished()
        } else if (_state.value.myTurn) {
            playPremove()
        }
    }

    private fun runningSide(): PieceColor? {
        val s = _state.value
        // Lichess starts the clocks once both players have moved.
        if (!s.ongoing || s.clockInitialMs == null || s.moves.size < 2) return null
        return s.board.sideToMove
    }

    private fun publishClock() {
        val s = _state.value
        if (s.clockInitialMs == null) {
            _clock.value = null
            return
        }
        val running = runningSide()
        val elapsed = if (running != null) System.currentTimeMillis() - clockAt else 0L
        val w = if (running == PieceColor.WHITE) (whiteMs - elapsed).coerceAtLeast(0) else whiteMs
        val b = if (running == PieceColor.BLACK) (blackMs - elapsed).coerceAtLeast(0) else blackMs
        _clock.value = ClockState(w, b, running)
    }

    private fun startTicking() {
        if (tickJob?.isActive == true) return
        tickJob = viewModelScope.launch {
            while (isActive && _state.value.ongoing) {
                publishClock()
                delay(200)
            }
        }
    }

    private var finishedHandled = false

    /** The first state of a game opened (or reopened) here. */
    private var firstState = true

    private fun onFinished() {
        if (finishedHandled) return
        finishedHandled = true
        val s = _state.value
        if (s.gameStatus == GameStatus.CHECKMATE) Haptics.alert()
        // The finished game, new ratings and the history come in from Lichess.
        LichessAccount.launch {
            delay(2_000)
            LichessAccount.refresh(context)
        }
    }

    // region Moves

    fun onSquareClick(square: Int) {
        val s = _state.value
        if (!s.ongoing || s.loading || s.pendingPromotion != null) return
        if (!s.myTurn) {
            onPremoveClick(s, square)
            return
        }
        val selected = s.selectedSquare
        if (selected != null && selected != square) {
            val chosen = s.legalTargets.filter { it.to == square }
            if (chosen.isNotEmpty()) {
                if (chosen.any { it.promotion != null }) {
                    _state.value = s.copy(pendingPromotion = PendingPromotion(selected, square))
                    return
                }
                play(chosen.first())
                return
            }
        }
        val piece = s.board.pieceAt(square)
        _state.value = if (selected != square && piece != null && piece.color == s.myColor) {
            Haptics.select()
            s.copy(selectedSquare = square, legalTargets = ChessEngine.legalMovesFrom(s.board, square))
        } else {
            s.copy(selectedSquare = null, legalTargets = emptyList())
        }
    }

    /** A move made on the electronic board. */
    fun playBoardMove(move: Move) {
        if (_state.value.myTurn) play(move)
    }

    fun choosePromotion(type: PieceType) {
        val s = _state.value
        val p = s.pendingPromotion ?: return
        _state.value = s.copy(pendingPromotion = null)
        val move = ChessEngine.legalMovesFrom(s.board, p.from).firstOrNull { it.to == p.to && it.promotion == type } ?: return
        play(move)
    }

    fun cancelPromotion() {
        _state.value = _state.value.copy(pendingPromotion = null, selectedSquare = null, legalTargets = emptyList())
    }

    /** Plays [move] at once on the board and sends it; a move Lichess refuses is taken back. */
    fun play(move: Move) {
        val s = _state.value
        if (!s.myTurn) return
        val legal = ChessEngine.legalMovesFrom(s.board, move.from).firstOrNull {
            it.to == move.to && (it.promotion == move.promotion || move.promotion == null)
        } ?: return
        val capture = s.board.pieceAt(legal.to) != null || legal.isEnPassant
        val san = cc.skysparkle.matewave.engine.Notation.toSan(s.board, legal)
        // The player's clock stops now; the opponent's starts from here until the server answers.
        if (runningSide() == s.myColor) {
            val used = System.currentTimeMillis() - clockAt
            val inc = s.clockIncrementMs ?: 0L
            if (s.myColor == PieceColor.WHITE) whiteMs = (whiteMs - used).coerceAtLeast(0) + inc
            else blackMs = (blackMs - used).coerceAtLeast(0) + inc
        }
        clockAt = System.currentTimeMillis()
        val after = ChessEngine.applyMove(s.board, legal)
        if (capture) SoundManager.playCapture() else SoundManager.playMove()
        if (capture) Haptics.capture() else Haptics.move()
        _state.value = s.copy(
            board = after,
            sans = s.sans + san,
            moves = s.moves + legal,
            lastMove = legal,
            selectedSquare = null,
            legalTargets = emptyList(),
            drawOfferFromOpponent = false
        )
        viewModelScope.launch {
            val ok = runCatching { LichessClient.move(context, s.gameId, legal.toUci()) }.isSuccess
            if (!ok) {
                // Back to what the server knows.
                val replay = LichessMoves.replay(_state.value.startBoard, serverMoves)
                _state.value = _state.value.copy(
                    board = replay.board, sans = replay.sans, moves = replay.moves,
                    lastMove = replay.moves.lastOrNull(), error = "move"
                )
            }
        }
    }

    private fun onPremoveClick(s: LichessGameState, square: Int) {
        val base = if (s.premove != null) s.copy(premove = null) else s
        val selected = base.selectedSquare
        if (selected != null && selected != square) {
            val chosen = base.legalTargets.filter { it.to == square }
            if (chosen.isNotEmpty()) {
                val move = chosen.firstOrNull { it.promotion == null || it.promotion == PieceType.QUEEN } ?: chosen.first()
                Haptics.select()
                _state.value = base.copy(premove = move, selectedSquare = null, legalTargets = emptyList())
                return
            }
        }
        val piece = base.board.pieceAt(square)
        _state.value = if (selected != square && piece != null && piece.color == base.myColor) {
            val targets = ChessEngine.legalMovesFrom(base.board.copy(sideToMove = base.myColor, enPassantTarget = null), square)
            base.copy(selectedSquare = square.takeIf { targets.isNotEmpty() }, legalTargets = targets)
        } else {
            base.copy(selectedSquare = null, legalTargets = emptyList())
        }
    }

    private fun playPremove() {
        val premove = _state.value.premove ?: return
        _state.value = _state.value.copy(premove = null)
        val board = _state.value.board
        val candidates = ChessEngine.legalMovesFrom(board, premove.from).filter { it.to == premove.to }
        val move = candidates.firstOrNull { it.promotion == premove.promotion } ?: candidates.firstOrNull() ?: return
        play(move)
    }

    // endregion

    // region Offers and the end of the game

    private fun action(block: suspend () -> Unit) {
        viewModelScope.launch {
            runCatching { block() }.onFailure { _state.value = _state.value.copy(error = "action") }
        }
    }

    /** Before both players have moved, the game is aborted instead of resigned. */
    val canAbort: Boolean get() = _state.value.moves.size < 2

    fun resignOrAbort() {
        val s = _state.value
        action { if (s.moves.size < 2) LichessClient.abort(context, s.gameId) else LichessClient.resign(context, s.gameId) }
    }

    fun offerDraw() {
        val s = _state.value
        _state.value = s.copy(drawOfferSent = true)
        action { LichessClient.draw(context, s.gameId, true) }
    }

    fun answerDraw(accept: Boolean) {
        val s = _state.value
        _state.value = s.copy(drawOfferFromOpponent = false)
        action { LichessClient.draw(context, s.gameId, accept) }
    }

    fun proposeTakeback() {
        val s = _state.value
        _state.value = s.copy(takebackSent = true)
        action { LichessClient.takeback(context, s.gameId, true) }
    }

    fun answerTakeback(accept: Boolean) {
        val s = _state.value
        _state.value = s.copy(takebackFromOpponent = false)
        action { LichessClient.takeback(context, s.gameId, accept) }
    }

    fun claimVictory() {
        val s = _state.value
        action { LichessClient.claimVictory(context, s.gameId) }
    }

    fun sendChat(text: String) {
        val s = _state.value
        if (text.isBlank()) return
        action { LichessClient.chat(context, s.gameId, text.trim()) }
    }

    fun chatRead() {
        _state.value = _state.value.copy(unreadChat = 0)
    }

    fun clearError() {
        _state.value = _state.value.copy(error = null)
    }

    /** The finished game for the review screen. */
    fun reviewSource(): ReviewSource? {
        val s = _state.value
        if (s.sans.isEmpty()) return null
        return ReviewSource(
            startBoard = s.startBoard,
            sans = s.sans,
            finalStatus = s.gameStatus,
            timedOutSide = if (s.gameStatus == GameStatus.TIMEOUT) s.loserSide else null,
            resignedSide = if (s.gameStatus == GameStatus.RESIGNATION) s.loserSide else null,
            whiteName = s.white.name,
            blackName = s.black.name,
            flipped = s.myColor == PieceColor.BLACK,
            key = "lichess:" + s.gameId
        )
    }

    // endregion
}
