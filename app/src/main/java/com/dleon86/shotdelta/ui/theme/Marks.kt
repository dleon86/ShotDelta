package com.dleon86.shotdelta.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.DrawStyle
import androidx.compose.ui.graphics.drawscope.Stroke

enum class MarkShape { CIRCLE, SQUARE, TRIANGLE, DIAMOND, INVERTED_TRIANGLE }

/** The colors and shapes the app draws on top of photos, in one place so they can be swapped as a set. */
data class MarkStyle(
    val groupColors: List<Color>,
    val groupShapes: List<MarkShape>,
    /** Whether marks get a dark outline, which keeps them readable on both pale paper and dark print. */
    val halo: Boolean,
    val aim: Color,
    val aimSetting: Color,
    val selected: Color,
    val cornerActive: Color,
    val coaching: Color,
    val steady: Color,
) {
    fun groupColor(index: Int): Color = groupColors[(index - 1).mod(groupColors.size)]
    fun groupShape(index: Int): MarkShape = groupShapes[(index - 1).mod(groupShapes.size)]
}

/** One color per group, cycling. Chosen to stay distinct on the blue target and on each other. */
val StandardMarks = MarkStyle(
    groupColors = listOf(
        Color(0xFFFFC107), // amber
        Color(0xFF00E676), // green
        Color(0xFFFF4081), // pink
        Color(0xFF00E5FF), // cyan
        Color(0xFFFF6E40), // orange
        Color(0xFFE040FB), // purple
        Color(0xFFFFFFFF), // white
        Color(0xFFC6FF00), // lime
    ),
    groupShapes = listOf(MarkShape.CIRCLE),
    halo = false,
    aim = Color.Red,
    aimSetting = Color.Yellow,
    selected = Color.Yellow,
    cornerActive = Color.Green,
    coaching = Color(0xFFEF9F27),
    steady = Color(0xFF97C459),
)

/**
 * Colors from the Okabe-Ito set, designed to stay apart for all common kinds of color blindness.
 * Color is never the only cue: each group also has its own shape. 6 colors and 5 shapes don't share
 * a factor, so a color-and-shape pair only repeats after 30 groups.
 */
val ColorblindMarks = MarkStyle(
    groupColors = listOf(
        Color(0xFFF0E442), // yellow
        Color(0xFF56B4E9), // sky blue
        Color(0xFFE69F00), // orange
        Color(0xFFFFFFFF), // white
        Color(0xFFCC79A7), // reddish purple
        Color(0xFF009E73), // bluish green
    ),
    groupShapes = listOf(MarkShape.CIRCLE, MarkShape.SQUARE, MarkShape.TRIANGLE, MarkShape.DIAMOND, MarkShape.INVERTED_TRIANGLE),
    halo = true,
    aim = Color.White,
    aimSetting = Color(0xFFF0E442),
    selected = Color.White,
    cornerActive = Color(0xFF56B4E9),
    coaching = Color(0xFFE69F00),
    steady = Color(0xFF56B4E9),
)

val LocalMarks = staticCompositionLocalOf { StandardMarks }

/** Draws [shape] around [center], [radius] out to its widest points. */
fun DrawScope.drawMarkShape(center: Offset, radius: Float, shape: MarkShape, color: Color, style: DrawStyle) {
    if (shape == MarkShape.CIRCLE) {
        drawCircle(color, radius, center, style = style)
        return
    }
    val r = radius * 1.25f // pointed shapes need more reach to leave the hole visible inside them
    val corners = when (shape) {
        MarkShape.SQUARE -> (radius * 1.05f).let { s -> listOf(Offset(-s, -s), Offset(s, -s), Offset(s, s), Offset(-s, s)) }
        MarkShape.TRIANGLE -> listOf(Offset(0f, -r * 1.2f), Offset(r * 1.1f, r * 0.8f), Offset(-r * 1.1f, r * 0.8f))
        MarkShape.INVERTED_TRIANGLE -> listOf(Offset(0f, r * 1.2f), Offset(-r * 1.1f, -r * 0.8f), Offset(r * 1.1f, -r * 0.8f))
        else -> listOf(Offset(0f, -r), Offset(r, 0f), Offset(0f, r), Offset(-r, 0f))
    }
    val path = Path().apply {
        moveTo(center.x + corners[0].x, center.y + corners[0].y)
        corners.drop(1).forEach { lineTo(center.x + it.x, center.y + it.y) }
        close()
    }
    drawPath(path, color, style = style)
}

/** A hole's outline, with a dark outline underneath when [halo] is on. */
fun DrawScope.drawHoleMark(center: Offset, radius: Float, shape: MarkShape, color: Color, width: Float, halo: Boolean) {
    if (halo) drawMarkShape(center, radius, shape, Color.Black, Stroke(width * 2f))
    drawMarkShape(center, radius, shape, color, Stroke(width))
}
