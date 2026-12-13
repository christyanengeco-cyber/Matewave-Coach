package cc.skysparkle.matewave.lichess

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URL
import java.net.URLEncoder
import javax.net.ssl.HttpsURLConnection

/** Lichess answered 401: the token was revoked or has expired. */
class LichessUnauthorized : IOException("Lichess: unauthorized")

/** Lichess answered with another error, with its message when it sent one. */
class LichessError(val code: Int, message: String?) : IOException(message ?: "HTTP $code")

/**
 * The signed-in part of the Lichess API: calls made on behalf of the player with their token.
 * Everything goes to lichess.org over HTTPS; nothing is sent anywhere else.
 */
object LichessClient {
    const val USER_AGENT = "Matewave (Android chess app; https://github.com/kalarina-bit/Matewave)"
    private const val BASE = "https://lichess.org"

    private fun open(context: Context, path: String, method: String, accept: String, readTimeoutMs: Int): HttpsURLConnection {
        val conn = URL(BASE + path).openConnection() as HttpsURLConnection
        conn.requestMethod = method
        conn.connectTimeout = 10_000
        conn.readTimeout = readTimeoutMs
        conn.setRequestProperty("Accept", accept)
        conn.setRequestProperty("User-Agent", USER_AGENT)
        LichessAuth.token(context)?.let { conn.setRequestProperty("Authorization", "Bearer $it") }
        return conn
    }

    private fun check(context: Context, conn: HttpsURLConnection) {
        val code = conn.responseCode
        if (code in 200..299) return
        if (code == 401) {
            LichessAuth.onUnauthorized(context)
            throw LichessUnauthorized()
        }
        val message = runCatching {
            conn.errorStream?.bufferedReader()?.use { it.readText() }?.let { JSONObject(it).optString("error").takeIf { e -> e.isNotEmpty() } }
        }.getOrNull()
        throw LichessError(code, message)
    }

