package cc.skysparkle.matewave.ui.screens

import cc.skysparkle.matewave.ui.theme.ink

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import cc.skysparkle.matewave.R
import cc.skysparkle.matewave.ui.components.AppDialog
import cc.skysparkle.matewave.ui.components.AppIcon
import cc.skysparkle.matewave.ui.components.ButtonIcon
import cc.skysparkle.matewave.ui.components.DialogAccent
import cc.skysparkle.matewave.ui.components.DialogAction
import cc.skysparkle.matewave.ui.components.GlassCard
import cc.skysparkle.matewave.ui.components.GlassOutlinedButton
import cc.skysparkle.matewave.ui.components.GlassScaffold
import cc.skysparkle.matewave.ui.components.SetupSectionLabel

private data class LicenseEntry(
    val name: String,
    val author: String,
    val version: String?,
    val license: String,
    val url: String,
    val noteRes: Int? = null
)

private const val APACHE = "Apache License 2.0"
private const val OFL = "SIL Open Font License 1.1"
private const val AOSP = "The Android Open Source Project"

private val LIBRARIES = listOf(
    LicenseEntry(
        "Stockfish (move analysis)", "The Stockfish developers", "15.1", "GNU GPL v3",
        "https://github.com/official-stockfish/Stockfish"
    ),
    LicenseEntry(
        "Jetpack Compose (UI, Foundation, Material 3)", AOSP, "BOM 2026.09.00", APACHE,
        "https://developer.android.com/jetpack/androidx/releases/compose"
    ),
    LicenseEntry(
        "AndroidX Activity Compose", AOSP, "1.13.0", APACHE,
        "https://developer.android.com/jetpack/androidx/releases/activity"
    ),
    LicenseEntry(
        "AndroidX Core KTX", AOSP, "1.18.0", APACHE,
        "https://developer.android.com/jetpack/androidx/releases/core"
    ),
    LicenseEntry(
        "AndroidX Navigation Compose", AOSP, "2.9.7", APACHE,
        "https://developer.android.com/jetpack/androidx/releases/navigation"
    ),
    LicenseEntry(
        "AndroidX Lifecycle ViewModel Compose", AOSP, "2.11.0", APACHE,
        "https://developer.android.com/jetpack/androidx/releases/lifecycle"
    ),
    LicenseEntry(
        "AndroidX \u2014 other libraries (pulled in by the ones above)", AOSP, null, APACHE,
        "https://developer.android.com/jetpack/androidx"
    ),
    LicenseEntry(
        "ZXing Core (QR codes)", "ZXing authors", "3.5.4", APACHE,
        "https://github.com/zxing/zxing"
    ),
    LicenseEntry(
        "kotlinx.coroutines", "JetBrains", "1.11.0", APACHE,
        "https://github.com/Kotlin/kotlinx.coroutines"
    ),
    LicenseEntry(
        "Kotlin Standard Library", "JetBrains", null, APACHE,
        "https://github.com/JetBrains/kotlin"
    )
)

private val DATA = listOf(
    LicenseEntry(
        "Lichess Puzzle Database", "Lichess", null, "CC0 1.0",
        "https://database.lichess.org/#puzzles", R.string.licenses_note_puzzles
    ),
    LicenseEntry(
        "Lichess Standard Games Database (2013-05)", "Lichess", null, "CC0 1.0",
        "https://database.lichess.org/#standard_games", R.string.licenses_note_games
    ),
    LicenseEntry(
        "lichess-org/chess-openings", "Lichess contributors", null, "CC0 1.0",
        "https://github.com/lichess-org/chess-openings", R.string.licenses_note_openings
    ),
    LicenseEntry(
        "Lichess API", "Lichess", null, "Public API",
        "https://lichess.org/api", R.string.licenses_note_lichess_api
    )
)

private val ASSETS = listOf(
    LicenseEntry(
        "Lichess logo", "Lichess", null, "Lichess logo terms",
        "https://github.com/lichess-org/lila/blob/master/COPYING.md", R.string.licenses_note_lichess_logo
    ),
    LicenseEntry(
        "Material Symbols", "Google", null, APACHE,
        "https://iconbuddy.com/material-symbols", R.string.licenses_note_icons
    ),
    LicenseEntry(
        "Unbounded", "The Unbounded Project Authors", null, OFL,
        "https://github.com/googlefonts/unbounded", R.string.licenses_note_fonts
    ),
    LicenseEntry(
        "Manrope", "The Manrope Project Authors", null, OFL,
        "https://github.com/googlefonts/manrope", R.string.licenses_note_fonts
    )
)

