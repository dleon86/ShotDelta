package com.dleon86.shotdelta.vision

import com.dleon86.shotdelta.domain.Targets
import com.dleon86.shotdelta.domain.Vec2
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.core.TermCriteria
import org.opencv.imgproc.Imgproc
import org.opencv.video.Video
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Finds a Shoot-N-C sheet, including a small one seen through a spotting scope.
 *
 * Color alone can't do it: halos are the same color as the border, and black dots cover the corners.
 * So the colored patches only suggest outlines, and each suggestion is scored by how well the picture
 * inside it matches a drawing of the ideal sheet. The best few are then nudged into place (ECC). A
 * poor match means "not found", which is what keeps wood and grass from being taken for a target.
 */
object ShootNcFinder {
    private const val WORK_LONG_SIDE = 800.0
    /** Side of the ideal drawing, and of the smaller one used for quick scoring. */
    private const val DRAWING = 300
    private const val QUICK = 100
    private val COLOR_CUTOFFS = listOf(22.0, 32.0, 42.0, 55.0)
    private const val MAX_PATCHES = 6
    private const val MIN_PATCH_FRACTION = 0.0002
    private const val MIN_SHEET_FRACTION = 0.01
    // Measured on shots/003: about 0.4 for a worn, overexposed sheet and 0.9 for a new one.
    private const val MIN_FIT = 0.35

    private val drawing: Mat by lazy { drawIdealSheet() }
    private val softDrawing: Mat by lazy { Mat().also { Imgproc.GaussianBlur(drawing, it, Size(), 1.0) } }
    private val quickDrawing: Mat by lazy {
        Mat().also { Imgproc.resize(drawing, it, Size(QUICK.toDouble(), QUICK.toDouble()), 0.0, 0.0, Imgproc.INTER_AREA) }
    }

    /**
     * Returns the sheet's corners in [bgr]'s pixels, or null. [hint] is where the sheet was last seen,
     * tried as an extra guess.
     */
    fun find(bgr: Mat, hint: Quad? = null): Quad? = MatPool().use { pool ->
        // Small camera frames are enlarged too: blur and patch sizes below are tuned for this one size.
        val scale = WORK_LONG_SIDE / maxOf(bgr.width(), bgr.height())
        val small = pool.mat()
        val method = if (scale < 1) Imgproc.INTER_AREA else Imgproc.INTER_LINEAR
        Imgproc.resize(bgr, small, Size(bgr.width() * scale, bgr.height() * scale), 0.0, 0.0, method)
        val color = pool.keep(yellowGreen(small))

        val guesses = (outlines(color) + listOfNotNull(hint?.scaled(scale)))
            .filter { it.isRoughlySquare(maxSideRatio = 1.5, maxAngleErrorDeg = 35.0) }
            .map { it to quickFit(color, it) }
            .sortedByDescending { it.second }
        val best = distinct(guesses.map { it.first }, limit = 4)
            .map { refine(color, it) }
            .filter { it.quad.isRoughlySquare(maxSideRatio = 1.25, maxAngleErrorDeg = 12.0) }
            .maxByOrNull { it.fit }
        best?.takeIf { it.fit >= MIN_FIT }?.quad?.scaled(1 / scale)
    }

    private class Fit(val quad: Quad, val fit: Double)

