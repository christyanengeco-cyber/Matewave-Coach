package cc.skysparkle.matewave.coach.local

import android.content.Context
import android.content.res.Resources
import cc.skysparkle.matewave.analysis.MoveMark
import cc.skysparkle.matewave.coach.CoachCause
import cc.skysparkle.matewave.coach.CoachDossier
import cc.skysparkle.matewave.coach.CoachMove
import cc.skysparkle.matewave.coach.CoachTemplates
import cc.skysparkle.matewave.coach.CoachTheme
import cc.skysparkle.matewave.engine.PieceColor
import org.json.JSONObject
import java.util.Locale

/**
 * Offline coach that works with no API key: a small phrase-and-policy model bundled in
 * `assets/coach_model.json` (or `coach_model_pt.json` when the phone is in Portuguese). It only
 * narrates the engine facts in the [CoachDossier]; the "inference" is a deterministic pick of the
 * phrase bank from move features (mark, cause, theme, phase) seeded by the move, plus
 * summary/lesson selection. Everything runs on-device.
 */
class LocalCoachModel private constructor(private val bank: Bank, private val res: Resources? = null) {

    private class Bank(
        val moveNotes: Map<String, List<String>>,
        val phrases: Map<String, String>,
        val summaryIntro: String,
        val summaryAccuracy: String,
        val summaryCounts: String,
        val summaryKeyMoments: String,
        val summaryNoMistakes: String,
        val lessons: Map<String, String>,
        val chatLead: List<String>,
        val chatCause: String,
        val chatTheme: String,
        val chatAgrees: String,
        val offlineNote: String
    )

    /** A short comment for one move, deterministic for the same move. */
    fun comment(move: CoachMove): String {
        val markKey = move.mark?.name ?: "UNSCORED"
        val templates = bank.moveNotes[markKey] ?: bank.moveNotes["UNSCORED"] ?: return CoachTemplates.comment(move, res)
        val template = pick(templates, move.ply * 31 + move.san.hashCode())
        val values = baseValues(move)
        return render(template, values).trim()
    }

    /** Offline game summary written from the dossier facts. */
    fun summary(dossier: CoachDossier): String {
        val meta = dossier.meta
        val sb = StringBuilder()
        sb.append(render(bank.summaryIntro, mapOf(
            "white" to meta.white,
            "black" to meta.black,
            "result" to meta.result
        )))
        val accuracy = buildList {
            dossier.whiteAccuracy?.let { add(CoachTemplates.sideName(PieceColor.WHITE, res) + " ${CoachDossier.pct(it)}%") }
            dossier.blackAccuracy?.let { add(CoachTemplates.sideName(PieceColor.BLACK, res) + " ${CoachDossier.pct(it)}%") }
        }.joinToString(", ")
        if (accuracy.isNotEmpty()) sb.append(render(bank.summaryAccuracy, mapOf("accuracy" to accuracy)))

        val moves = dossier.moves
        if (moves.isEmpty()) return sb.toString().trim()

        val counts = CoachTemplates.countsText(moves, res)
        if (counts.isNotEmpty()) sb.append(render(bank.summaryCounts, mapOf("counts" to counts)))

        val moments = dossier.keyMoments(3)
        if (moments.isNotEmpty()) {
            val text = moments.joinToString("; ") { "${it.label} (${CoachTemplates.markName(it.mark, res)})" }
            sb.append(render(bank.summaryKeyMoments, mapOf("moments" to text)))
        } else {
            sb.append(bank.summaryNoMistakes)
        }

        val worst = listOf(
            MoveMark.BLUNDER, MoveMark.MISS, MoveMark.MISTAKE, MoveMark.INACCURACY
        ).firstOrNull { mark -> moves.any { it.mark == mark } }
        val lesson = bank.lessons[worst?.name ?: "GENERAL"] ?: bank.lessons["GENERAL"]
        if (!lesson.isNullOrBlank()) sb.append(lesson)
        return sb.toString().trim()
    }

    /** Offline chat answer for one move: the comment plus cause, theme and an offline note. */
    fun chatAnswer(move: CoachMove): String {
        val lead = bank.chatLead.takeIf { it.isNotEmpty() }?.let { pick(it, move.ply * 17 + move.san.hashCode()) }
        val comment = comment(move)
        val sb = StringBuilder()
        if (lead != null) {
            sb.append(render(lead, mapOf("label" to move.label, "san" to move.san, "comment" to comment)))
        } else {
            sb.append(comment)
        }
        move.cause?.let { cause ->
            val rendered = render(bank.chatCause, mapOf("cause" to CoachTemplates.causeName(cause, res)))
            if (rendered.isNotBlank()) sb.append(rendered)
        }
        if (move.theme != CoachTheme.POSITIONAL && move.theme != CoachTheme.OPENING) {
            val rendered = render(bank.chatTheme, mapOf("theme" to CoachTemplates.themeName(move.theme, res)))
            if (rendered.isNotBlank()) sb.append(rendered)
        }
        if (move.bestSan == null && move.mark in ENGINE_AGREES) {
            sb.append(bank.chatAgrees)
        }
        if (bank.offlineNote.isNotBlank()) sb.append(bank.offlineNote)
        return sb.toString().trim()
    }