/** The piece sets, taken from Lichess and turned into WebP pictures. */
private val PIECES = listOf(
    LicenseEntry(
        "cburnett pieces", "Colin M.L. Burnett", null, "GNU GPL v2+",
        "https://github.com/lichess-org/lila/tree/master/public/piece/cburnett", R.string.licenses_note_pieces
    ),
    LicenseEntry(
        "Merida pieces", "Armando Hernandez Marroquin", null, "GNU GPL v2+",
        "https://github.com/lichess-org/lila/tree/master/public/piece/merida", R.string.licenses_note_pieces
    ),
    LicenseEntry(
        "Chessnut pieces", "Alexis Luengas", null, APACHE,
        "https://github.com/lichess-org/lila/tree/master/public/piece/chessnut", R.string.licenses_note_pieces
    ),
    LicenseEntry(
        "MPChess pieces", "Maxime Chupin", null, "GNU GPL v3+",
        "https://github.com/lichess-org/lila/tree/master/public/piece/mpchess", R.string.licenses_note_pieces
    ),
    LicenseEntry(
        "Pixel pieces", "therealqtpi", null, "GNU AGPL v3+",
        "https://github.com/lichess-org/lila/tree/master/public/piece/pixel", R.string.licenses_note_pieces
    ),
    LicenseEntry(
        "Fantasy pieces", "Maurizio Monge", null, "MIT",
        "https://github.com/lichess-org/lila/tree/master/public/piece/fantasy", R.string.licenses_note_pieces
    ),
    LicenseEntry(
        "Spatial pieces", "Maurizio Monge", null, "MIT",
        "https://github.com/lichess-org/lila/tree/master/public/piece/spatial", R.string.licenses_note_pieces
    ),
    LicenseEntry(
        "Celtic pieces", "Maurizio Monge", null, "MIT",
        "https://github.com/lichess-org/lila/tree/master/public/piece/celtic", R.string.licenses_note_pieces
    ),
    LicenseEntry(
        "RhosGFX pieces", "RhosGFX", null, "CC0 1.0",
        "https://github.com/lichess-org/lila/tree/master/public/piece/rhosgfx", R.string.licenses_note_pieces
    ),
    LicenseEntry(
        "Papercut pieces", "Nikolay Anzarov", null, "CC BY 4.0",
        "https://github.com/lichess-org/lila/tree/master/public/piece/papercut", R.string.licenses_note_pieces
    ),
    LicenseEntry(
        "Firi pieces", "James Faure", null, "CC BY 4.0",
        "https://github.com/lichess-org/lila/tree/master/public/piece/firi", R.string.licenses_note_pieces
    ),
    LicenseEntry(
        "Kiwen-suwi pieces", "neverRare", null, "CC BY 4.0",
        "https://github.com/lichess-org/lila/tree/master/public/piece/kiwen-suwi", R.string.licenses_note_pieces
    ),
    LicenseEntry(
        "Totoy pieces", "Kosal Sen", null, "CC BY 4.0",
        "https://github.com/lichess-org/lila/tree/master/public/piece/totoy", R.string.licenses_note_pieces
    ),
    LicenseEntry(
        "Pirouetti pieces", "pirouetti", null, "GNU AGPL v3+",
        "https://github.com/lichess-org/lila/tree/master/public/piece/pirouetti", R.string.licenses_note_pieces
    ),
    LicenseEntry(
        "Letter pieces", "usolando", null, "GNU AGPL v3+",
        "https://github.com/lichess-org/lila/tree/master/public/piece/letter", R.string.licenses_note_pieces
    ),
    LicenseEntry(
        "Shapes pieces", "flugsio", null, "CC BY-SA 4.0",
        "https://github.com/lichess-org/lila/tree/master/public/piece/shapes", R.string.licenses_note_pieces
    )
)

