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
    @Volatile private var lastRefresh = 0L

    /**
     * Lichess repeats every game in progress each time the event stream opens; only a game the
     * player is waiting for (a challenge sent or accepted, a seek) is opened by itself.
     */
    @Volatile private var expectUntil = 0L

    /** The player started something that leads to a new game: open it when it begins. */
    fun expectGame() {
        expectUntil = System.currentTimeMillis() + 15 * 60_000L
    }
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
        // Coming back to the app often: a full refresh at most every two minutes.
        if (System.currentTimeMillis() - lastRefresh > 120_000L) refresh(context)
    }

    fun onBackground() {
        eventJob?.cancel()
        eventJob = null
    }

    /** Called right after signing in. */
    fun onSignedIn(context: Context, username: String) {
        _username.value = username
        onForeground(context)
        refresh(context)
    }

    fun onSignedOut() {
        appContext?.let {
            cc.skysparkle.matewave.data.LichessProfileCache.clear(it)
            republish(it)
        }
        eventJob?.cancel()
        eventJob = null
        _username.value = null
        _user.value = null
        _friends.value = emptyList()
        _challenges.value = emptyList()
        _ongoing.value = emptyList()
        _ratingHistory.value = emptyList()
    }

    suspend fun signOut(context: Context) {
        LichessAuth.signOut(context)
        GameHistory.removeSource(context, GameSource.LICHESS)
        LichessSyncState.reset(context)
        onSignedOut()
        // The Lichess session of the sign-in page goes too, so another account can sign in.
        kotlinx.coroutines.withContext(Dispatchers.Main) {
            runCatching {
                android.webkit.CookieManager.getInstance().removeAllCookies(null)
                android.webkit.WebStorage.getInstance().deleteAllData()
            }
        }
    }

    /** Profile, friends, games going on, puzzles and the game history, all at once. */
    /** Refreshes unless that was done in the last [maxAgeMs]; for screens that open often. */
    fun refreshIfStale(context: Context, maxAgeMs: Long = 60_000L) {
        if (System.currentTimeMillis() - lastRefresh > maxAgeMs) refresh(context)
    }

    fun refresh(context: Context) {
        if (refreshJob?.isActive == true) return
        lastRefresh = System.currentTimeMillis()
        val app = context.applicationContext
        refreshJob = scope.launch {
            _syncing.value = true
            try {
                val name = LichessAuth.username(app) ?: return@launch
                runCatching {
                    val u = LichessClient.account(app)
                    _user.value = u
                    rememberProfile(app, u)
                }
                runCatching { _ongoing.value = LichessClient.playing(app) }
                runCatching { refreshFriends(app) }
                runCatching { LichessPuzzleSync.flush(app) }
                runCatching { syncGames(app, name) }
                runCatching { _ratingHistory.value = LichessClient.ratingHistory(app, name) }
            } finally {
                _syncing.value = false
            }
        }
    }

    /** Name and rating from Lichess become the player's own, here and for nearby players. */
    private fun rememberProfile(context: Context, u: LichessUser) {
        val before = cc.skysparkle.matewave.data.LichessProfileCache.read(context)
        val after = cc.skysparkle.matewave.data.LichessProfileCache.Entry(u.username, u.mainRating()?.rating, u.flair)
        if (before == after) return
        cc.skysparkle.matewave.data.LichessProfileCache.save(context, after.name, after.rating, after.flair)
        // Announced again only when it changed: each new announcement makes the player blink nearby.
        if (before?.name != after.name || before?.rating != after.rating) republish(context)
    }

    private fun republish(context: Context) {
        runCatching { cc.skysparkle.matewave.network.Transports.lan(context).republishProfile() }
        runCatching { cc.skysparkle.matewave.network.Transports.ble(context).republishProfile() }
    }

    @Volatile private var pendingChallenge: String? = null

    /** Opens the challenge dialog on the Lichess screen for [name], e.g. from the friends list. */
    fun requestChallenge(name: String) { pendingChallenge = name }

    fun takePendingChallenge(): String? = pendingChallenge.also { pendingChallenge = null }

    suspend fun follow(context: Context, name: String) {
        LichessClient.follow(context, name)
        runCatching { refreshFriends(context) }
    }

    suspend fun unfollow(context: Context, name: String) {
        LichessClient.unfollow(context, name)
        _friends.value = _friends.value.filterNot { it.user.username.equals(name, ignoreCase = true) }
    }

    @Volatile private var lastFriendsRefresh = 0L

    /** For the friends screen: who is online, at most once a minute. */
    suspend fun refreshFriendsIfStale(context: Context) {
        if (System.currentTimeMillis() - lastFriendsRefresh < 60_000L) return
        refreshFriends(context)
    }

    suspend fun refreshFriends(context: Context) {
        lastFriendsRefresh = System.currentTimeMillis()
        val following = LichessClient.following(context)
        val statuses = LichessClient.statuses(context, following.map { it.id }).associateBy { it.id.lowercase() }
        _friends.value = following.map { u ->
            val s = statuses[u.id.lowercase()]
            LichessFriend(u, s?.online ?: false, s?.playing ?: false, s?.playingId)
        }.sortedWith(compareByDescending<LichessFriend> { it.online }.thenByDescending { it.playing }.thenBy { it.user.username.lowercase() })
    }

    /** Brings in the games finished since the last sync, the first time the latest 100. */
    suspend fun syncGames(context: Context, username: String) {
        // "Since" counts from when a game was created; a few days back catch long games that
        // finished later. Games already there are simply replaced.
        val since = LichessSyncState.lastGameAt(context)
        val from = if (since > 0) (since - 3 * 86_400_000L).coerceAtLeast(1_356_998_400_070L) else 0L
        val games = LichessClient.userGames(context, username, from, if (since > 0) 300 else 100)
        if (games.isEmpty()) return
        val me = username.lowercase()
        // Aborted games and games nobody moved in are not games worth keeping.
        val entries = games.filter {
            (it.variant == "standard" || it.variant == "fromPosition") &&
                it.status != "aborted" && it.status != "noStart" && it.sans.size >= 2
        }.map { g ->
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
        LichessSyncState.setLastGameAt(context, games.maxOf { it.createdAt })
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
                val ours = _challenges.value.any { it.id == id }
                _challenges.value = _challenges.value.filter { it.id != id }
                if (ours || System.currentTimeMillis() < expectUntil) {
                    expectUntil = 0L
                    _gameStarts.tryEmit(
                        GameStart(id, g.optString("color", "white"), g.optJSONObject("opponent")?.optString("username"))
                    )
                }
                scope.launch { runCatching { _ongoing.value = LichessClient.playing(context) } }
            }
            "gameFinish" -> {
                // Ratings, games going on, the history and the rating chart, in one refresh.
                scope.launch {
                    delay(1_500)
                    refreshJob?.join()
                    refresh(context)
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
