package cc.skysparkle.matewave.ui.components

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import cc.skysparkle.matewave.engine.Board
import cc.skysparkle.matewave.engine.Move
import cc.skysparkle.matewave.engine.Piece
import cc.skysparkle.matewave.engine.PieceColor
import cc.skysparkle.matewave.engine.PieceType
import cc.skysparkle.matewave.settings.BoardAppearance
import cc.skysparkle.matewave.settings.PieceSet
import cc.skysparkle.matewave.settings.PieceSetState
import cc.skysparkle.matewave.ui.theme.HighlightCheck
import cc.skysparkle.matewave.ui.theme.HighlightHint
import cc.skysparkle.matewave.ui.theme.HighlightLastMove
import cc.skysparkle.matewave.ui.theme.HighlightMove
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.roundToInt

/** The twelve pictures of the chosen piece set, decoded once and shared by the board and the other piece views. */
internal object PieceImages {
    @Volatile private var cache: Pair<PieceSet, Array<ImageBitmap>>? = null

    fun get(context: Context, set: PieceSet = PieceSetState.current): Array<ImageBitmap> {
        cache?.let { if (it.first == set) return it.second }
        synchronized(this) {
            cache?.let { if (it.first == set) return it.second }
            val options = BitmapFactory.Options().apply { inScaled = false }
            val types = PieceType.entries
            val loaded = Array(PieceColor.entries.size * types.size) { i ->
                val res = set.res(types[i % types.size], PieceColor.entries[i / types.size])
                BitmapFactory.decodeResource(context.resources, res, options).asImageBitmap()
            }
            // Only the set in use stays in memory.
            cache = set to loaded
            return loaded
        }
    }

    fun of(context: Context, type: PieceType, color: PieceColor): ImageBitmap = get(context)[indexOf(type, color)]

    fun indexOf(type: PieceType, color: PieceColor): Int = color.ordinal * PieceType.entries.size + type.ordinal
}

