package cc.skysparkle.matewave.lichess

import android.content.Context
import cc.skysparkle.matewave.data.GameHistory
import cc.skysparkle.matewave.data.GameSource
import cc.skysparkle.matewave.data.HistoryEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject

/** A followed player and whether they are around right now. */
data class LichessFriend(val user: LichessUser, val online: Boolean, val playing: Boolean, val playingId: String?)

/** A game that has just started for the player: open it. */
data class GameStart(val gameId: String, val color: String, val opponent: String?)

/**
 * The signed-in Lichess player as the app sees it: profile and ratings, followed players and who
 * of them is online, challenges, games going on, and the event stream that brings new ones. The
 * stream runs only while the app is on screen.
 */
object LichessAccount {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _user = MutableStateFlow<LichessUser?>(null)
    val user: StateFlow<LichessUser?> = _user

    private val _username = MutableStateFlow<String?>(null)
    val username: StateFlow<String?> = _username

    private val _friends = MutableStateFlow<List<LichessFriend>>(emptyList())
    val friends: StateFlow<List<LichessFriend>> = _friends

    private val _challenges = MutableStateFlow<List<LichessChallenge>>(emptyList())
    val challenges: StateFlow<List<LichessChallenge>> = _challenges

    private val _ongoing = MutableStateFlow<List<OngoingGame>>(emptyList())
    val ongoing: StateFlow<List<OngoingGame>> = _ongoing

    private val _ratingHistory = MutableStateFlow<List<RatingSeries>>(emptyList())
    val ratingHistory: StateFlow<List<RatingSeries>> = _ratingHistory

    private val _daily = MutableStateFlow<LichessPuzzle?>(null)
    val dailyPuzzle: StateFlow<LichessPuzzle?> = _daily

    private val _dashboard = MutableStateFlow<PuzzleDashboard?>(null)
    val puzzleDashboard: StateFlow<PuzzleDashboard?> = _dashboard

    private val _gameStarts = MutableSharedFlow<GameStart>(extraBufferCapacity = 4)
    /** A game began: a challenge was accepted or a seek found an opponent. */
    val gameStarts: SharedFlow<GameStart> = _gameStarts

    private val _declined = MutableSharedFlow<String>(extraBufferCapacity = 4)
    /** The player's challenge was declined; the name of who declined. */
    val declined: SharedFlow<String> = _declined

    private val _syncing = MutableStateFlow(false)
    val syncing: StateFlow<Boolean> = _syncing

