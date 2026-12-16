package com.dleon86.shotdelta.vision

import com.dleon86.shotdelta.domain.TargetGeometry
import com.dleon86.shotdelta.domain.TargetLook
import org.opencv.core.Mat

/** Everything the app needs to see on one kind of target. */
interface TargetVision {
    /** The sheet's corners, or null. [hint] is where it was last seen. */
    fun findSheet(bgr: Mat, hint: Quad? = null): Quad?

    /** [moving] lined up with [reference] (both straightened), or null if that can't be trusted. */
    fun align(reference: Mat, moving: Mat): Mat?

    /** New hits since [previous]. [planned] is how many shots were fired; not every target needs it. */
    fun findNewHits(previous: Mat, current: Mat, planned: Int, caliberMm: Double): List<HoleCandidate>

    /** Whether a [straightened] photo is too shaken to measure from. False if this target has no check for it. */
    fun isBlurry(straightened: Mat): Boolean = false
}

fun visionFor(target: TargetGeometry): TargetVision = when (target.look) {
    TargetLook.BLUE_SILHOUETTE -> PaperVision
    TargetLook.SHOOT_N_C -> ShootNcVision
}

private object PaperVision : TargetVision {
    override fun findSheet(bgr: Mat, hint: Quad?) = PaperDetector.detect(bgr)
    override fun align(reference: Mat, moving: Mat): Mat? = Aligner.align(reference, moving)
    override fun findNewHits(previous: Mat, current: Mat, planned: Int, caliberMm: Double) =
        HoleDetector.detectNew(previous, current, planned, caliberMm)
}

private object ShootNcVision : TargetVision {
    override fun findSheet(bgr: Mat, hint: Quad?) = ShootNcFinder.find(bgr, hint)
    override fun align(reference: Mat, moving: Mat) = FeatureAligner.align(reference, moving)

    override fun isBlurry(straightened: Mat) = (EdgeBlur.measureMm(straightened) ?: 0.0) > EdgeBlur.TOO_BLURRY_MM

    // Halos are big and bright, so they aren't cut off at the planned count the way faint paper holes
    // are: hiding a halo the shooter can plainly see would be worse than one extra mark to delete.
    // Hits off the black are less certain, so they only fill in for shots still missing. More of them
    // than that means something else changed, and then none can be trusted.
    override fun findNewHits(previous: Mat, current: Mat, planned: Int, caliberMm: Double): List<HoleCandidate> = MatPool().use { pool ->
        val bent = pool.keep(FeatureAligner.bendOnto(current, previous))
        val halos = HaloDetector.detectNew(bent, current)
        val missing = planned - halos.size
        val offBlack = if (missing > 0) BorderHitDetector.detectNew(bent, current) else emptyList()
        if (offBlack.size <= missing) halos + offBlack else halos
    }
}
