package com.dleon86.shotdelta.ui.session

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import com.dleon86.shotdelta.domain.TargetGeometry
import com.dleon86.shotdelta.domain.Vec2
import com.dleon86.shotdelta.ui.rememberBitmap

/** Converts between target millimeters and on-screen pixels for an image drawn at [scale] px/mm. */
class TargetMapper(val scale: Float) {
    fun toScreen(p: Vec2) = Offset((p.x * scale).toFloat(), (p.y * scale).toFloat())
    fun toMm(o: Offset) = Vec2(o.x / scale.toDouble(), o.y / scale.toDouble())
    fun mm(lengthMm: Double) = (lengthMm * scale).toFloat()
}

/**
 * A straightened target photo filling the width, with a drawing layer on top in target
 * coordinates. [onTapMm] receives taps already converted to millimeters.
 */
@Composable
fun TargetImage(
    imagePath: String?,
    target: TargetGeometry,
    modifier: Modifier = Modifier,
    onTapMm: ((Vec2) -> Unit)? = null,
    overlay: DrawScope.(TargetMapper) -> Unit = {},
) {
    val bitmap by rememberBitmap(imagePath)
    Box(modifier.fillMaxWidth().aspectRatio((target.widthMm / target.heightMm).toFloat())) {
        bitmap?.let {
            Image(it.asImageBitmap(), contentDescription = "Target photo", contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
        }
        Canvas(
            Modifier.fillMaxSize().let { m ->
                if (onTapMm == null) m else m.pointerInput(onTapMm) {
                    detectTapGestures { o -> onTapMm(TargetMapper(size.width / target.widthMm.toFloat()).toMm(o)) }
                }
            },
        ) {
            overlay(TargetMapper(size.width / target.widthMm.toFloat()))
        }
    }
}

/** A crosshair marking where the shooter aimed. */
fun DrawScope.drawAim(map: TargetMapper, aim: Vec2, color: Color = Color.Red, halo: Boolean = false) {
    val c = map.toScreen(aim)
    val r = map.mm(6.0)
    if (halo) {
        drawLine(Color.Black, c - Offset(r, 0f), c + Offset(r, 0f), strokeWidth = 6f)
        drawLine(Color.Black, c - Offset(0f, r), c + Offset(0f, r), strokeWidth = 6f)
        drawCircle(Color.Black, radius = r * 0.6f, center = c, style = Stroke(5f))
    }
    drawLine(color, c - Offset(r, 0f), c + Offset(r, 0f), strokeWidth = 3f)
    drawLine(color, c - Offset(0f, r), c + Offset(0f, r), strokeWidth = 3f)
    drawCircle(color, radius = r * 0.6f, center = c, style = Stroke(2f))
}

/** A box around a group's holes, padded by 6 mm, in the group's color. */
fun DrawScope.drawGroupBox(map: TargetMapper, holes: List<Vec2>, color: Color, halo: Boolean = false) {
    if (holes.isEmpty()) return
    val pad = 6.0
    val tl = map.toScreen(Vec2(holes.minOf { it.x } - pad, holes.minOf { it.y } - pad))
    val br = map.toScreen(Vec2(holes.maxOf { it.x } + pad, holes.maxOf { it.y } + pad))
    if (halo) drawRect(Color.Black, topLeft = tl, size = Size(br.x - tl.x, br.y - tl.y), style = Stroke(7f))
    drawRect(color, topLeft = tl, size = Size(br.x - tl.x, br.y - tl.y), style = Stroke(4f))
}