@Composable
fun ChessBoardView(
    board: Board,
    selectedSquare: Int?,
    legalTargets: List<Move>,
    kingInCheckSquare: Int?,
    flipped: Boolean,
    onSquareClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
    lastMove: Move? = null,
    hintSquare: Int? = null,
    interactionEnabled: Boolean = true,
    /** A square briefly tinted to confirm or reject a move (puzzles). */
    flashSquare: Int? = null,
    flashColor: Color = Color.Transparent,
    /** Overrides the last-move setting; null follows it. */
    highlightLastMove: Boolean? = null,
    /** Squares marked with a ring as the place to reach (lessons). */
    goalSquares: Set<Int> = emptySet(),
    /** Overrides the coordinates setting; null follows it. */
    coordinates: Boolean? = null,
    /** Arrows drawn over the pieces, e.g. to explain a wrong move (lessons). */
    arrows: List<BoardArrow> = emptyList(),
    /** A short text such as "+1" that floats up from a square; [popupProgress] runs 0..1. */
    popupSquare: Int? = null,
    popupText: String? = null,
    popupProgress: Float = 0f,
    /** A small round badge in the corner of a square, e.g. Stockfish's mark for the last move. */
    badgeSquare: Int? = null,
    badgeRes: Int? = null,
    /** A move set up in advance; its squares are tinted until it is played. */
    premove: Move? = null,
    /** Whose pieces can be picked up; null means the side to move (premoves pass the player's side). */
    dragSide: PieceColor? = null,
    /** Pieces of this colour are drawn upside down, for the player across the table on one phone. */
    upsideDownSide: PieceColor? = null,
    /** Badges on the kings: check, and at the end of the game mate, crown, flag, clock or a half. */
    kingBadges: List<SquareBadge> = emptyList()
) {
    val context = LocalContext.current
    val badgeImage = remember(badgeRes) { badgeRes?.let { BadgeImages.get(context, it) } }
    val kingBadgeImages = remember(kingBadges) { kingBadges.mapNotNull { b -> BadgeImages.get(context, b.res)?.let { b.square to it } } }
    // Read once: the appearance changes only in settings, while no board is on screen.
    val appearance = remember { BoardAppearance(context) }
    val theme = remember { appearance.theme }
    val coordsSetting = remember { appearance.showCoordinates }
    val showCoords = coordinates ?: coordsSetting
    val lastMoveSetting = remember { appearance.showLastMove }
    val showLastMove = highlightLastMove ?: lastMoveSetting
    val showCheck = remember { appearance.showCheckHighlight }

    val pieceSet = PieceSetState.current
    val pieceImages = remember(pieceSet) { PieceImages.get(context, pieceSet) }

    val targetMask = remember(legalTargets) {
        var mask = 0L
        for (m in legalTargets) mask = mask or (1L shl m.to)
        mask
    }

    val goalMask = remember(goalSquares) {
        var mask = 0L
        for (sq in goalSquares) mask = mask or (1L shl sq)
        mask
    }

    val coordPaint = remember {
        Paint().apply { isAntiAlias = true; typeface = Typeface.DEFAULT_BOLD }
    }
    val popupPaint = remember {
        Paint().apply { isAntiAlias = true; typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER }
    }

    val currentOnSquareClick by rememberUpdatedState(onSquareClick)
    val currentBoard by rememberUpdatedState(board)
    val currentSelected by rememberUpdatedState(selectedSquare)
    val currentTargetMask by rememberUpdatedState(targetMask)
    val currentDragSide by rememberUpdatedState(dragSide)

    // Piece animation, as in Lichess (chessground): pieces slide to their new square with an
    // ease-in-out-cubic curve and captured pieces fade out, both over 150 ms.
    val motion = remember { PieceMotion() }
    var progress by remember { mutableFloatStateOf(1f) }
    val animationsOn = remember { animatorScale(context) > 0f }
    val snapshot = motion.snapshot
    if (snapshot == null) {
        motion.snapshot = board.squares.copyOf()
    } else if (!snapshot.contentEquals(board.squares)) {
        motion.prepare(snapshot, board.squares)
        motion.snapshot = board.squares.copyOf()
        motion.version++
        progress = if (animationsOn && motion.active) 0f else 1f
    }
    LaunchedEffect(motion.version) {
        if (motion.version > 0 && animationsOn && motion.active) {
            animate(0f, 1f, animationSpec = tween(PIECE_ANIM_MS, easing = LinearEasing)) { v, _ -> progress = v }
            progress = 1f
        }
    }

    var dragSquare by remember { mutableStateOf<Int?>(null) }
    var dragPos by remember { mutableStateOf<Offset?>(null) }

    Spacer(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .pointerInput(flipped, interactionEnabled) {
                if (interactionEnabled) {
                    detectTapGestures { tap ->
                        val cellPx = size.width / 8f
                        val col = floor(tap.x / cellPx).toInt().coerceIn(0, 7)
                        val row = floor(tap.y / cellPx).toInt().coerceIn(0, 7)
                        val displayRank = if (flipped) row else 7 - row
                        val displayFile = if (flipped) 7 - col else col
                        currentOnSquareClick(displayRank * 8 + displayFile)
                    }
                }
            }
            .pointerInput(flipped, interactionEnabled) {
                if (interactionEnabled) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { start ->
                            val src = squareAt(start.x, start.y, size.width.toFloat(), flipped)
                            val piece = if (src >= 0) currentBoard.pieceAt(src) else null

                            if (piece != null && piece.color == (currentDragSide ?: currentBoard.sideToMove)) {
                                dragSquare = src
                                dragPos = start

                                if (currentSelected != src) currentOnSquareClick(src)
                            }
                        },
                        onDrag = { change, _ ->
                            if (dragSquare != null) dragPos = change.position
                        },
                        onDragEnd = {
                            val src = dragSquare
                            val pos = dragPos
                            dragSquare = null
                            dragPos = null
                            if (src != null && pos != null && currentSelected == src) {
                                val target = squareAt(pos.x, pos.y, size.width.toFloat(), flipped)
                                if (target >= 0 && target != src &&
                                    ((currentTargetMask shr target) and 1L) != 0L
                                ) {
                                    motion.skip = intArrayOf(src, target)
                                    currentOnSquareClick(target)
                                }
                            }
                        },
                        onDragCancel = {
                            dragSquare = null
                            dragPos = null
                        }
                    )
                }
            }
            .drawWithCache {
                // Sizes and text metrics change only with the board size.
                val cell = size.width / 8f
                val pieceSize = cell * 0.86f
                val inset = (cell - pieceSize) / 2f
                val pieceDst = IntSize(pieceSize.roundToInt(), pieceSize.roundToInt())
                val liftedSize = pieceSize * LIFT_SCALE
                val liftedDst = IntSize(liftedSize.roundToInt(), liftedSize.roundToInt())
                val hoverStroke = Stroke(width = cell * 0.07f)
                val goalStroke = Stroke(width = cell * 0.08f)
                onDrawBehind {
                    val lastFrom = if (showLastMove) (lastMove?.from ?: -1) else -1
                    val lastTo = if (showLastMove) (lastMove?.to ?: -1) else -1
                    val selected = selectedSquare ?: -1
                    val checkSquare = if (showCheck) (kingInCheckSquare ?: -1) else -1
                    val hint = hintSquare ?: -1
                    val flash = flashSquare ?: -1
                    val preFrom = premove?.from ?: -1
                    val preTo = premove?.to ?: -1

                    val dSq = dragSquare
                    val dPos = dragPos
                    val liftedSq = if (dSq != null && dPos != null && selected == dSq) dSq else -1
                    val liftedAt: Offset? = if (liftedSq >= 0) dPos else null

                    for (row in 0 until 8) {
                        for (col in 0 until 8) {
                            val displayRank = if (flipped) row else 7 - row
                            val displayFile = if (flipped) 7 - col else col
                            val sqIndex = displayRank * 8 + displayFile
                            val isLight = (displayRank + displayFile) % 2 == 1
                            // Highlights tint the square rather than replace it, so dark pieces stay
                            // readable on them.
                            val base = if (isLight) theme.light else theme.dark
                            var color = base
                            if (sqIndex == lastFrom || sqIndex == lastTo) color = HighlightLastMove.compositeOver(base)
                            if (sqIndex == hint) color = HighlightHint.compositeOver(base)
                            if (sqIndex == preFrom || sqIndex == preTo) color = HighlightPremove.compositeOver(base)
                            if (sqIndex == selected) color = HighlightMove.compositeOver(base)
                            if (sqIndex == checkSquare) color = HighlightCheck.compositeOver(base)
                            drawRect(
                                color = color,
                                topLeft = Offset(col * cell, row * cell),
                                size = Size(cell, cell)
                            )
                            if (sqIndex == flash) {
                                drawRect(color = flashColor, topLeft = Offset(col * cell, row * cell), size = Size(cell, cell))
                            }

                            if (showCoords) {
                                val labelColor = if (isLight) theme.dark else theme.light
                                if (row == 7) {
                                    drawCoordinate(
                                        FILE_LABELS[displayFile],
                                        Offset(col * cell + cell * 0.78f, row * cell + cell * 0.80f),
                                        cell, labelColor, coordPaint
                                    )
                                }
                                if (col == 0) {
                                    drawCoordinate(
                                        RANK_LABELS[displayRank],
                                        Offset(col * cell + cell * 0.10f, row * cell + cell * 0.22f),
                                        cell, labelColor, coordPaint
                                    )
                                }
                            }
                            if (((goalMask shr sqIndex) and 1L) != 0L) {
                                val centre = Offset(col * cell + cell / 2, row * cell + cell / 2)
                                if (board.pieceAt(sqIndex) == null) {
                                    // An empty goal square holds a star to collect.
                                    drawStar(centre, cell * 0.34f, StarGold)
                                } else {
                                    drawCircle(color = GoalRing, radius = cell * 0.36f, center = centre, style = goalStroke)
                                }
                            }
                            if ((targetMask shr sqIndex) and 1L != 0L) {
                                drawCircle(
                                    color = HighlightMove,
                                    radius = cell * 0.14f,
                                    center = Offset(col * cell + cell / 2, row * cell + cell / 2)
                                )
                            }
                        }
                    }

                    val t = progress
                    val animating = t < 1f
                    val slide = if (animating) 1f - SLIDE_EASING.transform(t) else 0f

                    // A captured piece fades out under the piece that takes its square.
                    if (animating) {
                        val alpha = 1f - FADE_EASING.transform(t)
                        for ((sq, piece) in motion.fading) {
                            val col = if (flipped) 7 - sq % 8 else sq % 8
                            val row = if (flipped) sq / 8 else 7 - sq / 8
                            uprightFor(piece.color, upsideDownSide, Offset(col * cell + cell / 2f, row * cell + cell / 2f)) {
                                drawImage(
                                    image = pieceImages[PieceImages.indexOf(piece.type, piece.color)],
                                    dstOffset = IntOffset(
                                        (col * cell + inset).roundToInt(),
                                        (row * cell + inset).roundToInt()
                                    ),
                                    dstSize = pieceDst,
                                    alpha = alpha,
                                    filterQuality = FilterQuality.Medium
                                )
                            }
                        }
                    }

                    for (row in 0 until 8) {
                        for (col in 0 until 8) {
                            val displayRank = if (flipped) row else 7 - row
                            val displayFile = if (flipped) 7 - col else col
                            val pieceSq = displayRank * 8 + displayFile
                            if (pieceSq == liftedSq) continue
                            val piece = board.pieceAt(pieceSq) ?: continue
                            var x = col * cell + inset
                            var y = row * cell + inset
                            if (animating) {
                                val from = motion.moving[pieceSq]
                                if (from != null && from.first == piece) {
                                    val fromCol = if (flipped) 7 - from.second % 8 else from.second % 8
                                    val fromRow = if (flipped) from.second / 8 else 7 - from.second / 8
                                    x += (fromCol - col) * cell * slide
                                    y += (fromRow - row) * cell * slide
                                }
                            }
                            uprightFor(piece.color, upsideDownSide, Offset(x + pieceSize / 2f, y + pieceSize / 2f)) {
                                drawImage(
                                    image = pieceImages[PieceImages.indexOf(piece.type, piece.color)],
                                    dstOffset = IntOffset(x.roundToInt(), y.roundToInt()),
                                    dstSize = pieceDst,
                                    filterQuality = FilterQuality.Medium
                                )
                            }
                        }
                    }

                    if (liftedAt != null) {
                        val liftedPiece = board.pieceAt(liftedSq)
                        if (liftedPiece != null) {
                            val hover = squareAt(liftedAt.x, liftedAt.y, size.width, flipped)
                            if (hover >= 0 && ((targetMask shr hover) and 1L) != 0L) {
                                val hRank = hover / 8
                                val hFile = hover % 8
                                val hRow = if (flipped) hRank else 7 - hRank
                                val hCol = if (flipped) 7 - hFile else hFile
                                drawRect(
                                    color = Color.White.copy(alpha = 0.75f),
                                    topLeft = Offset(hCol * cell, hRow * cell),
                                    size = Size(cell, cell),
                                    style = hoverStroke
                                )
                            }
                            val cx = liftedAt.x
                            val cy = liftedAt.y - cell * 0.55f
                            drawOval(
                                color = Color.Black.copy(alpha = 0.30f),
                                topLeft = Offset(liftedAt.x - liftedSize * 0.36f, liftedAt.y + cell * 0.05f),
                                size = Size(liftedSize * 0.72f, liftedSize * 0.28f)
                            )
                            uprightFor(liftedPiece.color, upsideDownSide, Offset(cx, cy)) {
                                drawImage(
                                    image = pieceImages[PieceImages.indexOf(liftedPiece.type, liftedPiece.color)],
                                    dstOffset = IntOffset(
                                        (cx - liftedSize / 2f).roundToInt(),
                                        (cy - liftedSize / 2f).roundToInt()
                                    ),
                                    dstSize = liftedDst,
                                    filterQuality = FilterQuality.Medium
                                )
                            }
                        }
                    }

                    fun centreOf(sq: Int): Offset {
                        val r = sq / 8
                        val f = sq % 8
                        val rr = if (flipped) r else 7 - r
                        val cc = if (flipped) 7 - f else f
                        return Offset(cc * cell + cell / 2f, rr * cell + cell / 2f)
                    }
                    for (arrow in arrows) {
                        drawArrow(centreOf(arrow.from), centreOf(arrow.to), arrow.color, cell)
                    }
                    if (popupSquare != null && popupText != null && popupProgress in 0f..1f) {
                        val c = centreOf(popupSquare)
                        val alpha = (1f - popupProgress).coerceIn(0f, 1f)
                        popupPaint.textSize = cell * 0.42f
                        popupPaint.color = PopupGreen.copy(alpha = alpha).toArgb()
                        drawContext.canvas.nativeCanvas.drawText(
                            popupText, c.x, c.y - cell * (0.3f + 0.6f * popupProgress), popupPaint
                        )
                    }
                    fun drawBadge(square: Int, image: ImageBitmap) {
                        val r = square / 8
                        val f = square % 8
                        val row = if (flipped) r else 7 - r
                        val col = if (flipped) 7 - f else f
                        val badgeSize = (cell * 0.44f).roundToInt()
                        // Top-right corner of the square, kept inside the board.
                        val x = (col * cell + cell - badgeSize * 0.75f).coerceAtMost(cell * 8 - badgeSize)
                        val y = (row * cell - badgeSize * 0.25f).coerceAtLeast(0f)
                        drawImage(
                            image = image,
                            dstOffset = IntOffset(x.roundToInt(), y.roundToInt()),
                            dstSize = IntSize(badgeSize, badgeSize),
                            filterQuality = FilterQuality.High
                        )
                    }
                    // The king's badge wins over the move mark when both sit on one square.
                    if (badgeSquare != null && badgeImage != null && kingBadgeImages.none { it.first == badgeSquare }) {
                        drawBadge(badgeSquare, badgeImage)
                    }
                    for ((square, image) in kingBadgeImages) drawBadge(square, image)
                }
            }
    )
}

