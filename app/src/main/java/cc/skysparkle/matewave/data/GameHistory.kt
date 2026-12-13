package cc.skysparkle.matewave.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Where a game in the history was played. */
enum class GameSource { AI, NEARBY, LOCAL, LICHESS }

/** One finished game in "My games". */
data class HistoryEntry(
    /** The Lichess game id, or a local id. */
    val id: String,
    val source: GameSource,
    val playedAt: Long,
    val whiteName: String,
    val blackName: String,
    val whiteRating: Int? = null,
    val blackRating: Int? = null,
    /** "1-0", "0-1" or "1/2-1/2". */
    val result: String,
    /** How the game ended, e.g. "mate", "resign", "outoftime", "draw", "stalemate". */
    val ending: String,
    /** The player's side here, or null when both sides were played on this phone. */
    val myColor: String? = null,
    val sans: List<String>,
    /** FEN of the start when the game did not start from the usual position. */
    val initialFen: String? = null,
    val opening: String? = null,
    /** e.g. "blitz · 5+3". */
    val speed: String? = null,
    val rated: Boolean = false,
    /** The player's rating change, when the game was rated. */
    val ratingDiff: Int? = null,
    /** The game's page on Lichess, once it is there (played there or imported). */
    val lichessUrl: String? = null
) {
    /** 1 win, 0.5 draw, 0 loss for the player; null when both sides were played here. */
    val myScore: Double?
        get() = when {
            myColor == null -> null
            result == "1/2-1/2" -> 0.5
            (result == "1-0") == (myColor == "white") -> 1.0
            else -> 0.0
        }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("source", source.name).put("playedAt", playedAt)
        .put("white", whiteName).put("black", blackName)
        .putOpt("whiteRating", whiteRating).putOpt("blackRating", blackRating)
        .put("result", result).put("ending", ending).putOpt("myColor", myColor)
        .put("moves", sans.joinToString(" ")).putOpt("initialFen", initialFen)
        .putOpt("opening", opening).putOpt("speed", speed).put("rated", rated)
        .putOpt("ratingDiff", ratingDiff).putOpt("lichessUrl", lichessUrl)

    companion object {
        fun fromJson(o: JSONObject): HistoryEntry? = runCatching {
            HistoryEntry(
                id = o.getString("id"),
                source = GameSource.valueOf(o.getString("source")),
                playedAt = o.getLong("playedAt"),
                whiteName = o.getString("white"),
                blackName = o.getString("black"),
                whiteRating = if (o.has("whiteRating")) o.getInt("whiteRating") else null,
                blackRating = if (o.has("blackRating")) o.getInt("blackRating") else null,
                result = o.getString("result"),
                ending = o.optString("ending"),
                myColor = o.optString("myColor").takeIf { it.isNotEmpty() },
                sans = o.optString("moves").split(" ").filter { it.isNotBlank() },
                initialFen = o.optString("initialFen").takeIf { it.isNotEmpty() },
                opening = o.optString("opening").takeIf { it.isNotEmpty() },
                speed = o.optString("speed").takeIf { it.isNotEmpty() },
                rated = o.optBoolean("rated", false),
                ratingDiff = if (o.has("ratingDiff")) o.getInt("ratingDiff") else null,
                lichessUrl = o.optString("lichessUrl").takeIf { it.isNotEmpty() }
            )
        }.getOrNull()
    }
}

/**
 * Every finished game, newest first: games against the AI, nearby and on one phone, and the
 * player's Lichess games once signed in. Kept in one JSON file on the phone.
 */
object GameHistory {
    private const val FILE = "game_history.json"
    private const val LIMIT = 1000

    private val _entries = MutableStateFlow<List<HistoryEntry>>(emptyList())
    val entries: StateFlow<List<HistoryEntry>> = _entries

    @Volatile private var loaded = false

    private fun file(context: Context) = File(context.applicationContext.filesDir, FILE)

    fun load(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val list = runCatching {
                val arr = JSONArray(file(context).readText())
                (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let { HistoryEntry.fromJson(it) } }
            }.getOrDefault(emptyList())
            _entries.value = list.sortedByDescending { it.playedAt }
            loaded = true
        }
    }

    /** Adds games, replacing ones with the same id, and saves. */
    fun addAll(context: Context, games: List<HistoryEntry>) {
        if (games.isEmpty()) return
        load(context)
        synchronized(this) {
            val byId = LinkedHashMap<String, HistoryEntry>()
            for (e in _entries.value) byId[e.id] = e
            for (g in games) byId[g.id] = g
            val list = byId.values.sortedByDescending { it.playedAt }.take(LIMIT)
            _entries.value = list
            save(context, list)
        }
    }

    fun add(context: Context, game: HistoryEntry) = addAll(context, listOf(game))

    fun update(context: Context, id: String, change: (HistoryEntry) -> HistoryEntry) {
        load(context)
        val current = _entries.value.firstOrNull { it.id == id } ?: return
        add(context, change(current))
    }

    /** Signing out of Lichess removes the Lichess games from the phone. */
    fun removeSource(context: Context, source: GameSource) {
        load(context)
        synchronized(this) {
            val list = _entries.value.filter { it.source != source }
            _entries.value = list
            save(context, list)
        }
    }

    private fun save(context: Context, list: List<HistoryEntry>) {
        val arr = JSONArray()
        for (e in list) arr.put(e.toJson())
        val target = file(context)
        val tmp = File(target.parentFile, "$FILE.tmp")
        runCatching {
            tmp.writeText(arr.toString())
            if (!tmp.renameTo(target)) {
                target.writeText(arr.toString())
                tmp.delete()
            }
        }
    }

    /** The game as PGN, for sharing or importing to Lichess. */
    fun pgn(entry: HistoryEntry): String {
        val date = java.text.SimpleDateFormat("yyyy.MM.dd", java.util.Locale.US).format(java.util.Date(entry.playedAt))
        val sb = StringBuilder()
        fun tag(k: String, v: String) = sb.append('[').append(k).append(" \"").append(v.replace("\"", "'")).append("\"]\n")
        tag("Event", if (entry.source == GameSource.LICHESS) "Lichess game" else "Matewave game")
        tag("Site", entry.lichessUrl ?: "Matewave")
        tag("Date", date)
        tag("White", entry.whiteName)
        tag("Black", entry.blackName)
        tag("Result", entry.result)
        entry.whiteRating?.let { tag("WhiteElo", it.toString()) }
        entry.blackRating?.let { tag("BlackElo", it.toString()) }
        entry.initialFen?.let { tag("FEN", it); tag("SetUp", "1") }
        entry.opening?.let { tag("Opening", it) }
        sb.append('\n')
        val start = entry.initialFen?.let { runCatching { cc.skysparkle.matewave.engine.Board.fromFen(it) }.getOrNull() }
        val blackFirst = start?.sideToMove == cc.skysparkle.matewave.engine.PieceColor.BLACK
        var number = start?.fullmoveNumber ?: 1
        entry.sans.forEachIndexed { i, san ->
            val whiteMove = (i % 2 == 0) != blackFirst
            if (whiteMove) sb.append(number).append(". ")
            else if (i == 0) sb.append(number).append("... ")
            sb.append(san).append(' ')
            if (!whiteMove) number++
        }
        sb.append(entry.result).append('\n')
        return sb.toString()
    }
}
