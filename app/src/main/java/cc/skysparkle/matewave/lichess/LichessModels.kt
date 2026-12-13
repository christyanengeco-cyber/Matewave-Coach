package cc.skysparkle.matewave.lichess

import cc.skysparkle.matewave.engine.Board
import cc.skysparkle.matewave.engine.ChessEngine
import cc.skysparkle.matewave.engine.Notation
import org.json.JSONArray
import org.json.JSONObject

internal fun JSONObject.str(key: String): String? =
    if (!has(key) || isNull(key)) null else optString(key).takeIf { it.isNotEmpty() }

internal fun JSONObject.intOrNull(key: String): Int? =
    if (!has(key) || isNull(key)) null else optInt(key)

internal fun JSONObject.longOrNull(key: String): Long? =
    if (!has(key) || isNull(key)) null else optLong(key)

/** One rating on Lichess: blitz, rapid, puzzles and so on. */
data class PerfRating(val key: String, val rating: Int, val games: Int, val provisional: Boolean, val progress: Int)

data class LichessUser(
    val id: String,
    val username: String,
    val title: String?,
    val flair: String?,
    val country: String?,
    val bio: String?,
    val perfs: Map<String, PerfRating>,
    val createdAt: Long?,
    val playTimeSeconds: Long?,
    val gamesAll: Int,
    val wins: Int,
    val losses: Int,
    val draws: Int,
    val online: Boolean
) {
    fun rating(key: String): PerfRating? = perfs[key]

    companion object {
        /** The ratings shown in the app, in this order. */
        val SHOWN_PERFS = listOf("bullet", "blitz", "rapid", "classical", "correspondence", "puzzle")

        fun parse(o: JSONObject): LichessUser {
            val perfs = LinkedHashMap<String, PerfRating>()
            o.optJSONObject("perfs")?.let { p ->
                for (key in p.keys()) {
                    val r = p.optJSONObject(key) ?: continue
                    val rating = r.intOrNull("rating") ?: continue
                    perfs[key] = PerfRating(key, rating, r.optInt("games", 0), r.optBoolean("prov", false), r.optInt("prog", 0))
                }
            }
            val count = o.optJSONObject("count")
            val profile = o.optJSONObject("profile")
            return LichessUser(
                id = o.str("id") ?: o.str("username")?.lowercase() ?: "",
                username = o.str("username") ?: o.str("name") ?: o.str("id") ?: "?",
                title = o.str("title"),
                flair = o.str("flair"),
                country = profile?.str("flag") ?: profile?.str("country"),
                bio = profile?.str("bio"),
                perfs = perfs,
                createdAt = o.longOrNull("createdAt"),
                playTimeSeconds = o.optJSONObject("playTime")?.longOrNull("total"),
                gamesAll = count?.optInt("all", 0) ?: 0,
                wins = count?.optInt("win", 0) ?: 0,
                losses = count?.optInt("loss", 0) ?: 0,
                draws = count?.optInt("draw", 0) ?: 0,
                online = o.optBoolean("online", false)
            )
        }
    }
}

/** A rating over time: points of (day in millis, rating). */
data class RatingSeries(val name: String, val points: List<Pair<Long, Int>>) {
    companion object {
        fun parseAll(arr: JSONArray): List<RatingSeries> = (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val pts = o.optJSONArray("points") ?: return@mapNotNull null
            val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))
            val list = (0 until pts.length()).mapNotNull { j ->
                val p = pts.optJSONArray(j) ?: return@mapNotNull null
                if (p.length() < 4) return@mapNotNull null
                cal.clear()
                // Lichess counts months from 0, as JavaScript does.
                cal.set(p.optInt(0), p.optInt(1), p.optInt(2))
                cal.timeInMillis to p.optInt(3)
            }
            RatingSeries(o.str("name") ?: "?", list)
        }
    }
}

data class PlayerStatus(val id: String, val name: String, val online: Boolean, val playing: Boolean, val playingId: String?) {
    companion object {
        fun parse(o: JSONObject) = PlayerStatus(
            id = o.str("id") ?: "",
            name = o.str("name") ?: o.str("id") ?: "?",
            online = o.optBoolean("online", false),
            playing = o.has("playing") && !o.isNull("playing") && o.opt("playing") != false,
            playingId = o.str("playingId")
        )
    }
}

