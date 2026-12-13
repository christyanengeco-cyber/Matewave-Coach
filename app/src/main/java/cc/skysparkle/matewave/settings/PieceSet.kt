package cc.skysparkle.matewave.settings

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import cc.skysparkle.matewave.R
import cc.skysparkle.matewave.engine.PieceColor
import cc.skysparkle.matewave.engine.PieceType

/**
 * Piece sets from Lichess (https://github.com/lichess-org/lila/tree/master/public/piece), all under
 * free licences; authors and licences are listed in the README and on the licences screen.
 * Pictures, white and black, in PieceType order: pawn, knight, bishop, rook, queen, king.
 * [stepsToUnlock] is how many finished steps of the learning path open the set; 0 means always open.
 */
enum class PieceSet(val titleRes: Int, val stepsToUnlock: Int, private val white: IntArray, private val black: IntArray) {
    CBURNETT(
        R.string.piece_set_cburnett,
        0,
        intArrayOf(
            R.drawable.piece_cburnett_white_pawn, R.drawable.piece_cburnett_white_knight, R.drawable.piece_cburnett_white_bishop, R.drawable.piece_cburnett_white_rook, R.drawable.piece_cburnett_white_queen,
            R.drawable.piece_cburnett_white_king
        ),
        intArrayOf(
            R.drawable.piece_cburnett_black_pawn, R.drawable.piece_cburnett_black_knight, R.drawable.piece_cburnett_black_bishop, R.drawable.piece_cburnett_black_rook, R.drawable.piece_cburnett_black_queen,
            R.drawable.piece_cburnett_black_king
        )
    ),
    MERIDA(
        R.string.piece_set_merida,
        0,
        intArrayOf(
            R.drawable.piece_merida_white_pawn, R.drawable.piece_merida_white_knight, R.drawable.piece_merida_white_bishop, R.drawable.piece_merida_white_rook, R.drawable.piece_merida_white_queen,
            R.drawable.piece_merida_white_king
        ),
        intArrayOf(
            R.drawable.piece_merida_black_pawn, R.drawable.piece_merida_black_knight, R.drawable.piece_merida_black_bishop, R.drawable.piece_merida_black_rook, R.drawable.piece_merida_black_queen,
            R.drawable.piece_merida_black_king
        )
    ),
    CHESSNUT(
        R.string.piece_set_chessnut,
        0,
        intArrayOf(
            R.drawable.piece_chessnut_white_pawn, R.drawable.piece_chessnut_white_knight, R.drawable.piece_chessnut_white_bishop, R.drawable.piece_chessnut_white_rook, R.drawable.piece_chessnut_white_queen,
            R.drawable.piece_chessnut_white_king
        ),
        intArrayOf(
            R.drawable.piece_chessnut_black_pawn, R.drawable.piece_chessnut_black_knight, R.drawable.piece_chessnut_black_bishop, R.drawable.piece_chessnut_black_rook, R.drawable.piece_chessnut_black_queen,
            R.drawable.piece_chessnut_black_king
        )
    ),
    MPCHESS(
        R.string.piece_set_mpchess,
        2,
        intArrayOf(
            R.drawable.piece_mpchess_white_pawn, R.drawable.piece_mpchess_white_knight, R.drawable.piece_mpchess_white_bishop, R.drawable.piece_mpchess_white_rook, R.drawable.piece_mpchess_white_queen,
            R.drawable.piece_mpchess_white_king
        ),
        intArrayOf(
            R.drawable.piece_mpchess_black_pawn, R.drawable.piece_mpchess_black_knight, R.drawable.piece_mpchess_black_bishop, R.drawable.piece_mpchess_black_rook, R.drawable.piece_mpchess_black_queen,
            R.drawable.piece_mpchess_black_king
        )
    ),
    PIXEL(
        R.string.piece_set_pixel,
        4,
        intArrayOf(
            R.drawable.piece_pixel_white_pawn, R.drawable.piece_pixel_white_knight, R.drawable.piece_pixel_white_bishop, R.drawable.piece_pixel_white_rook, R.drawable.piece_pixel_white_queen,
            R.drawable.piece_pixel_white_king
        ),
        intArrayOf(
            R.drawable.piece_pixel_black_pawn, R.drawable.piece_pixel_black_knight, R.drawable.piece_pixel_black_bishop, R.drawable.piece_pixel_black_rook, R.drawable.piece_pixel_black_queen,
            R.drawable.piece_pixel_black_king
        )
    ),
    FANTASY(
        R.string.piece_set_fantasy,
        6,
        intArrayOf(
            R.drawable.piece_fantasy_white_pawn, R.drawable.piece_fantasy_white_knight, R.drawable.piece_fantasy_white_bishop, R.drawable.piece_fantasy_white_rook, R.drawable.piece_fantasy_white_queen,
            R.drawable.piece_fantasy_white_king
        ),
        intArrayOf(
            R.drawable.piece_fantasy_black_pawn, R.drawable.piece_fantasy_black_knight, R.drawable.piece_fantasy_black_bishop, R.drawable.piece_fantasy_black_rook, R.drawable.piece_fantasy_black_queen,
            R.drawable.piece_fantasy_black_king
        )
    ),
    SPATIAL(
        R.string.piece_set_spatial,
        8,
        intArrayOf(
            R.drawable.piece_spatial_white_pawn, R.drawable.piece_spatial_white_knight, R.drawable.piece_spatial_white_bishop, R.drawable.piece_spatial_white_rook, R.drawable.piece_spatial_white_queen,
            R.drawable.piece_spatial_white_king
        ),
        intArrayOf(
            R.drawable.piece_spatial_black_pawn, R.drawable.piece_spatial_black_knight, R.drawable.piece_spatial_black_bishop, R.drawable.piece_spatial_black_rook, R.drawable.piece_spatial_black_queen,
            R.drawable.piece_spatial_black_king
        )
    ),
    CELTIC(
        R.string.piece_set_celtic,
        10,
        intArrayOf(
            R.drawable.piece_celtic_white_pawn, R.drawable.piece_celtic_white_knight, R.drawable.piece_celtic_white_bishop, R.drawable.piece_celtic_white_rook, R.drawable.piece_celtic_white_queen,
            R.drawable.piece_celtic_white_king
        ),
        intArrayOf(
            R.drawable.piece_celtic_black_pawn, R.drawable.piece_celtic_black_knight, R.drawable.piece_celtic_black_bishop, R.drawable.piece_celtic_black_rook, R.drawable.piece_celtic_black_queen,
            R.drawable.piece_celtic_black_king
        )
    ),
    RHOSGFX(
        R.string.piece_set_rhosgfx,
        13,
        intArrayOf(
            R.drawable.piece_rhosgfx_white_pawn, R.drawable.piece_rhosgfx_white_knight, R.drawable.piece_rhosgfx_white_bishop, R.drawable.piece_rhosgfx_white_rook, R.drawable.piece_rhosgfx_white_queen,
            R.drawable.piece_rhosgfx_white_king
        ),
        intArrayOf(
            R.drawable.piece_rhosgfx_black_pawn, R.drawable.piece_rhosgfx_black_knight, R.drawable.piece_rhosgfx_black_bishop, R.drawable.piece_rhosgfx_black_rook, R.drawable.piece_rhosgfx_black_queen,
            R.drawable.piece_rhosgfx_black_king
        )
    ),
    PAPERCUT(
        R.string.piece_set_papercut,
        16,
        intArrayOf(
            R.drawable.piece_papercut_white_pawn, R.drawable.piece_papercut_white_knight, R.drawable.piece_papercut_white_bishop, R.drawable.piece_papercut_white_rook, R.drawable.piece_papercut_white_queen,
            R.drawable.piece_papercut_white_king
        ),
        intArrayOf(
            R.drawable.piece_papercut_black_pawn, R.drawable.piece_papercut_black_knight, R.drawable.piece_papercut_black_bishop, R.drawable.piece_papercut_black_rook, R.drawable.piece_papercut_black_queen,
            R.drawable.piece_papercut_black_king
        )
    ),
    FIRI(
        R.string.piece_set_firi,
        19,
        intArrayOf(
            R.drawable.piece_firi_white_pawn, R.drawable.piece_firi_white_knight, R.drawable.piece_firi_white_bishop, R.drawable.piece_firi_white_rook, R.drawable.piece_firi_white_queen,
            R.drawable.piece_firi_white_king
        ),
        intArrayOf(
            R.drawable.piece_firi_black_pawn, R.drawable.piece_firi_black_knight, R.drawable.piece_firi_black_bishop, R.drawable.piece_firi_black_rook, R.drawable.piece_firi_black_queen,
            R.drawable.piece_firi_black_king
        )
    ),
    KIWEN_SUWI(
        R.string.piece_set_kiwen_suwi,
        22,
        intArrayOf(
            R.drawable.piece_kiwen_suwi_white_pawn, R.drawable.piece_kiwen_suwi_white_knight, R.drawable.piece_kiwen_suwi_white_bishop, R.drawable.piece_kiwen_suwi_white_rook, R.drawable.piece_kiwen_suwi_white_queen,
            R.drawable.piece_kiwen_suwi_white_king
        ),
        intArrayOf(
            R.drawable.piece_kiwen_suwi_black_pawn, R.drawable.piece_kiwen_suwi_black_knight, R.drawable.piece_kiwen_suwi_black_bishop, R.drawable.piece_kiwen_suwi_black_rook, R.drawable.piece_kiwen_suwi_black_queen,
            R.drawable.piece_kiwen_suwi_black_king
        )
    ),
    TOTOY(
        R.string.piece_set_totoy,
        25,
        intArrayOf(
            R.drawable.piece_totoy_white_pawn, R.drawable.piece_totoy_white_knight, R.drawable.piece_totoy_white_bishop, R.drawable.piece_totoy_white_rook, R.drawable.piece_totoy_white_queen,
            R.drawable.piece_totoy_white_king
        ),
        intArrayOf(
            R.drawable.piece_totoy_black_pawn, R.drawable.piece_totoy_black_knight, R.drawable.piece_totoy_black_bishop, R.drawable.piece_totoy_black_rook, R.drawable.piece_totoy_black_queen,
            R.drawable.piece_totoy_black_king
        )
    ),
    PIROUETTI(
        R.string.piece_set_pirouetti,
        28,
        intArrayOf(
            R.drawable.piece_pirouetti_white_pawn, R.drawable.piece_pirouetti_white_knight, R.drawable.piece_pirouetti_white_bishop, R.drawable.piece_pirouetti_white_rook, R.drawable.piece_pirouetti_white_queen,
            R.drawable.piece_pirouetti_white_king
        ),
        intArrayOf(
            R.drawable.piece_pirouetti_black_pawn, R.drawable.piece_pirouetti_black_knight, R.drawable.piece_pirouetti_black_bishop, R.drawable.piece_pirouetti_black_rook, R.drawable.piece_pirouetti_black_queen,
            R.drawable.piece_pirouetti_black_king
        )
    ),
    LETTER(
        R.string.piece_set_letter,
        31,
        intArrayOf(
            R.drawable.piece_letter_white_pawn, R.drawable.piece_letter_white_knight, R.drawable.piece_letter_white_bishop, R.drawable.piece_letter_white_rook, R.drawable.piece_letter_white_queen,
            R.drawable.piece_letter_white_king
        ),
        intArrayOf(
            R.drawable.piece_letter_black_pawn, R.drawable.piece_letter_black_knight, R.drawable.piece_letter_black_bishop, R.drawable.piece_letter_black_rook, R.drawable.piece_letter_black_queen,
            R.drawable.piece_letter_black_king
        )
    ),
    SHAPES(
        R.string.piece_set_shapes,
        35,
        intArrayOf(
            R.drawable.piece_shapes_white_pawn, R.drawable.piece_shapes_white_knight, R.drawable.piece_shapes_white_bishop, R.drawable.piece_shapes_white_rook, R.drawable.piece_shapes_white_queen,
            R.drawable.piece_shapes_white_king
        ),
        intArrayOf(
            R.drawable.piece_shapes_black_pawn, R.drawable.piece_shapes_black_knight, R.drawable.piece_shapes_black_bishop, R.drawable.piece_shapes_black_rook, R.drawable.piece_shapes_black_queen,
            R.drawable.piece_shapes_black_king
        )
    );