    private fun baseValues(move: CoachMove): MutableMap<String, String> {
        val values = HashMap<String, String>()
        values["label"] = move.label
        values["san"] = move.san
        values["move"] = move.san
        values["piece"] = move.piece
        values["side"] = CoachTemplates.sideName(move.side, res)
        values["mark"] = CoachTemplates.markName(move.mark, res)
        values["best"] = move.bestSan.orEmpty()
        values["loss"] = move.lossPct?.let { CoachDossier.pct(it) } ?: "0.0"
        values["cause"] = move.cause?.let { CoachTemplates.causeName(it, res) }.orEmpty()
        values["theme"] = CoachTemplates.themeName(move.theme, res)

        val loss = move.lossPct
        values["lossPhrase"] = if (loss != null && loss >= 0.5) {
            render(bank.phrases["loss"].orEmpty(), values)
        } else ""
        values["bestPhrase"] = if (!move.bestSan.isNullOrBlank()) {
            render(bank.phrases["best"].orEmpty(), values)
        } else ""
        values["causePhrase"] = move.cause?.let { cause ->
            bank.phrases["cause_" + cause.name.lowercase()]?.let { render(it, values) }
        }.orEmpty()
        values["themePhrase"] = bank.phrases["theme_" + move.theme.name.lowercase()]?.let { render(it, values) }.orEmpty()
        return values
    }

    companion object {
        private const val DEFAULT_ASSET = "coach_model.json"
        private const val PT_ASSET = "coach_model_pt.json"
        private val ENGINE_AGREES = setOf(MoveMark.BEST, MoveMark.BRILLIANT, MoveMark.GREAT)

        fun fromAsset(context: Context, assetPath: String = DEFAULT_ASSET): LocalCoachModel? {
            val path = if (assetPath == DEFAULT_ASSET && isPortuguese(context)) PT_ASSET else assetPath
            return runCatching {
                context.applicationContext.assets.open(path).bufferedReader(Charsets.UTF_8).use { it.readText() }
            }.getOrNull()?.let { parse(it, context.resources) }
        }

        /** The bundled model follows the device language: Portuguese gets its own asset. */
        private fun isPortuguese(context: Context): Boolean {
            val language = runCatching {
                context.resources.configuration.locales[0].language
            }.getOrNull() ?: Locale.getDefault().language
            return language == "pt"
        }

        fun parse(json: String, res: Resources? = null): LocalCoachModel? {
            val root = runCatching { JSONObject(json) }.getOrNull() ?: return null
            val notesJson = root.optJSONObject("move_notes") ?: return null
            val moveNotes = LinkedHashMap<String, List<String>>()
            for (key in notesJson.keys()) {
                val list = notesJson.optJSONArray(key)?.let { array ->
                    (0 until array.length()).mapNotNull { i -> array.optString(i).takeIf { it.isNotBlank() } }
                }.orEmpty()
                if (list.isNotEmpty()) moveNotes[key] = list
            }
            if (moveNotes.isEmpty()) return null

            val phraseJson = root.optJSONObject("phrases")
            val phrases = LinkedHashMap<String, String>()
            if (phraseJson != null) {
                for (key in phraseJson.keys()) {
                    val value = phraseJson.optString(key)
                    if (value.isNotBlank()) phrases[key] = value
                }
            }

            val summary = root.optJSONObject("summary") ?: JSONObject()
            val lessonsJson = summary.optJSONObject("lessons") ?: JSONObject()
            val lessons = LinkedHashMap<String, String>()
            for (key in lessonsJson.keys()) {
                val value = lessonsJson.optString(key)
                if (value.isNotBlank()) lessons[key] = value
            }

            val chat = root.optJSONObject("chat") ?: JSONObject()
            val leads = chat.optJSONArray("lead")?.let { array ->
                (0 until array.length()).mapNotNull { i -> array.optString(i).takeIf { it.isNotBlank() } }
            }.orEmpty()

            val bank = Bank(
                moveNotes = moveNotes,
                phrases = phrases,
                summaryIntro = summary.optString("intro", "{white} vs {black} ended {result}."),
                summaryAccuracy = summary.optString("accuracy", " Accuracy: {accuracy}."),
                summaryCounts = summary.optString("counts", " Both sides: {counts}."),
                summaryKeyMoments = summary.optString("key_moments", " Key moments: {moments}."),
                summaryNoMistakes = summary.optString("no_mistakes", " No major mistakes stood out."),
                lessons = lessons,
                chatLead = leads,
                chatCause = chat.optString("cause", ""),
                chatTheme = chat.optString("theme", ""),
                chatAgrees = chat.optString("engine_agrees", ""),
                offlineNote = chat.optString("offline_note", "")
            )
            return LocalCoachModel(bank, res)
        }

        private fun pick(list: List<String>, seed: Int): String =
            list[Math.floorMod(seed, list.size)]

        internal fun render(template: String, values: Map<String, String>): String {
            if (template.isEmpty() || '{' !in template) return template
            var out = template
            for ((key, value) in values) {
                out = out.replace("{$key}", value)
            }
            // Unknown or unused optional placeholders disappear instead of leaking into the text.
            return out.replace(Regex("\\{[a-zA-Z0-9_]+\\}"), "")
        }
    }
}
