package cc.skysparkle.matewave.coach

import android.content.Context
import cc.skysparkle.matewave.analysis.MoveMark
import cc.skysparkle.matewave.engine.PieceColor
import org.json.JSONArray
import org.json.JSONObject

/**
 * Persists arena cards, answers and the spaced repetition schedule in the private
 * `coach_training` preferences as JSON. No API key or personal data beyond the game label and
 * positions is stored here.
 */
object ArenaStore {
    private const val PREFS = "coach_training"
    private const val KEY_CARDS = "cards"
    private const val KEY_LESSONS = "lessons"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(context: Context): List<ArenaCard> {
        val raw = prefs(context).getString(KEY_CARDS, null) ?: return emptyList()
        return fromJson(raw)
    }

    fun save(context: Context, cards: List<ArenaCard>) {
        prefs(context).edit().putString(KEY_CARDS, toJson(cards)).apply()
    }

    /** Adds [newCards] keeping the existing progress of cards already stored. Returns how many were new. */
    fun merge(context: Context, newCards: List<ArenaCard>): Int {
        if (newCards.isEmpty()) return 0
        val existing = load(context).associateBy { it.id }.toMutableMap()
        var added = 0
        for (card in newCards) {
            if (existing.containsKey(card.id)) continue
            existing[card.id] = card
            added++
        }
        if (added > 0) save(context, existing.values.toList())
        return added
    }

    /** Applies one right or wrong answer to the stored card, with the spaced repetition schedule. */
    fun record(context: Context, id: String, correct: Boolean, now: Long = System.currentTimeMillis()) {
        val cards = load(context).toMutableList()
        val at = cards.indexOfFirst { it.id == id }
        if (at < 0) return
        cards[at] = ArenaScheduler.answer(cards[at], correct, now)
        save(context, cards)
    }

    /** Caches the AI (or offline) considerations on a stored card so they are not generated twice. */
    fun setConsiderations(context: Context, id: String, text: String) {
        val cards = load(context).toMutableList()
        val at = cards.indexOfFirst { it.id == id }
        if (at < 0) return
        cards[at] = cards[at].copy(considerations = text)
        save(context, cards)
    }

    fun loadLessons(context: Context): List<ArenaLesson> {
        val raw = prefs(context).getString(KEY_LESSONS, null) ?: return emptyList()
        return lessonsFromJson(raw)
    }

    fun saveLessons(context: Context, lessons: List<ArenaLesson>) {
        prefs(context).edit().putString(KEY_LESSONS, lessonsToJson(lessons)).apply()
    }

    /** Adds [newLessons] whose id is not stored yet. Returns how many were new. */
    fun mergeLessons(context: Context, newLessons: List<ArenaLesson>): Int {
        if (newLessons.isEmpty()) return 0
        val existing = loadLessons(context).associateBy { it.id }.toMutableMap()
        var added = 0
        for (lesson in newLessons) {
            if (existing.containsKey(lesson.id)) continue
            existing[lesson.id] = lesson
            added++
        }
        if (added > 0) saveLessons(context, existing.values.toList())
        return added
    }

    fun toJson(cards: List<ArenaCard>): String = JSONArray().apply {
        for (card in cards) {
            put(JSONObject().apply {
                put("id", card.id)
                put("fen", card.fen)
                put("bestUci", card.bestUci)
                put("bestSan", card.bestSan)
                put("playedUci", card.playedUci)
                put("playedSan", card.playedSan)
                card.mark?.let { put("mark", it.name) }
                card.lossPct?.let { put("lossPct", it) }
                put("theme", card.theme.name)
                card.cause?.let { put("cause", it.name) }
                card.gameLabel?.let { put("gameLabel", it) }
                if (card.bestLine.isNotEmpty()) put("bestLine", JSONArray(card.bestLine))
                card.whyFacts?.let { put("whyFacts", it) }
                card.phase?.let { put("phase", it.name) }
                card.considerations?.let { put("considerations", it) }
                put("dueAt", card.dueAt)
                put("intervalDays", card.intervalDays)
                put("streak", card.streak)
                put("solvedCount", card.solvedCount)
                put("failedCount", card.failedCount)
            })
        }
    }.toString()