private const val LIFT_SCALE = 1.6f

/** Premove squares: a violet tint, apart from the blue of the last move. */
private val HighlightPremove = Color(0x889575CD)

/** Draws [block] turned half a circle around [pivot] when the piece belongs to [upsideDownSide]. */
private inline fun DrawScope.uprightFor(
    color: PieceColor,
    upsideDownSide: PieceColor?,
    pivot: Offset,
    crossinline block: DrawScope.() -> Unit
) {
    if (color == upsideDownSide) rotate(180f, pivot) { block() } else block()
}

/** Badge pictures, decoded once each. */
/** A badge image ([res]) drawn in the corner of [square]. */
data class SquareBadge(val square: Int, val res: Int)

internal object BadgeImages {
    private val cache = HashMap<Int, ImageBitmap>()

    fun get(context: Context, res: Int): ImageBitmap? = synchronized(cache) {
        cache[res] ?: runCatching {
            val options = BitmapFactory.Options().apply { inScaled = false }
            BitmapFactory.decodeResource(context.resources, res, options).asImageBitmap()
        }.getOrNull()?.also { cache[res] = it }
    }
}

/** Lichess animates a move in 150 ms. */
private const val PIECE_ANIM_MS = 150
/** Flutter's Curves.easeInOutCubic, used by Lichess for sliding pieces. */
private val SLIDE_EASING = CubicBezierEasing(0.645f, 0.045f, 0.355f, 1f)
/** Flutter's Curves.easeInQuad, used by Lichess for pieces fading out. */
private val FADE_EASING = CubicBezierEasing(0.55f, 0.085f, 0.68f, 0.53f)

