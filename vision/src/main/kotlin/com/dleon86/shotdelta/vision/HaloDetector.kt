package com.dleon86.shotdelta.vision

import com.dleon86.shotdelta.domain.Targets
import com.dleon86.shotdelta.domain.Vec2
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Rect
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.roundToInt

/**
 * Finds new hits on a Shoot-N-C: places that were black in the previous photo and are yellow-green
 * in the current one. Both must be straightened and lined up with each other.
 */
object HaloDetector {
    private const val HALO_COLOR = 24.0
    /** Slightly less color already counts as an old halo, so its faint rim isn't reported as new. */
    private const val OLD_HALO_COLOR = 17.0
    private const val OLD_HALO_MARGIN_MM = 1.25
    private const val GAP_MM = 3.0
    private const val SPECK_MM = 2.5
    // Measured: whole halos 50-290 mm2, and 25 for one mostly hidden by an older halo.
    private const val MIN_AREA_MM2 = 15.0
    private const val MAX_AREA_MM2 = 900.0
    private const val MAX_LENGTH_TO_WIDTH = 3.0
    /** Smaller patches count only if a pellet hole shows; a blurrier photo can fatten an old halo this much. */
    private const val SURE_AREA_MM2 = 40.0
    /** A pellet hole is a dark spot narrower than this, and this much less yellow-green than its halo. */
    private const val HOLE_MAX_WIDTH_MM = 7.0
    private const val HOLE_CONTRAST = 10.0
    /** The hole can sit outside the new patch when an older halo covers part of the new one. */
    private const val HOLE_SEARCH_MM = 3.0
    private const val HALO_RIM_MM = 1.5
    /** The black circle's printed edge never lines up perfectly, so a strip along it is ignored. */
    private const val EDGE_MARGIN_MM = 4.8

    fun detectNew(previous: Mat, current: Mat): List<HoleCandidate> = MatPool().use { pool ->
        val before = pool.keep(yellowGreen(previous))
        val after = pool.keep(yellowGreen(current))

        val old = pool.keep(above(before, OLD_HALO_COLOR))
        Imgproc.dilate(old, old, pool.keep(ellipse(2 * OLD_HALO_MARGIN_MM)))
        val fresh = pool.keep(above(after, HALO_COLOR))
        fresh.setTo(Scalar(0.0), old)
        Core.bitwise_and(fresh, pool.keep(searchArea(fresh.size())), fresh)
        // Close first, to fill the pellet hole and gaps between flakes; then drop specks and slivers.
        Imgproc.morphologyEx(fresh, fresh, Imgproc.MORPH_CLOSE, pool.keep(ellipse(GAP_MM)))
        Imgproc.morphologyEx(fresh, fresh, Imgproc.MORPH_OPEN, pool.keep(ellipse(SPECK_MM)))

        val holes = pool.mat()
        Core.subtract(pool.keep(darkSpots(after)), pool.keep(darkSpots(before)), holes)

        val labels = pool.mat(); val stats = pool.mat(); val centers = pool.mat()
        val count = Imgproc.connectedComponentsWithStats(fresh, labels, stats, centers)
        (1 until count).mapNotNull { i ->
            val area = stats.get(i, Imgproc.CC_STAT_AREA)[0] / (PX_PER_MM * PX_PER_MM)
            val w = stats.get(i, Imgproc.CC_STAT_WIDTH)[0]; val h = stats.get(i, Imgproc.CC_STAT_HEIGHT)[0]
            if (area !in MIN_AREA_MM2..MAX_AREA_MM2 || maxOf(w, h) / minOf(w, h) > MAX_LENGTH_TO_WIDTH) return@mapNotNull null
            val box = Rect(stats.get(i, Imgproc.CC_STAT_LEFT)[0].toInt(), stats.get(i, Imgproc.CC_STAT_TOP)[0].toInt(), w.toInt(), h.toInt())
            val patch = pool.mat()
            Core.compare(pool.keep(labels.submat(box)), Scalar(i.toDouble()), patch, Core.CMP_EQ)
            val strength = Core.mean(pool.keep(after.submat(box)), patch).`val`[0]
            val hole = pelletHole(holes, labels, i, box)
            if (hole == null && area < SURE_AREA_MM2) return@mapNotNull null
            val center = hole ?: Vec2(centers.get(i, 0)[0], centers.get(i, 1)[0])
            HoleCandidate(Rectifier.pxToMm(center), strength * area)
        }.sortedByDescending { it.score }
    }

