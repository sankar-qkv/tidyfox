package app.tidyfox.ui.dusk

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import app.tidyfox.ui.theme.Dusk
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/** How the loose sheets behind a screen lie. They stand for the user's files, and are only a picture: nothing depends on them. */
sealed interface Papers {
    /** Floating about; [strength] fades them behind other content. */
    data class Loose(val strength: Float = 1f) : Papers

    /** The first [count] sheets lit and side by side: the files a request means. */
    data class Row(val count: Int) : Papers

    /** The first [count] sheets lit and stacked: files that were tidied. */
    data class Pile(val count: Int) : Papers
}

/** Draws the sheets, moving them from [start] to [papers] and on to whatever [papers] becomes. */
@Composable
fun PaperField(papers: Papers, modifier: Modifier = Modifier, start: Papers = Papers.Loose()) {
    var from by remember { mutableStateOf(start) }
    var to by remember { mutableStateOf(start) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(papers) {
        if (papers == to) return@LaunchedEffect
        from = to
        to = papers
        progress.snapTo(0f)
        progress.animateTo(1f, tween(MOVE_MILLIS, easing = LinearEasing))
    }
    val turn by rememberInfiniteTransition(label = "drift").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(DRIFT_MILLIS, easing = LinearEasing)),
        label = "turn",
    )
    Canvas(modifier) {
        val sheet = sheetPath()
        val fold = foldPath()
        LooseSheets.forEachIndexed { i, loose ->
            val moved = Settle.transform(((progress.value - min(i, MAX_ROW) * STAGGER) / (1 - MAX_ROW * STAGGER)).coerceIn(0f, 1f))
            drawSheet(between(pose(from, i, loose), pose(to, i, loose), moved), i, turn, sheet, fold)
        }
    }
}

/** Middle of the stack's lowest sheet, as a share of the height. */
internal const val PILE_HEIGHT = 0.36f

/** How far each sheet of the stack sits above the one below. */
internal val PileStep: Dp = 9.dp
internal const val MAX_PILE = 6

/** Middle of the row of lit sheets: level with the back button. */
internal val RowTop: Dp = 34.dp
private const val MAX_ROW = 9

private const val MOVE_MILLIS = 1_100
private const val STAGGER = 0.045f

/** Every sheet goes round a whole number of times in this long, so the loop has no seam. */
private const val DRIFT_MILLIS = 40_000
private val Settle = CubicBezierEasing(0.3f, 0.9f, 0.25f, 1f)
private val SheetWidth = 20.dp
private val SheetHeight = 26.dp

private class LooseSheet(val x: Float, val y: Float, val turn: Float, val scale: Float, val alpha: Float)

/** Where one sheet lies: its middle in pixels, and how lit and how afloat it is, from 0 to 1. */
private class Pose(val x: Float, val y: Float, val turn: Float, val scale: Float, val alpha: Float, val lit: Float, val afloat: Float)

private fun between(a: Pose, b: Pose, t: Float) = Pose(
    lerp(a.x, b.x, t), lerp(a.y, b.y, t), lerp(a.turn, b.turn, t), lerp(a.scale, b.scale, t),
    lerp(a.alpha, b.alpha, t), lerp(a.lit, b.lit, t), lerp(a.afloat, b.afloat, t),
)

/** Scattered once by a fixed sequence, so every screen starts from the same sheets. They leave the middle free for words. */
private val LooseSheets: List<LooseSheet> = run {
    var seed = 167_254_593L
    fun next(): Float {
        seed = seed * 16_807 % 2_147_483_647
        return seed / 2_147_483_647f
    }
    List(24) { i ->
        LooseSheet(
            x = 0.06f + i * 0.618034f % 1f * 0.9f,
            y = if (i % 4 == 3) 0.77f + next() * 0.06f else 0.14f + next() * 0.22f,
            turn = next() * 64 - 32,
            scale = 0.6f + next() * next() * 1.5f,
            alpha = 0.1f + next() * 0.16f,
        )
    }
}

private fun DrawScope.pose(papers: Papers, i: Int, loose: LooseSheet): Pose {
    fun resting(strength: Float, afloat: Float) =
        Pose(loose.x * size.width, loose.y * size.height, loose.turn, loose.scale, loose.alpha * strength, 0f, afloat)
    return when (papers) {
        is Papers.Loose -> resting(papers.strength, 1f)
        is Papers.Row -> {
            val count = min(papers.count, MAX_ROW)
            if (i >= count) return resting(0.3f, 0f)
            val fromMiddle = i - (count - 1) / 2f
            Pose(size.width / 2 + fromMiddle * 26.dp.toPx(), RowTop.toPx(), fromMiddle * 3, 1.35f, 1f, 1f, 0f)
        }
        is Papers.Pile -> {
            if (i >= min(papers.count, MAX_PILE)) return resting(0.45f, 0f)
            Pose(size.width / 2, size.height * PILE_HEIGHT - i * PileStep.toPx(), 0f, 3.4f, 1f, 1f, 0f)
        }
    }
}

private fun DrawScope.drawSheet(pose: Pose, i: Int, turn: Float, sheet: Path, fold: Path) {
    if (pose.alpha <= 0f) return
    val wave = sin((turn * (3 + i % 4) + i * 0.37f) * 2 * PI.toFloat()) * pose.afloat
    // Every second sheet a shade darker, so neighbours stay apart when they overlap.
    val lit = if (i % 2 == 0) Dusk.Lit else lerp(Dusk.Lit, Dusk.Deep, 0.14f)
    val middle = Offset(SheetWidth.toPx() / 2, SheetHeight.toPx() / 2)
    val left = pose.x - middle.x + wave * 5.dp.toPx()
    val top = pose.y - middle.y + wave * 7.dp.toPx()
    withTransform({
        translate(left, top)
        rotate(pose.turn + wave * 4, middle)
        scale(pose.scale, pose.scale, middle)
    }) {
        drawPath(sheet, lerp(Color.White, lit, pose.lit), alpha = pose.alpha)
        drawPath(fold, Color.Black, alpha = 0.2f * pose.alpha)
    }
}

private fun DrawScope.sheetPath(size: Size = Size(SheetWidth.toPx(), SheetHeight.toPx())) = Path().apply {
    val r = 2.5.dp.toPx()
    val (w, h) = size
    moveTo(r, 0f)
    lineTo(w * 0.68f, 0f)
    lineTo(w, h * 0.24f)
    lineTo(w, h - r)
    quadraticTo(w, h, w - r, h)
    lineTo(r, h)
    quadraticTo(0f, h, 0f, h - r)
    lineTo(0f, r)
    quadraticTo(0f, 0f, r, 0f)
    close()
}

private fun DrawScope.foldPath(size: Size = Size(SheetWidth.toPx(), SheetHeight.toPx())) = Path().apply {
    val (w, h) = size
    moveTo(w * 0.68f, 0f)
    lineTo(w * 0.68f, h * 0.24f)
    lineTo(w, h * 0.24f)
    close()
}

/** [count] sheets of one [color] in rows of [columns]: a picture of how much space something takes. */
@Composable
fun SheetGrid(count: Int, columns: Int, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val sheet = sheetPath()
        val fold = foldPath()
        val step = size.width / columns
        val row = GridRow.toPx()
        repeat(count) { i ->
            withTransform({ translate(i % columns * step, i / columns * row) }) {
                drawPath(sheet, color)
                drawPath(fold, Color.Black, alpha = 0.2f)
            }
        }
    }
}

internal val GridRow: Dp = 34.dp
