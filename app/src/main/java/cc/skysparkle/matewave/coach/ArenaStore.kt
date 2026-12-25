package cc.skysparkle.matewave.coach

import android.content.Context
import cc.skysparkle.matewave.analysis.MoveMark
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
}