    fun res(type: PieceType, color: PieceColor): Int =
        (if (color == PieceColor.WHITE) white else black)[type.ordinal]
}

/** The chosen piece set; every board and piece picture follows it at once. */
object PieceSetState {
    private const val PREFS = "board_appearance"
    private const val KEY = "piece_set"

    var current by mutableStateOf(PieceSet.CBURNETT)
        private set

    /** Reads the saved set; call once before the first frame. */
    fun load(context: Context) {
        PieceSetRewards.load(context)
        val saved = prefs(context).getString(KEY, null)
        current = PieceSet.entries.firstOrNull { it.name == saved && PieceSetRewards.isUnlocked(it) } ?: PieceSet.CBURNETT
    }

    fun select(context: Context, set: PieceSet) {
        if (!PieceSetRewards.isUnlocked(set)) return
        prefs(context).edit().putString(KEY, set.name).apply()
        current = set
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

/**
 * Piece sets earned on the learning path. The best step count ever reached is kept, so a set
 * once opened stays open.
 */
object PieceSetRewards {
    private const val PREFS = "piece_set_rewards"
    private const val KEY_STEPS = "steps_done"

    var stepsDone by mutableIntStateOf(0)
        private set

    fun load(context: Context) {
        stepsDone = prefs(context).getInt(KEY_STEPS, 0)
    }

    fun isUnlocked(set: PieceSet): Boolean = stepsDone >= set.stepsToUnlock

    /** The set opened next and how many steps it needs, or null once all are open. */
    fun nextLocked(): PieceSet? = PieceSet.entries.filter { !isUnlocked(it) }.minByOrNull { it.stepsToUnlock }

    /** Records the finished steps and returns the sets this opened, in order. */
    fun update(context: Context, steps: Int): List<PieceSet> {
        if (steps <= stepsDone) return emptyList()
        val before = stepsDone
        stepsDone = steps
        prefs(context).edit().putInt(KEY_STEPS, steps).apply()
        return PieceSet.entries.filter { it.stepsToUnlock in (before + 1)..steps }
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