    fun fromJson(text: String): List<ArenaCard> {
        val array = runCatching { JSONArray(text) }.getOrNull() ?: return emptyList()
        val cards = ArrayList<ArenaCard>()
        for (i in 0 until array.length()) {
            val json = array.optJSONObject(i) ?: continue
            val id = json.optString("id")
            val fen = json.optString("fen")
            val bestUci = json.optString("bestUci")
            val bestSan = json.optString("bestSan")
            if (id.isBlank() || fen.isBlank() || bestUci.isBlank()) continue
            val mark = json.optString("mark").takeIf { it.isNotBlank() }
                ?.let { name -> runCatching { MoveMark.valueOf(name) }.getOrNull() }
            val theme = runCatching { CoachTheme.valueOf(json.optString("theme")) }.getOrNull() ?: CoachTheme.POSITIONAL
            val cause = json.optString("cause").takeIf { it.isNotBlank() }
                ?.let { name -> runCatching { CoachCause.valueOf(name) }.getOrNull() }
            cards.add(
                ArenaCard(
                    id = id,
                    fen = fen,
                    bestUci = bestUci,
                    bestSan = bestSan,
                    playedUci = json.optString("playedUci"),
                    playedSan = json.optString("playedSan"),
                    mark = mark,
                    lossPct = if (json.has("lossPct")) json.optDouble("lossPct") else null,
                    theme = theme,
                    cause = cause,
                    gameLabel = json.optString("gameLabel").takeIf { it.isNotBlank() },
                    bestLine = json.optJSONArray("bestLine")?.let { arr ->
                        (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }
                    }.orEmpty(),
                    whyFacts = json.optString("whyFacts").takeIf { it.isNotBlank() },
                    phase = json.optString("phase").takeIf { it.isNotBlank() }
                        ?.let { name -> runCatching { GamePhase.valueOf(name) }.getOrNull() },
                    considerations = json.optString("considerations").takeIf { it.isNotBlank() },
                    dueAt = json.optLong("dueAt", 0L),
                    intervalDays = json.optInt("intervalDays", 0),
                    streak = json.optInt("streak", 0),
                    solvedCount = json.optInt("solvedCount", 0),
                    failedCount = json.optInt("failedCount", 0)
                )
            )
        }
        return cards
    }

    fun lessonsToJson(lessons: List<ArenaLesson>): String = JSONArray().apply {
        for (lesson in lessons) {
            put(JSONObject().apply {
                put("id", lesson.id)
                put("startFen", lesson.startFen)
                put("playerColor", lesson.playerColor.name)
                lesson.gameLabel?.let { put("gameLabel", it) }
                put("moveNumber", lesson.moveNumber)
                put("phase", lesson.phase.name)
                put("theme", lesson.theme.name)
                lesson.cause?.let { put("cause", it.name) }
                lesson.mark?.let { put("mark", it.name) }
                lesson.lossPct?.let { put("lossPct", it) }
                put("playedSan", lesson.playedSan)
                put("playedUci", lesson.playedUci)
                put("bestSan", lesson.bestSan)
                put("bestUci", lesson.bestUci)
                lesson.whyFacts?.let { put("whyFacts", it) }
                if (lesson.bestLine.isNotEmpty()) put("bestLine", JSONArray(lesson.bestLine))
                put("realLine", JSONArray(lesson.realLine))
            })
        }
    }.toString()

    fun lessonsFromJson(text: String): List<ArenaLesson> {
        val array = runCatching { JSONArray(text) }.getOrNull() ?: return emptyList()
        val lessons = ArrayList<ArenaLesson>()
        for (i in 0 until array.length()) {
            val json = array.optJSONObject(i) ?: continue
            val id = json.optString("id")
            val startFen = json.optString("startFen")
            val playedUci = json.optString("playedUci")
            val bestUci = json.optString("bestUci")
            if (id.isBlank() || startFen.isBlank() || bestUci.isBlank()) continue
            val playerColor = runCatching { PieceColor.valueOf(json.optString("playerColor")) }.getOrNull()
                ?: continue
            val phase = runCatching { GamePhase.valueOf(json.optString("phase")) }.getOrNull()
                ?: GamePhase.MIDDLEGAME
            val theme = runCatching { CoachTheme.valueOf(json.optString("theme")) }.getOrNull()
                ?: CoachTheme.POSITIONAL
            val cause = json.optString("cause").takeIf { it.isNotBlank() }
                ?.let { name -> runCatching { CoachCause.valueOf(name) }.getOrNull() }
            val mark = json.optString("mark").takeIf { it.isNotBlank() }
                ?.let { name -> runCatching { MoveMark.valueOf(name) }.getOrNull() }
            val realLine = json.optJSONArray("realLine")?.let { arr ->
                (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }
            }.orEmpty()
            lessons.add(
                ArenaLesson(
                    id = id,
                    startFen = startFen,
                    playerColor = playerColor,
                    gameLabel = json.optString("gameLabel").takeIf { it.isNotBlank() },
                    moveNumber = json.optInt("moveNumber", 1),
                    phase = phase,
                    theme = theme,
                    cause = cause,
                    mark = mark,
                    lossPct = if (json.has("lossPct")) json.optDouble("lossPct") else null,
                    playedSan = json.optString("playedSan"),
                    playedUci = playedUci,
                    bestSan = json.optString("bestSan"),
                    bestUci = bestUci,
                    whyFacts = json.optString("whyFacts").takeIf { it.isNotBlank() },
                    bestLine = json.optJSONArray("bestLine")?.let { arr ->
                        (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }
                    }.orEmpty(),
                    realLine = realLine
                )
            )
        }
        return lessons
    }
}