/** Games won by each of two players against the other (draws count half). */
data class Crosstable(val mine: Double, val theirs: Double, val games: Int) {
    companion object {
        fun parse(o: JSONObject, me: String, them: String): Crosstable {
            val users = o.optJSONObject("users")
            val mine = users?.optDouble(me.lowercase(), 0.0) ?: 0.0
            val theirs = users?.optDouble(them.lowercase(), 0.0) ?: 0.0
            return Crosstable(mine, theirs, o.optInt("nbGames", 0))
        }
    }
}

/** What to propose in a challenge. [days] set means correspondence, otherwise a real-time clock. */
data class ChallengeSetup(
    val limitSeconds: Int = 600,
    val incrementSeconds: Int = 0,
    val days: Int? = null,
    val rated: Boolean = false,
    /** "random", "white" or "black". */
    val color: String = "random"
)

/** A challenge to or from the player, as the event stream reports it. */
data class LichessChallenge(
    val id: String,
    val challenger: String,
    val challengerRating: Int?,
    val destUser: String?,
    val rated: Boolean,
    val speed: String,
    val limitSeconds: Int?,
    val incrementSeconds: Int?,
    val days: Int?,
    val color: String,
    val variant: String,
    /** The Board API can play it (standard chess, not too fast). */
    val playable: Boolean,
    val incoming: Boolean
) {
    companion object {
        fun parse(event: JSONObject, me: String?): LichessChallenge? {
            val c = event.optJSONObject("challenge") ?: return null
            val challenger = c.optJSONObject("challenger")
            val dest = c.optJSONObject("destUser")
            val tc = c.optJSONObject("timeControl")
            val challengerName = challenger?.str("name") ?: challenger?.str("id") ?: "?"
            val compat = event.optJSONObject("compat") ?: c.optJSONObject("compat")
            return LichessChallenge(
                id = c.str("id") ?: return null,
                challenger = challengerName,
                challengerRating = challenger?.intOrNull("rating"),
                destUser = dest?.str("name") ?: dest?.str("id"),
                rated = c.optBoolean("rated", false),
                speed = c.str("speed") ?: "",
                limitSeconds = tc?.intOrNull("limit"),
                incrementSeconds = tc?.intOrNull("increment"),
                days = tc?.intOrNull("daysPerTurn"),
                color = c.str("color") ?: "random",
                variant = c.optJSONObject("variant")?.str("key") ?: "standard",
                playable = (compat?.optBoolean("board", true) ?: true) &&
                    (c.optJSONObject("variant")?.str("key") ?: "standard") in setOf("standard", "fromPosition"),
                incoming = me == null || !challengerName.equals(me, ignoreCase = true)
            )
        }
    }
}

/** A game of the player that is going on now. */
data class OngoingGame(
    val gameId: String,
    val opponent: String,
    val opponentRating: Int?,
    val color: String,
    val fen: String,
    val isMyTurn: Boolean,
    val speed: String,
    val secondsLeft: Int?,
    val boardCompatible: Boolean
) {
    companion object {
        fun parse(o: JSONObject): OngoingGame? {
            val opp = o.optJSONObject("opponent")
            return OngoingGame(
                gameId = o.str("gameId") ?: o.str("id") ?: return null,
                opponent = opp?.str("username") ?: opp?.str("id") ?: "?",
                opponentRating = opp?.intOrNull("rating"),
                color = o.str("color") ?: "white",
                fen = o.str("fen") ?: Board.startPosition().toFen(),
                isMyTurn = o.optBoolean("isMyTurn", false),
                speed = o.str("speed") ?: "",
                secondsLeft = o.intOrNull("secondsLeft"),
                boardCompatible = o.optJSONObject("compat")?.optBoolean("board", true) ?: true
            )
        }
    }
}