private val RADIO = listOf(
    LicenseEntry(
        "Radio Swiss Jazz", "SRG SSR", null, "\u00A9 SRG SSR",
        "https://www.radioswissjazz.ch/en/reception/internet", R.string.licenses_note_swissjazz
    )
)

@Composable
fun LicensesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var showApache by remember { mutableStateOf(false) }
    var showOfl by remember { mutableStateOf(false) }

    GlassScaffold(title = stringResource(R.string.licenses_title), onBack = onBack) {
        Text(
            stringResource(R.string.licenses_intro),
            color = ink.copy(alpha = 0.75f),
            style = MaterialTheme.typography.bodyMedium
        )

        SetupSectionLabel(stringResource(R.string.licenses_group_libraries))
        LIBRARIES.forEach { entry -> LicenseCard(entry) { openUrl(context, entry.url) } }
        GlassOutlinedButton(onClick = { showApache = true }, modifier = Modifier.fillMaxWidth()) {
            ButtonIcon(R.drawable.ic_copyright)
            Text(stringResource(R.string.licenses_apache_full), color = ink)
        }

        SetupSectionLabel(stringResource(R.string.licenses_group_data))
        DATA.forEach { entry -> LicenseCard(entry) { openUrl(context, entry.url) } }

        SetupSectionLabel(stringResource(R.string.licenses_group_assets))
        ASSETS.forEach { entry -> LicenseCard(entry) { openUrl(context, entry.url) } }
        GlassOutlinedButton(onClick = { showOfl = true }, modifier = Modifier.fillMaxWidth()) {
            ButtonIcon(R.drawable.ic_copyright)
            Text(stringResource(R.string.licenses_ofl_full), color = ink)
        }

        SetupSectionLabel(stringResource(R.string.licenses_group_pieces))
        PIECES.forEach { entry -> LicenseCard(entry) { openUrl(context, entry.url) } }

        SetupSectionLabel(stringResource(R.string.licenses_group_radio))
        Text(
            stringResource(R.string.licenses_radio_hint),
            color = ink.copy(alpha = 0.6f),
            style = MaterialTheme.typography.bodySmall
        )
        RADIO.forEach { entry -> LicenseCard(entry) { openUrl(context, entry.url) } }
    }

    if (showApache) {
        LicenseTextDialog(APACHE, R.raw.license_apache_2_0, "https://www.apache.org/licenses/LICENSE-2.0") { showApache = false }
    }
    if (showOfl) {
        LicenseTextDialog(OFL, R.raw.license_ofl_1_1, "https://openfontlicense.org") { showOfl = false }
    }
}

@Composable
private fun LicenseCard(entry: LicenseEntry, onClick: () -> Unit) {
    GlassCard(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(entry.name, color = ink, style = MaterialTheme.typography.titleMedium)
                Text(
                    listOfNotNull(entry.author, entry.version).joinToString(" \u00B7 "),
                    color = ink.copy(alpha = 0.65f),
                    style = MaterialTheme.typography.bodySmall
                )
                Text(entry.license, color = DialogAccent, style = MaterialTheme.typography.bodySmall)
                entry.noteRes?.let { note ->
                    Text(
                        stringResource(note),
                        color = ink.copy(alpha = 0.7f),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }
            AppIcon(R.drawable.ic_arrow_forward, size = 20.dp, tint = ink.copy(alpha = 0.7f))
        }
    }
}

@Composable
private fun LicenseTextDialog(title: String, rawRes: Int, fallbackUrl: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val text = remember(rawRes) {
        runCatching {
            context.resources.openRawResource(rawRes)
                .bufferedReader().use { it.readText() }
        }.getOrDefault(fallbackUrl)
            .trim()
            .split(Regex("\n\\s*\n"))
            .joinToString("\n\n") { paragraph -> paragraph.lines().joinToString(" ") { it.trim() } }
    }
    AppDialog(
        onDismissRequest = onDismiss,
        title = title,
        actions = { DialogAction(stringResource(R.string.chat_close), onDismiss) }
    ) {
        Column(modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
            Text(text, color = ink.copy(alpha = 0.78f), style = MaterialTheme.typography.bodySmall)
        }
    }
}

private fun openUrl(context: Context, url: String) = cc.skysparkle.matewave.settings.AppLinks.open(context, url)
