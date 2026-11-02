package com.dleon86.shotdelta.vision

import com.dleon86.shotdelta.domain.Vec2
import org.junit.Assert.assertTrue
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.imgcodecs.Imgcodecs
import org.opencv.imgproc.Imgproc
import java.io.File

/** Loads the real sample photos in shots/001 (path passed in by Gradle) for pipeline tests. */
object TestImages {
    init {
        nu.pattern.OpenCV.loadLocally()
    }

    private val dir = File(System.getProperty("shotsDir") ?: error("shotsDir system property not set"))
    val debugDir = File(System.getProperty("debugDir") ?: "build/debug").also { it.mkdirs() }

    val files: List<File> by lazy { dir.listFiles { f -> f.extension.equals("jpg", true) }!!.sortedBy { it.name } }

    private val cache = mutableMapOf<Int, Mat>()

    fun bgr(index: Int): Mat = cache.getOrPut(index) { Imgcodecs.imread(files[index].absolutePath) }

    fun all(): List<Pair<String, Mat>> = files.indices.map { files[it].name to bgr(it) }

    fun writeDebug(name: String, img: Mat) {
        Imgcodecs.imwrite(File(debugDir, name).absolutePath, img)
    }

    fun drawQuad(img: Mat, q: Quad, color: Scalar = Scalar(0.0, 255.0, 255.0)): Mat {
        val out = img.clone()
        val pts = q.corners()
        for (i in 0 until 4) {
            val a = pts[i]; val b = pts[(i + 1) % 4]
            Imgproc.line(out, Point(a.x, a.y), Point(b.x, b.y), color, 8)
        }
        return out
    }
}

fun assertQuadNear(expected: Quad, actual: Quad?, tolerancePx: Double) {
    requireNotNull(actual) { "no quad detected" }
    expected.corners().zip(actual.corners()).forEachIndexed { i, (e, a) ->
        val d = (e - a).length()
        assertTrue("corner $i off by ${d.toInt()} px: expected $e got $a", d <= tolerancePx)
    }
}

fun Vec2.toPoint() = Point(x, y)