    private var eventJob: Job? = null
    private var refreshJob: Job? = null
    private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
        _username.value = LichessAuth.username(context)
    }

    /** The app came on screen: refresh everything and listen to events. */
    fun onForeground(context: Context) {
        init(context)
        if (!LichessAuth.signedIn(context)) return
        if (eventJob?.isActive != true) eventJob = scope.launch { eventLoop(context.applicationContext) }
        refresh(context)
    }

    fun onBackground() {
        eventJob?.cancel()
        eventJob = null
    }

    /** Called right after signing in. */
    fun onSignedIn(context: Context, username: String) {
        _username.value = username
        onForeground(context)
    }

    fun onSignedOut() {
        eventJob?.cancel()
        eventJob = null
        _username.value = null
        _user.value = null
        _friends.value = emptyList()
        _challenges.value = emptyList()
        _ongoing.value = emptyList()
        _ratingHistory.value = emptyList()
        _dashboard.value = null
    }

    suspend fun signOut(context: Context) {
        LichessAuth.signOut(context)
        GameHistory.removeSource(context, GameSource.LICHESS)
        LichessSyncState.reset(context)
        onSignedOut()
    }

    /** Profile, friends, games going on, puzzles and the game history, all at once. */
    fun refresh(context: Context) {
        if (refreshJob?.isActive == true) return
        val app = context.applicationContext
        refreshJob = scope.launch {
            _syncing.value = true
            try {
                val name = LichessAuth.username(app) ?: return@launch
                runCatching { _user.value = LichessClient.account(app) }
                runCatching { _ongoing.value = LichessClient.playing(app) }
                runCatching { refreshFriends(app) }
                runCatching { _daily.value = LichessClient.dailyPuzzle(app) }
                runCatching { _dashboard.value = LichessClient.puzzleDashboard(app, 30) }
                runCatching { LichessPuzzleSync.flush(app) }
                runCatching { syncGames(app, name) }
                runCatching { _ratingHistory.value = LichessClient.ratingHistory(app, name) }
            } finally {
                _syncing.value = false
            }
        }
    }

    suspend fun refreshFriends(context: Context) {
        val following = LichessClient.following(context)
        val statuses = LichessClient.statuses(context, following.map { it.id }).associateBy { it.id.lowercase() }
        _friends.value = following.map { u ->
            val s = statuses[u.id.lowercase()]
            LichessFriend(u, s?.online ?: false, s?.playing ?: false, s?.playingId)
        }.sortedWith(compareByDescending<LichessFriend> { it.online }.thenByDescending { it.playing }.thenBy { it.user.username.lowercase() })
    }

    /** Brings in the games finished since the last sync, the first time the latest 100. */
    suspend fun syncGames(context: Context, username: String) {
        val since = LichessSyncState.lastGameAt(context)
        val games = LichessClient.userGames(context, username, if (since > 0) since + 1 else 0, if (since > 0) 300 else 100)
        if (games.isEmpty()) return
        val me = username.lowercase()
        val entries = games.filter { it.variant == "standard" || it.variant == "fromPosition" }.map { g ->
            val myColor = when {
                g.whiteName.lowercase() == me -> "white"
                g.blackName.lowercase() == me -> "black"
                else -> null
            }
            HistoryEntry(
                id = "lichess:" + g.id,
                source = GameSource.LICHESS,
                playedAt = g.lastMoveAt,
                whiteName = g.whiteName,
                blackName = g.blackName,
                whiteRating = g.whiteRating,
                blackRating = g.blackRating,
                result = when (g.winner) { "white" -> "1-0"; "black" -> "0-1"; else -> "1/2-1/2" },
                ending = g.status,
                myColor = myColor,
                sans = g.sans,
                initialFen = g.initialFen,
                opening = g.opening,
                speed = listOfNotNull(
                    g.speed.takeIf { it.isNotEmpty() },
                    if (g.clockInitial != null) "${g.clockInitial / 60}+${g.clockIncrement ?: 0}" else null
                ).joinToString(" · "),
                rated = g.rated,
                ratingDiff = if (myColor == "white") g.whiteRatingDiff else if (myColor == "black") g.blackRatingDiff else null,
                lichessUrl = "https://lichess.org/${g.id}"
            )
        }
        GameHistory.addAll(context, entries)
        LichessSyncState.setLastGameAt(context, games.maxOf { it.lastMoveAt })
    }

    private suspend fun eventLoop(context: Context) {
        var backoff = 2_000L
        while (scope.isActive && LichessAuth.signedIn(context)) {
            try {
                // Lichess sends all current challenges again when the stream opens.
                _challenges.value = emptyList()
                LichessClient.events(context).collect { event ->
                    backoff = 2_000L
                    onEvent(context, event)
                }
            } catch (e: LichessUnauthorized) {
                return
            } catch (e: Exception) {
                // The connection dropped: try again a little later.
            }
            delay(backoff)
            backoff = (backoff * 2).coerceAtMost(60_000L)
        }
    }

    private fun onEvent(context: Context, event: JSONObject) {
        when (event.optString("type")) {
            "challenge" -> {
                val c = LichessChallenge.parse(event, _username.value) ?: return
                _challenges.value = _challenges.value.filter { it.id != c.id } + c
            }
            "challengeCanceled", "challengeDeclined" -> {
                val id = event.optJSONObject("challenge")?.optString("id") ?: return
                val removed = _challenges.value.firstOrNull { it.id == id }
                _challenges.value = _challenges.value.filter { it.id != id }
                if (event.optString("type") == "challengeDeclined" && removed != null && !removed.incoming) {
                    _declined.tryEmit(removed.destUser ?: "")
                }
            }
            "gameStart" -> {
                val g = event.optJSONObject("game") ?: return
                val id = g.optString("gameId").ifEmpty { g.optString("id") }
                if (id.isEmpty()) return
                _challenges.value = _challenges.value.filter { it.id != id }
                _gameStarts.tryEmit(
                    GameStart(id, g.optString("color", "white"), g.optJSONObject("opponent")?.optString("username"))
                )
                scope.launch { runCatching { _ongoing.value = LichessClient.playing(context) } }
            }
            "gameFinish" -> {
                scope.launch {
                    delay(1_500)
                    runCatching { _ongoing.value = LichessClient.playing(context) }
                    runCatching { _user.value = LichessClient.account(context) }
                    LichessAuth.username(context)?.let { runCatching { syncGames(context, it) } }
                }
            }
        }
    }

    fun launch(block: suspend CoroutineScope.() -> Unit): Job = scope.launch(block = block)
}

/** When the last Lichess game was brought into the history. */
object LichessSyncState {
    private const val PREFS = "lichess_sync"
    private const val KEY_LAST_GAME = "last_game_at"

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun lastGameAt(context: Context): Long = prefs(context).getLong(KEY_LAST_GAME, 0L)

    fun setLastGameAt(context: Context, value: Long) {
        if (value > lastGameAt(context)) prefs(context).edit().putLong(KEY_LAST_GAME, value).apply()
    }

    fun reset(context: Context) {
        prefs(context).edit().clear().apply()
    }
}