    suspend fun getText(context: Context, path: String, accept: String = "application/json"): String = withContext(Dispatchers.IO) {
        val conn = open(context, path, "GET", accept, 20_000)
        try {
            check(context, conn)
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    suspend fun getJson(context: Context, path: String): JSONObject = JSONObject(getText(context, path))

    suspend fun getJsonArray(context: Context, path: String): JSONArray = JSONArray(getText(context, path))

    /** A GET that may find nothing: null on 404. */
    suspend fun getJsonOrNull(context: Context, path: String): JSONObject? = try {
        getJson(context, path)
    } catch (e: LichessError) {
        if (e.code == 404) null else throw e
    }

    suspend fun postForm(context: Context, path: String, form: Map<String, String> = emptyMap()): String = withContext(Dispatchers.IO) {
        val conn = open(context, path, "POST", "application/json", 20_000)
        try {
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            conn.outputStream.use { it.write(encodeForm(form).toByteArray()) }
            check(context, conn)
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    suspend fun postJson(context: Context, path: String, body: JSONObject): String = withContext(Dispatchers.IO) {
        val conn = open(context, path, "POST", "application/json", 20_000)
        try {
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            check(context, conn)
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    suspend fun delete(context: Context, path: String) = withContext(Dispatchers.IO) {
        val conn = open(context, path, "DELETE", "application/json", 15_000)
        try {
            check(context, conn)
        } finally {
            conn.disconnect()
        }
    }

    /**
     * An endless ndjson stream: each non-empty line as a JSON object. Ends when Lichess closes
     * the stream, or with an exception when the connection drops; the caller reconnects.
     * A POST with [form] keeps a seek alive for as long as the stream is read.
     */
    fun stream(context: Context, path: String, form: Map<String, String>? = null): Flow<JSONObject> = flow {
        val conn = open(context, path, if (form != null) "POST" else "GET", "application/x-ndjson", 60_000)
        // A blocked read only ends when the connection is closed, so close it on cancel.
        val handle = currentCoroutineContext()[Job]?.invokeOnCompletion { conn.disconnect() }
        try {
            if (form != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                conn.outputStream.use { it.write(encodeForm(form).toByteArray()) }
            }
            check(context, conn)
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val line = reader.readLine() ?: break
                    if (line.isBlank()) continue
                    val obj = runCatching { JSONObject(line) }.getOrNull() ?: continue
                    emit(obj)
                }
            }
        } finally {
            handle?.dispose()
            conn.disconnect()
        }
    }.flowOn(Dispatchers.IO)

    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    private fun encodeForm(form: Map<String, String>): String =
        form.entries.joinToString("&") { (k, v) -> enc(k) + "=" + enc(v) }

    // region Account and players

    suspend fun account(context: Context): LichessUser = LichessUser.parse(getJson(context, "/api/account"))

    suspend fun user(context: Context, username: String): LichessUser =
        LichessUser.parse(getJson(context, "/api/user/${enc(username)}"))

    suspend fun ratingHistory(context: Context, username: String): List<RatingSeries> =
        RatingSeries.parseAll(getJsonArray(context, "/api/user/${enc(username)}/rating-history"))

    /** The players the signed-in player follows. */
    suspend fun following(context: Context): List<LichessUser> {
        val text = getText(context, "/api/rel/following", "application/x-ndjson")
        return text.lineSequence().filter { it.isNotBlank() }
            .mapNotNull { runCatching { LichessUser.parse(JSONObject(it)) }.getOrNull() }.toList()
    }

    /** Who of [ids] is online and who is playing right now (and which game). */
    suspend fun statuses(context: Context, ids: List<String>): List<PlayerStatus> {
        if (ids.isEmpty()) return emptyList()
        return ids.chunked(100).flatMap { chunk ->
            val arr = getJsonArray(context, "/api/users/status?withGameIds=true&ids=" + enc(chunk.joinToString(",")))
            (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let { PlayerStatus.parse(it) } }
        }
    }

    suspend fun follow(context: Context, username: String) { postForm(context, "/api/rel/follow/${enc(username)}") }

    suspend fun unfollow(context: Context, username: String) { postForm(context, "/api/rel/unfollow/${enc(username)}") }

    /** Games won by each of the two players against the other. */
    suspend fun crosstable(context: Context, a: String, b: String): Crosstable? =
        getJsonOrNull(context, "/api/crosstable/${enc(a)}/${enc(b)}")?.let { Crosstable.parse(it, a, b) }

    // endregion

    // region Challenges and play

    /**
     * Challenges [username] to a real-time game. Lichess drops such a challenge after 20 seconds
     * unless this stream stays open, so it is collected for as long as the player waits; it ends
     * when the challenge is accepted or declined. Cancelling the collection withdraws it.
     */
    fun challengeStream(context: Context, username: String, setup: ChallengeSetup): Flow<JSONObject> =
        stream(context, "/api/challenge/${enc(username)}", challengeForm(setup) + ("keepAliveStream" to "true"))

    private fun challengeForm(setup: ChallengeSetup): Map<String, String> {
        val form = HashMap<String, String>()
        form["rated"] = setup.rated.toString()
        form["color"] = setup.color
        form["variant"] = "standard"
        if (setup.days != null) form["days"] = setup.days.toString()
        else {
            form["clock.limit"] = setup.limitSeconds.toString()
            form["clock.increment"] = setup.incrementSeconds.toString()
        }
        return form
    }

    /** Challenges [username] to a correspondence game; it waits on Lichess until answered. */
    suspend fun challenge(context: Context, username: String, setup: ChallengeSetup): String {
        val json = JSONObject(postForm(context, "/api/challenge/${enc(username)}", challengeForm(setup)))
        return (json.optJSONObject("challenge") ?: json).optString("id")
    }

    suspend fun acceptChallenge(context: Context, id: String) { postForm(context, "/api/challenge/${enc(id)}/accept") }

    suspend fun declineChallenge(context: Context, id: String, reason: String = "generic") {
        postForm(context, "/api/challenge/${enc(id)}/decline", mapOf("reason" to reason))
    }

    suspend fun cancelChallenge(context: Context, id: String) { postForm(context, "/api/challenge/${enc(id)}/cancel") }

    /**
     * Looks for a random opponent; the seek stays open as long as the returned flow is collected.
     * Real time: rapid and slower only (the Board API's rule). Correspondence: [days] per move.
     */
    fun seek(context: Context, minutes: Int, increment: Int, rated: Boolean, days: Int? = null): Flow<JSONObject> {
        val form = HashMap<String, String>()
        form["rated"] = rated.toString()
        form["variant"] = "standard"
        if (days != null) form["days"] = days.toString() else {
            form["time"] = minutes.toString()
            form["increment"] = increment.toString()
        }
        return stream(context, "/api/board/seek", form)
    }

    fun events(context: Context): Flow<JSONObject> = stream(context, "/api/stream/event")

    fun gameStream(context: Context, gameId: String): Flow<JSONObject> =
        stream(context, "/api/board/game/stream/${enc(gameId)}")

    suspend fun move(context: Context, gameId: String, uci: String) {
        postForm(context, "/api/board/game/${enc(gameId)}/move/${enc(uci)}")
    }

    suspend fun resign(context: Context, gameId: String) { postForm(context, "/api/board/game/${enc(gameId)}/resign") }

    suspend fun abort(context: Context, gameId: String) { postForm(context, "/api/board/game/${enc(gameId)}/abort") }

    suspend fun draw(context: Context, gameId: String, yes: Boolean) {
        postForm(context, "/api/board/game/${enc(gameId)}/draw/${if (yes) "yes" else "no"}")
    }

    suspend fun takeback(context: Context, gameId: String, yes: Boolean) {
        postForm(context, "/api/board/game/${enc(gameId)}/takeback/${if (yes) "yes" else "no"}")
    }

    suspend fun claimVictory(context: Context, gameId: String) {
        postForm(context, "/api/board/game/${enc(gameId)}/claim-victory")
    }

    suspend fun chat(context: Context, gameId: String, text: String) {
        postForm(context, "/api/board/game/${enc(gameId)}/chat", mapOf("room" to "player", "text" to text.take(140)))
    }

    /** The signed-in player's games that are still going, e.g. correspondence games started on the site. */
    suspend fun playing(context: Context): List<OngoingGame> {
        val arr = getJson(context, "/api/account/playing?nb=50").optJSONArray("nowPlaying") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let { OngoingGame.parse(it) } }
    }

    // endregion

    // region Games, puzzles, analysis

    /** The player's finished games since [sinceMillis], newest first, at most [max]. */
    suspend fun userGames(context: Context, username: String, sinceMillis: Long, max: Int): List<ExportedGame> {
        // Lichess refuses a "since" before 2013; leaving it out means from the start.
        val sinceParam = if (sinceMillis > 0) "since=$sinceMillis&" else ""
        val path = "/api/games/user/${enc(username)}?${sinceParam}max=$max&moves=true&opening=true" +
            "&clocks=false&evals=false&finished=true&pgnInJson=false"
        val text = getText(context, path, "application/x-ndjson")
        return text.lineSequence().filter { it.isNotBlank() }
            .mapNotNull { runCatching { ExportedGame.parse(JSONObject(it)) }.getOrNull() }.toList()
    }

    /** Uploads a PGN as an imported (unrated) game on Lichess; returns its address there. */
    suspend fun importGame(context: Context, pgn: String): String? {
        val json = JSONObject(postForm(context, "/api/import", mapOf("pgn" to pgn)))
        return json.optString("url").takeIf { it.isNotEmpty() }
    }

    suspend fun cloudEval(context: Context, fen: String): JSONObject? =
        getJsonOrNull(context, "/api/cloud-eval?multiPv=2&fen=" + enc(fen))

    suspend fun dailyPuzzle(context: Context): LichessPuzzle? =
        getJsonOrNull(context, "/api/puzzle/daily")?.let { LichessPuzzle.parse(it) }

    /** Puzzles of one theme (or "mix") picked by Lichess for the player's puzzle rating. */
    suspend fun puzzleBatch(context: Context, angle: String, nb: Int): List<LichessPuzzle> {
        val json = getJson(context, "/api/puzzle/batch/${enc(angle)}?nb=$nb")
        val arr = json.optJSONArray("puzzles") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let { LichessPuzzle.parse(it) } }
    }

    /** Reports solved puzzles, which updates the puzzle rating on Lichess. */
    suspend fun solvePuzzles(context: Context, solutions: List<PuzzleResult>) {
        if (solutions.isEmpty()) return
        val arr = JSONArray()
        for (s in solutions) arr.put(JSONObject().put("id", s.id).put("win", s.win).put("rated", true))
        postJson(context, "/api/puzzle/batch/mix?nb=0", JSONObject().put("solutions", arr))
    }

    suspend fun puzzleDashboard(context: Context, days: Int = 30): PuzzleDashboard? =
        getJsonOrNull(context, "/api/puzzle/dashboard/$days")?.let { PuzzleDashboard.parse(it) }

    // endregion
}
