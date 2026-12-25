package com.jeiel85.kkomul.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import com.jeiel85.kkomul.core.*
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sin

val GRASS = Color(0xFFA5D377)
val GRASS_DEEP = Color(0xFF86BF5B)
val SOIL = Color(0xFFE6CDA2)
val SOIL_DARK = Color(0xFFDDC08F)
val FENCE = Color(0xFF8A5A33)
val FENCE_TOP = Color(0xFFC08F5A)
val INK = Color(0xFF3A2A1C)
val PANEL = Color(0xFFFFF8EA)
val GREEN = Color(0xFF4E9A2E)
val WARM = Color(0xFFE8552D)

/** The pictures: the head looks up the screen, the body's band lies across the way it goes. */
class Art(val head: ImageBitmap, val body: ImageBitmap, val foods: List<ImageBitmap>, val stone: ImageBitmap)
/** What was just eaten and where: it is drawn getting smaller while the head moves onto its square. */
class Gulp(val square: Int, val kind: Int)

/** The fence takes this much of a square on every side of the bed. */
const val EDGE = .45f
/** Where the middle of the head's ball is in its picture, from the top (the feelers stand above it). */
private const val HEAD_MIDDLE = .592f

/** The side of a square for a bed drawn into a space of this size, and where the bed's first square begins in it. */
fun cellFor(size: Size) = minOf(size.width / (COLS + 2 * EDGE), size.height / (ROWS + 2 * EDGE))
fun cornerFor(size: Size) = cellFor(size).let { Offset((size.width - COLS * it) / 2, (size.height - ROWS * it) / 2) }

fun DrawScope.grass() = drawRect(Brush.verticalGradient(listOf(GRASS, GRASS_DEEP)))

/** A picture `wide` across with the given point of it (as parts of its width and height) at `at`, turned by `turn` degrees around that point. */
private fun DrawScope.put(image: ImageBitmap, at: Offset, wide: Float, turn: Float = 0f, alpha: Float = 1f, px: Float = .5f, py: Float = .5f) {
    if (wide < 1f) return
    val by = wide / image.width
    withTransform({ rotate(turn, at); translate(at.x - wide * px, at.y - image.height * by * py); scale(by, by, Offset.Zero) }) { drawImage(image, alpha = alpha) }
}
/** The way from one point to another as degrees a picture that looks up has to be turned by. */
private fun heading(from: Offset, to: Offset, otherwise: Float) = if ((to - from).getDistanceSquared() < .01f) otherwise else (atan2(to.x - from.x, -(to.y - from.y)) * 180 / PI).toFloat()
/** From one heading to another by the short way round. */
private fun between(a: Float, b: Float, part: Float): Float { var d = (b - a) % 360f; if (d > 180f) d -= 360f; if (d < -180f) d += 360f; return a + d * part }

/**
 * The bed with its fence and everything in it. `along` is how far the caterpillar is into the move it is making (0..1): each segment is drawn
 * on its way from the square it left to the square it is on. `time` only makes things sway.
 */
fun DrawScope.garden(art: Art, g: Garden, along: Float, time: Float, gulp: Gulp?) {
    val cell = cellFor(size); val corner = cornerFor(size); val w = COLS * cell; val h = ROWS * cell; val e = EDGE * cell
    fun mid(square: Int) = Offset(corner.x + (x(square) + .5f) * cell, corner.y + (y(square) + .5f) * cell)
    // The fence: a dark frame, its lighter top, and a thin shadow on the soil along it.
    drawRoundRect(FENCE, corner - Offset(e, e), Size(w + 2 * e, h + 2 * e), CornerRadius(e * 1.1f))
    drawRoundRect(FENCE_TOP, corner - Offset(e * .8f, e * .86f), Size(w + 1.6f * e, h + 1.5f * e), CornerRadius(e * .9f))
    drawRoundRect(FENCE, corner - Offset(e * .2f, e * .2f), Size(w + .4f * e, h + .4f * e), CornerRadius(e * .3f))
    drawRect(SOIL, corner, Size(w, h))
    for (s in 0 until COLS * ROWS) if ((x(s) + y(s)) % 2 == 1) drawRect(SOIL_DARK, corner + Offset(x(s) * cell, y(s) * cell), Size(cell, cell))
    drawRect(Brush.verticalGradient(listOf(Color(0x33000000), Color.Transparent), corner.y, corner.y + cell * .3f), corner, Size(w, cell * .3f))

    for (s in g.stones) { drawOval(Color(0x26000000), mid(s) + Offset(-cell * .46f, cell * .18f), Size(cell * .92f, cell * .34f)); put(art.stone, mid(s), cell * 1.04f) }
    if (g.leaf >= 0) put(art.foods[LEAF], mid(g.leaf), cell * .92f, turn = sin(time * .045f) * 7f)
    if (g.fruit >= 0) {
        // A fruit that is about to go blinks for its last two seconds.
        val going = g.fruitLeft < 2 * TICKS; val image = art.foods[g.fruitKind]
        put(image, mid(g.fruit) + Offset(0f, sin(time * .09f) * cell * .04f), cell * (if (g.fruitKind == BERRY) .74f else .86f), alpha = if (going) .35f + .65f * abs(sin(time * .16f)) else 1f)
    }

    // Where each segment is: on the way from where it was to where it is. With a move that made it longer only the new head moves; the rest lies still.
    val moving = g.moved && !g.over; val p = if (moving) along.coerceIn(0f, 1f) else 1f; val grew = g.tailWas < 0; val last = g.body.lastIndex
    fun was(i: Int) = if (grew) g.body[if (i == 0) 1 else i] else if (i < last) g.body[i + 1] else g.tailWas
    val at = List(g.body.size) { i -> lerp(mid(was(i)), mid(g.body[i]), p) }
    if (gulp != null && moving) put(art.foods[gulp.kind], mid(gulp.square), cell * .9f * (1f - p))
    val up = WAYS.indices.map { it * 90f }
    for (i in last downTo 1) {
        val wide = cell * (if (i == last) .74f else if (i == last - 1) .88f else 1f); val turn = heading(at[i], at[i - 1], up[g.way])
        // (Each segment sways a little to the side, one after the other: the wriggle.)
        val side = if (g.over) 0f else sin(time * .2f - i * 1.15f) * cell * .055f; val to = (turn * PI / 180).toFloat(); val spot = at[i] + Offset(kotlin.math.cos(to) * side, sin(to) * side)
        drawOval(Color(0x22000000), spot + Offset(-wide * .45f, wide * .2f), Size(wide * .9f, wide * .36f))
        put(art.body, spot, wide, turn)
    }
    // The head turns into its new way over the first part of the move.
    val now = heading(mid(was(0)), mid(g.body[0]), up[g.way]); val before = heading(mid(g.body[2]), mid(g.body[1]), now)
    val turn = if (!moving) (if (g.moved) now else up[g.way]) else between(before, now, (p / .45f).coerceAtMost(1f))
    drawOval(Color(0x22000000), at[0] + Offset(-cell * .56f, cell * .3f), Size(cell * 1.12f, cell * .44f))
    put(art.head, at[0], cell * 1.3f, turn, py = HEAD_MIDDLE)
}
