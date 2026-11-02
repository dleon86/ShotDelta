package com.dleon86.shotdelta.ui.review

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.dleon86.shotdelta.domain.Vec2
import com.dleon86.shotdelta.process.loadUpright
import com.dleon86.shotdelta.ui.theme.LocalMarks
import com.dleon86.shotdelta.vision.Quad
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import java.io.File

/** The original photo, upright and shrunk for display, plus the factor back to full-size pixels. */
private class Preview(val bitmap: Bitmap, val toOriginal: Double)

/**
 * Lets the user place the four paper corners by hand when detection got them wrong (or found
 * nothing). Corners are in the original photo's pixels, the same space the pipeline uses.
 */
@Composable
fun CornerEditor(originalPath: String, initial: Quad?, onApply: (Quad) -> Unit, onCancel: () -> Unit) {
    val activeColor = LocalMarks.current.cornerActive
    var unreadable by remember { mutableStateOf(false) }
    val preview by produceState<Preview?>(null, originalPath) {
        value = withContext(Dispatchers.Default) {
            try {
                // Loaded through OpenCV (not BitmapFactory) so EXIF rotation matches the pipeline exactly.
                val mat = loadUpright(File(originalPath))
                val scale = 1600.0 / maxOf(mat.width(), mat.height())
                val small = Mat()
                Imgproc.resize(mat, small, Size(mat.width() * scale, mat.height() * scale))
                mat.release()
                Imgproc.cvtColor(small, small, Imgproc.COLOR_BGR2RGBA)
                val bmp = Bitmap.createBitmap(small.width(), small.height(), Bitmap.Config.ARGB_8888)
                Utils.matToBitmap(small, bmp)
                small.release()
                Preview(bmp, 1 / scale)
            } catch (e: Exception) {
                unreadable = true
                null
            }
        }
    }
    val p = preview
    if (p == null) {
        Box(Modifier.fillMaxWidth().padding(32.dp)) {
            if (unreadable) Text("This image can't be read. Try importing it as a JPEG.") else CircularProgressIndicator()
        }
        return
    }

    // Corner positions in preview-bitmap pixels.
    val corners = remember(p) {
        val w = p.bitmap.width.toDouble(); val h = p.bitmap.height.toDouble()
        val start = initial?.scaled(1 / p.toOriginal)?.corners()
            ?: listOf(Vec2(w * 0.1, h * 0.1), Vec2(w * 0.9, h * 0.1), Vec2(w * 0.9, h * 0.9), Vec2(w * 0.1, h * 0.9))
        mutableStateListOf(*start.toTypedArray())
    }
    var dragging by remember { mutableStateOf(-1) }

    Column {
        Text("Drag the four handles onto the corners of the paper.", Modifier.padding(16.dp))
        Box(Modifier.fillMaxWidth().aspectRatio(p.bitmap.width.toFloat() / p.bitmap.height)) {
            Image(p.bitmap.asImageBitmap(), contentDescription = "Original photo", contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
            Canvas(
                Modifier.fillMaxSize().pointerInput(p) {
                    val s = size.width / p.bitmap.width.toFloat()
                    detectDragGestures(
                        onDragStart = { o ->
                            dragging = corners.indices.minBy { (corners[it] * s.toDouble() - Vec2(o.x.toDouble(), o.y.toDouble())).length() }
                        },
                        onDragEnd = { dragging = -1 },
                        onDrag = { change, delta ->
                            change.consume()
                            if (dragging >= 0) corners[dragging] = corners[dragging] + Vec2(delta.x / s.toDouble(), delta.y / s.toDouble())
                        },
                    )
                },
            ) {
                val s = size.width / p.bitmap.width
                val pts = corners.map { Offset((it.x * s).toFloat(), (it.y * s).toFloat()) }
                for (i in 0 until 4) drawLine(Color.Yellow, pts[i], pts[(i + 1) % 4], strokeWidth = 4f)
                pts.forEachIndexed { i, o ->
                    drawCircle(if (i == dragging) activeColor else Color.Yellow, radius = 28f, center = o, style = Stroke(5f))
                }
            }
        }
        Row(Modifier.padding(16.dp)) {
            OutlinedButton(onClick = onCancel) { Text("Cancel") }
            Button(
                onClick = { onApply(Quad.fromCorners(corners.toList()).scaled(p.toOriginal)) },
                modifier = Modifier.padding(start = 12.dp),
            ) { Text("Apply") }
        }
    }
}