private fun animatorScale(context: Context): Float = runCatching {
    android.provider.Settings.Global.getFloat(
        context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f
    )
}.getOrDefault(1f)

/**
 * What moved between two positions, worked out the way chessground does it: every piece that
 * appeared on a square slides in from the closest square that lost the same piece; pieces that
 * lost their square without sliding anywhere (captured) fade out.
 */
private class PieceMotion {
    var snapshot: Array<Piece?>? = null
    var version = 0
    /** Squares (the dragged piece's origin and drop) that must not animate: it is already there. */
    var skip: IntArray? = null
    /** Destination square -> piece and the square it comes from. */
    var moving: Map<Int, Pair<Piece, Int>> = emptyMap()
    var fading: Map<Int, Piece> = emptyMap()
    val active: Boolean get() = moving.isNotEmpty() || fading.isNotEmpty()

    fun prepare(old: Array<Piece?>, new: Array<Piece?>) {
        val skipped = skip
        skip = null
        val appeared = ArrayList<Int>()
        val vanished = ArrayList<Int>()
        for (sq in 0 until 64) {
            if (skipped != null && sq in skipped) continue
            if (old[sq] == new[sq]) continue
            if (new[sq] != null) appeared.add(sq)
            if (old[sq] != null) vanished.add(sq)
        }
        // A whole new position (puzzle, new game, takeback far back) is shown at once.
        if (appeared.size + vanished.size > MAX_ANIMATED_CHANGES) {
            moving = emptyMap(); fading = emptyMap()
            return
        }
        val slides = HashMap<Int, Pair<Piece, Int>>()
        val origins = HashSet<Int>()
        for (to in appeared) {
            val piece = new[to] ?: continue
            var best = -1
            var bestDist = Int.MAX_VALUE
            for (from in vanished) {
                if (old[from] != piece) continue
                val dx = to % 8 - from % 8
                val dy = to / 8 - from / 8
                val d = dx * dx + dy * dy
                if (d < bestDist) { bestDist = d; best = from }
            }
            if (best >= 0) { slides[to] = piece to best; origins.add(best) }
        }
        val gone = HashMap<Int, Piece>()
        for (sq in vanished) if (sq !in origins) old[sq]?.let { gone[sq] = it }
        moving = slides
        fading = gone
    }
}