    /** Where the pellet went through, in pixels, for halo number [label], or null if no hole shows. */
    private fun pelletHole(holes: Mat, labels: Mat, label: Int, box: Rect): Vec2? = MatPool().use { pool ->
        val reach = (HOLE_MAX_WIDTH_MM * PX_PER_MM).roundToInt()
        val left = maxOf(0, box.x - reach); val top = maxOf(0, box.y - reach)
        val right = minOf(holes.width(), box.x + box.width + reach); val bottom = minOf(holes.height(), box.y + box.height + reach)
        val around = Rect(left, top, right - left, bottom - top)
        val halo = pool.mat()
        Core.compare(pool.keep(labels.submat(around)), Scalar(label.toDouble()), halo, Core.CMP_EQ)

        fun darkestIn(area: Mat): Vec2? {
            val darkest = Core.minMaxLoc(pool.keep(holes.submat(around)), area)
            return if (darkest.maxVal < HOLE_CONTRAST) null else Vec2(left + darkest.maxLoc.x, top + darkest.maxLoc.y)
        }
        // Look well inside the halo first: the gap between two neighboring halos is also a dark spot.
        val inside = pool.mat(); val beside = pool.mat()
        Imgproc.morphologyEx(halo, inside, Imgproc.MORPH_CLOSE, pool.keep(ellipse(HOLE_MAX_WIDTH_MM)))
        Imgproc.erode(inside, inside, pool.keep(ellipse(2 * HALO_RIM_MM)))
        Imgproc.dilate(halo, beside, pool.keep(ellipse(2 * HOLE_SEARCH_MM)))
        darkestIn(inside) ?: darkestIn(beside)
    }

    /**
     * How much each pixel belongs to a small dark spot with halo color around it ("black hat": fill in
     * narrow dark places, then see what the filling changed). Smoothed, so the peak is the spot's middle.
     */
    private fun darkSpots(color: Mat): Mat = Mat().also {
        val kernel = ellipse(HOLE_MAX_WIDTH_MM)
        Imgproc.morphologyEx(color, it, Imgproc.MORPH_BLACKHAT, kernel)
        Imgproc.GaussianBlur(it, it, Size(), PX_PER_MM)
        kernel.release()
    }

    /** Inside the black circle, clear of its edge and of the maker's name at the top and bottom. */
    private fun searchArea(size: Size): Mat {
        val target = Targets.SHOOT_N_C_12
        val area = Mat.zeros(size, CvType.CV_8U)
        val c = Rectifier.mmToPx(target.aimPoint)
        val radius = target.zones.last().shape.widthMm / 2 - EDGE_MARGIN_MM
        Imgproc.circle(area, Point(c.x, c.y), (radius * PX_PER_MM).roundToInt(), Scalar(255.0), -1)
        for ((top, bottom) in listOf(0.0 to 19.0, 286.0 to target.heightMm)) {
            val a = Rectifier.mmToPx(Vec2(target.aimPoint.x - 27, top))
            val b = Rectifier.mmToPx(Vec2(target.aimPoint.x + 27, bottom))
            Imgproc.rectangle(area, Point(a.x, a.y), Point(b.x, b.y), Scalar(0.0), -1)
        }
        return area
    }

    private fun above(image: Mat, cutoff: Double): Mat = Mat().also {
        Imgproc.threshold(image, it, cutoff, 255.0, Imgproc.THRESH_BINARY)
        it.convertTo(it, CvType.CV_8U)
    }

    private fun ellipse(mm: Double): Mat {
        val px = (mm * PX_PER_MM).roundToInt() or 1 // odd, so it has a middle pixel
        return Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(px.toDouble(), px.toDouble()))
    }
}
