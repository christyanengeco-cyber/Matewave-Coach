package cc.skysparkle.matewave.coach

import android.content.res.Resources
import java.util.Locale

/**
 * Text for the coach UI: the resource string when [res] is given, the English template
 * otherwise. JVM unit tests and prompt builders run without Android resources, so the English
 * default keeps them working.
 */
internal fun coachText(res: Resources?, id: Int, english: String, vararg args: Any): String {
    val template = res?.getString(id) ?: english
    return if (args.isEmpty()) template else String.format(Locale.US, template, *args)
}