/** A finished game as Lichess exports it. */
data class ExportedGame(
    val id: String,
    val rated: Boolean,
    val speed: String,
    val createdAt: Long,
    val lastMoveAt: Long,
    val status: String,
    val whiteName: String,
    val blackName: String,
    val whiteRating: Int?,
    val blackRating: Int?,
    val whiteRatingDiff: Int?,
    val blackRatingDiff: Int?,
    /** "white", "black" or null for a draw. */
    val winner: String?,
    val sans: List<String>,
    val initialFen: String?,
    val opening: String?,
    val clockInitial: Int?,
    val clockIncrement: Int?,
    val variant: String
) {
    companion object {
        fun parse(o: JSONObject): ExportedGame? {
            val players = o.optJSONObject("players") ?: return null
            fun side(color: String): Triple<String, Int?, Int?> {
                val p = players.optJSONObject(color) ?: return Triple("?", null, null)
                val name = p.optJSONObject("user")?.str("name")
                    ?: p.intOrNull("aiLevel")?.let { "Stockfish $it" }
                    ?: "?"
                return Triple(name, p.intOrNull("rating"), p.intOrNull("ratingDiff"))
            }
            val (wn, wr, wd) = side("white")
            val (bn, br, bd) = side("black")
            val clock = o.optJSONObject("clock")
            return ExportedGame(
                id = o.str("id") ?: return null,
                rated = o.optBoolean("rated", false),
                speed = o.str("speed") ?: "",
                createdAt = o.optLong("createdAt", 0),
                lastMoveAt = o.optLong("lastMoveAt", o.optLong("createdAt", 0)),
                status = o.str("status") ?: "",
                whiteName = wn, blackName = bn,
                whiteRating = wr, blackRating = br,
                whiteRatingDiff = wd, blackRatingDiff = bd,
                winner = o.str("winner"),
                sans = o.str("moves")?.split(" ")?.filter { it.isNotBlank() }.orEmpty(),
                initialFen = o.str("initialFen"),
                opening = o.optJSONObject("opening")?.str("name"),
                clockInitial = clock?.intOrNull("initial"),
                clockIncrement = clock?.intOrNull("increment"),
                variant = o.str("variant") ?: "standard"
            )
        }
    }
}

/** A Lichess puzzle: [fen] is the position the solver plays from, [solution] in UCI. */
data class LichessPuzzle(
    val id: String,
    val rating: Int,
    val fen: String,
    val solution: List<String>,
    val themes: List<String>,
    val lastMove: String?
) {
    companion object {
        fun parse(o: JSONObject): LichessPuzzle? {
            val p = o.optJSONObject("puzzle") ?: return null
            val sol = p.optJSONArray("solution") ?: return null
            val solution = (0 until sol.length()).map { sol.optString(it) }.filter { it.isNotEmpty() }
            val themesArr = p.optJSONArray("themes")
            val themes = if (themesArr == null) emptyList() else (0 until themesArr.length()).map { themesArr.optString(it) }
            // Newer answers carry the position; otherwise it is the game's moves played out.
            val fen = p.str("fen") ?: o.optJSONObject("game")?.str("pgn")?.let { fenAfter(it) } ?: return null
            return LichessPuzzle(p.str("id") ?: return null, p.optInt("rating", 1500), fen, solution, themes, p.str("lastMove"))
        }

        private fun fenAfter(sanMoves: String): String? {
            var board = Board.startPosition()
            for (san in sanMoves.split(" ").filter { it.isNotBlank() }) {
                val move = Notation.fromSan(board, san) ?: return null
                board = ChessEngine.applyMove(board, move)
            }
            return board.toFen()
        }
    }
}

data class PuzzleResult(val id: String, val win: Boolean)

/** How the player did in each puzzle theme over the last days. */
data class PuzzleDashboard(val days: Int, val themes: List<ThemeResult>) {
    data class ThemeResult(val key: String, val name: String, val played: Int, val firstWins: Int, val performance: Int) {
        val winRate: Double get() = if (played == 0) 0.0 else firstWins.toDouble() / played
    }

    /** Themes with enough puzzles played, weakest first. */
    fun weakest(limit: Int = 3): List<ThemeResult> =
        themes.filter { it.played >= 5 }.sortedBy { it.performance }.take(limit)

    companion object {
        fun parse(o: JSONObject): PuzzleDashboard {
            val t = o.optJSONObject("themes")
            val list = ArrayList<ThemeResult>()
            if (t != null) for (key in t.keys()) {
                val e = t.optJSONObject(key) ?: continue
                val r = e.optJSONObject("results") ?: continue
                list.add(ThemeResult(key, e.str("theme") ?: key, r.optInt("nb"), r.optInt("firstWins"), r.optInt("performance")))
            }
            return PuzzleDashboard(o.optInt("days", 30), list)
        }
    }
}