    /** Possible outlines: the extreme corners of every combination of the biggest yellow-green patches. */
    private fun outlines(color: Mat): List<Quad> = MatPool().use { pool ->
        val imageArea = color.total().toDouble()
        val found = mutableSetOf<Quad>()
        for (cutoff in COLOR_CUTOFFS) for (close in listOf(0, 5)) {
            val mask = pool.mat()
            Imgproc.threshold(color, mask, cutoff, 255.0, Imgproc.THRESH_BINARY)
            mask.convertTo(mask, CvType.CV_8U)
            if (close > 0) {
                val kernel = pool.keep(Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(close.toDouble(), close.toDouble())))
                Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_CLOSE, kernel)
            }
            val patches = biggestPatches(mask, imageArea * MIN_PATCH_FRACTION)
            // Each bit of `pick` says whether that patch is part of the sheet.
            for (pick in 1 until (1 shl patches.size)) {
                val corners = patches.filterIndexed { i, _ -> pick and (1 shl i) != 0 }.flatMap { it.corners() }
                val quad = Quad.fromOutline(corners)
                found += quad
                found += withOneCornerRebuilt(quad)
            }
        }
        found.filter { it.areaPx() >= imageArea * MIN_SHEET_FRACTION }
    }

    /** The extreme corners of each of the largest connected patches in [mask]. */
    private fun biggestPatches(mask: Mat, minArea: Double): List<Quad> = MatPool().use { pool ->
        val labels = pool.mat(); val stats = pool.mat(); val centers = pool.mat()
        val count = Imgproc.connectedComponentsWithStats(mask, labels, stats, centers)
        val biggest = (1 until count)
            .map { it to stats.get(it, Imgproc.CC_STAT_AREA)[0] }
            .filter { it.second >= minArea }
            .sortedByDescending { it.second }
            .take(MAX_PATCHES)
        val row = IntArray(mask.width())
        biggest.map { (label, _) ->
            val top = stats.get(label, Imgproc.CC_STAT_TOP)[0].toInt()
            val height = stats.get(label, Imgproc.CC_STAT_HEIGHT)[0].toInt()
            val outline = mutableListOf<Vec2>()
            for (y in top until top + height) {
                labels.get(y, 0, row)
                // The extreme corners are always at the ends of some row.
                val first = row.indexOf(label)
                if (first < 0) continue
                outline += Vec2(first.toDouble(), y.toDouble())
                outline += Vec2(row.lastIndexOf(label).toDouble(), y.toDouble())
            }
            Quad.fromOutline(outline)
        }
    }

    /** A corner can be washed out or shot away; the other three say where it should be. */
    private fun withOneCornerRebuilt(q: Quad): List<Quad> {
        val c = q.corners()
        return (0 until 4).map { i ->
            Quad.fromCorners(c.toMutableList().also { it[i] = c[(i + 1) % 4] + c[(i + 3) % 4] - c[(i + 2) % 4] })
        }
    }

    /** The first [limit] quads that aren't near-copies of an earlier one. */
    private fun distinct(quads: List<Quad>, limit: Int): List<Quad> {
        val kept = mutableListOf<Quad>()
        for (q in quads) {
            if (kept.size == limit) break
            if (kept.none { k -> k.corners().zip(q.corners()).all { (a, b) -> (a - b).length() < 5.0 } }) kept += q
        }
        return kept
    }

    private fun quickFit(color: Mat, q: Quad): Double = MatPool().use { pool ->
        fit(color, pool.keep(drawingToImage(q, QUICK)), quickDrawing)
    }

    /** Slides and stretches the drawing until it lines up with the picture as well as it can. */
    private fun refine(color: Mat, start: Quad): Fit = MatPool().use { pool ->
        var quad = start
        var fit = fit(color, pool.keep(drawingToImage(start, DRAWING)), drawing)
        val soft = pool.mat()
        Imgproc.GaussianBlur(color, soft, Size(), 1.0)
        // Match at the sheet's own size in the picture; a bigger drawing has detail the picture lacks.
        val side = minOf(DRAWING.toDouble(), sqrt(start.areaPx())).roundToInt()
        val sized = pool.mat()
        Imgproc.resize(softDrawing, sized, Size(side.toDouble(), side.toDouble()), 0.0, 0.0, Imgproc.INTER_AREA)
        for (blur in listOf(9, 3)) { // coarse first, then fine
            val warp = pool.keep(drawingToImage(quad, side))
            warp.convertTo(warp, CvType.CV_32F)
            try {
                Video.findTransformECC(
                    sized, soft, warp, Video.MOTION_HOMOGRAPHY,
                    TermCriteria(TermCriteria.COUNT + TermCriteria.EPS, 60, 1e-4), Mat(), blur,
                )
            } catch (e: Exception) {
                continue // didn't settle; keep what we have
            }
            val corners = pool.keep(MatOfPoint2f())
            Core.perspectiveTransform(pool.keep(drawingCorners(side)), corners, warp)
            val moved = Quad.fromCorners(corners.toArray().map { Vec2(it.x, it.y) })
            val movedFit = fit(color, pool.keep(drawingToImage(moved, DRAWING)), drawing)
            if (movedFit >= fit) { quad = moved; fit = movedFit }
        }
        Fit(quad, fit)
    }

    /** -1 to 1: how closely the picture inside the outline matches [ideal], ignoring overall brightness. */
    private fun fit(color: Mat, drawingToImage: Mat, ideal: Mat): Double = MatPool().use { pool ->
        val flat = pool.mat(); val score = pool.mat()
        Imgproc.warpPerspective(color, flat, drawingToImage, ideal.size(), Imgproc.INTER_LINEAR + Imgproc.WARP_INVERSE_MAP)
        // With both images the same size this gives one number, the normalized correlation.
        Imgproc.matchTemplate(flat, ideal, score, Imgproc.TM_CCOEFF_NORMED)
        score.get(0, 0)[0]
    }

    private fun drawingCorners(side: Int): MatOfPoint2f {
        val s = side.toDouble()
        return MatOfPoint2f(Point(0.0, 0.0), Point(s, 0.0), Point(s, s), Point(0.0, s))
    }

    private fun drawingToImage(q: Quad, side: Int): Mat = MatPool().use { pool ->
        val to = pool.keep(MatOfPoint2f(*q.corners().map { Point(it.x, it.y) }.toTypedArray()))
        Imgproc.getPerspectiveTransform(pool.keep(drawingCorners(side)), to)
    }

    private fun Quad.isRoughlySquare(maxSideRatio: Double, maxAngleErrorDeg: Double): Boolean {
        val c = corners()
        val sides = (0 until 4).map { (c[(it + 1) % 4] - c[it]).length() }
        if (sides.min() < 1.0 || sides.max() / sides.min() > maxSideRatio) return false
        return cornerAnglesDeg().all { abs(it - 90.0) <= maxAngleErrorDeg }
    }

    /** The ideal sheet in [yellowGreen]'s terms: border 1, black 0, red -0.8. Drawn big, then shrunk, for smooth edges. */
    private fun drawIdealSheet(): Mat {
        val target = Targets.SHOOT_N_C_12
        val size = DRAWING * 4
        val px = size / target.widthMm
        val border = Scalar(1.0); val black = Scalar(0.0); val red = Scalar(-0.8)
        val big = Mat(size, size, CvType.CV_32F, border)
        fun dot(x: Double, y: Double, radiusMm: Double, color: Scalar) =
            Imgproc.circle(big, Point(x * px, y * px), (radiusMm * px).roundToInt(), color, -1)

        val c = target.aimPoint
        dot(c.x, c.y, target.zones.last().shape.widthMm / 2, black)
        for (ring in target.zones.dropLast(1)) {
            Imgproc.circle(big, Point(c.x * px, c.y * px), (ring.shape.widthMm / 2 * px).roundToInt(), red, (1.8 * px).roundToInt())
        }
        dot(c.x, c.y, 12.0, red)
        // Six cover-up dots in each corner; the bottom-left ones are red.
        val far = target.widthMm
        for ((x, y) in listOf(15.0 to 14.0, 39.0 to 14.0, 63.0 to 14.0, 15.0 to 39.0, 39.0 to 39.0, 15.0 to 63.0)) {
            dot(x, y, 11.2, black)
            dot(far - x, y, 11.2, black)
            dot(x, far - y, 11.2, red)
            dot(far - x, far - y, 11.2, black)
        }
        return Mat().also {
            Imgproc.resize(big, it, Size(DRAWING.toDouble(), DRAWING.toDouble()), 0.0, 0.0, Imgproc.INTER_AREA)
            big.release()
        }
    }
}