private const val MAX_ANIMATED_CHANGES = 8
private val GoalRing = Color(0xFF3DDC84)
private val StarGold = Color(0xFFFFC83D)
private val PopupGreen = Color(0xFF3DDC84)

/** A line between two square centres with a head at the end. */
data class BoardArrow(val from: Int, val to: Int, val color: Color)

private fun DrawScope.drawStar(center: Offset, radius: Float, color: Color) {
    val path = Path()
    for (i in 0 until 10) {
        val r = if (i % 2 == 0) radius else radius * 0.45f
        val angle = -PI / 2 + i * PI / 5
        val x = center.x + (r * cos(angle)).toFloat()
        val y = center.y + (r * sin(angle)).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path, color)
    drawPath(path, Color.Black.copy(alpha = 0.25f), style = Stroke(width = radius * 0.08f))
}

private fun DrawScope.drawArrow(from: Offset, to: Offset, color: Color, cell: Float) {
    val dx = to.x - from.x
    val dy = to.y - from.y
    val length = hypot(dx, dy)
    if (length < 1f) return
    val width = cell * 0.13f
    val head = cell * 0.36f
    val angle = atan2(dy, dx)
    val ux = dx / length
    val uy = dy / length
    val start = Offset(from.x + ux * cell * 0.25f, from.y + uy * cell * 0.25f)
    val neck = Offset(to.x - ux * head * 0.8f, to.y - uy * head * 0.8f)
    drawLine(color.copy(alpha = 0.85f), start, neck, strokeWidth = width, cap = StrokeCap.Round)
    val tip = Offset(to.x - ux * cell * 0.05f, to.y - uy * cell * 0.05f)
    val path = Path().apply {
        moveTo(tip.x, tip.y)
        lineTo(tip.x - head * cos(angle - 0.5f).toFloat(), tip.y - head * sin(angle - 0.5f).toFloat())
        lineTo(tip.x - head * cos(angle + 0.5f).toFloat(), tip.y - head * sin(angle + 0.5f).toFloat())
        close()
    }
    drawPath(path, color.copy(alpha = 0.85f))
}

private fun squareAt(x: Float, y: Float, boardPx: Float, flipped: Boolean): Int {
    if (x < 0f || y < 0f || x >= boardPx || y >= boardPx) return -1
    val cellPx = boardPx / 8f
    val col = floor(x / cellPx).toInt().coerceIn(0, 7)
    val row = floor(y / cellPx).toInt().coerceIn(0, 7)
    val displayRank = if (flipped) row else 7 - row
    val displayFile = if (flipped) 7 - col else col
    return displayRank * 8 + displayFile
}

private val FILE_LABELS = Array(8) { ('a' + it).toString() }
private val RANK_LABELS = Array(8) { (it + 1).toString() }

private fun DrawScope.drawCoordinate(
    text: String,
    position: Offset,
    cell: Float,
    color: Color,
    paint: Paint
) {
    paint.color = color.toArgb()
    paint.textSize = cell * 0.20f
    drawContext.canvas.nativeCanvas.drawText(text, position.x, position.y, paint)
}
