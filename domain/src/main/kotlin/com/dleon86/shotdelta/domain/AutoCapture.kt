package com.dleon86.shotdelta.domain

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.hypot

/** What the capture screen should show for the latest camera frame. */
sealed interface CaptureState {
    data object NoPaper : CaptureState
    data class Hint(val text: String) : CaptureState
    data class Steady(val progress: Float) : CaptureState
    data object Fire : CaptureState
}

/**
 * Decides when the target is framed well enough and held still long enough to take the photo.
 * Pure logic, fed one detected outline per camera frame, so it can be tested without a camera.
 */
class AutoCaptureController(
    private val targetAspect: Double,
    private val steadyMillis: Long = 800,
) {
    private var lastCorners: List<Vec2>? = null
    private var steadySince: Long? = null
    private var fired = false

    /** [corners] are TL, TR, BR, BL in frame pixels, or null if no sheet was found. */
    @Synchronized
    fun onFrame(corners: List<Vec2>?, frameW: Int, frameH: Int, nowMs: Long): CaptureState {
        if (fired || corners == null) return notSteady(CaptureState.NoPaper)

        val areaFraction = area(corners) / (frameW.toDouble() * frameH)
        if (areaFraction < MIN_AREA) return notSteady(CaptureState.Hint("Move closer"))
        if (areaFraction > MAX_AREA) return notSteady(CaptureState.Hint("Step back"))
        if (cornerAngles(corners).any { abs(it - 90.0) > MAX_ANGLE_ERROR }) {
            return notSteady(CaptureState.Hint("Hold flatter"))
        }
        val width = ((corners[1] - corners[0]).length() + (corners[2] - corners[3]).length()) / 2
        val height = ((corners[3] - corners[0]).length() + (corners[2] - corners[1]).length()) / 2
        if (abs(height / width / targetAspect - 1.0) > MAX_ASPECT_ERROR) {
            return notSteady(CaptureState.Hint("Fit the whole target in view"))
        }

        val tolerance = STEADY_TOLERANCE * hypot(frameW.toDouble(), frameH.toDouble())
        val previous = lastCorners
        val moved = previous == null || previous.zip(corners).any { (a, b) -> (a - b).length() > tolerance }
        lastCorners = corners
        if (moved || steadySince == null) steadySince = nowMs

        val progress = (nowMs - steadySince!!).toFloat() / steadyMillis
        if (progress >= 1f) {
            fired = true
            return CaptureState.Fire
        }
        return CaptureState.Steady(progress)
    }

    /** Re-arms the controller after a photo has been handled. */
    @Synchronized
    fun reset() {
        fired = false
        lastCorners = null
        steadySince = null
    }

    private fun notSteady(state: CaptureState): CaptureState {
        lastCorners = null
        steadySince = null
        return state
    }

    private fun area(c: List<Vec2>): Double {
        var sum = 0.0
        for (i in 0 until 4) {
            val a = c[i]; val b = c[(i + 1) % 4]
            sum += a.x * b.y - b.x * a.y
        }
        return abs(sum) / 2
    }

    private fun cornerAngles(c: List<Vec2>): List<Double> = (0 until 4).map { i ->
        val prev = c[(i + 3) % 4] - c[i]
        val next = c[(i + 1) % 4] - c[i]
        val cos = (prev.x * next.x + prev.y * next.y) / (prev.length() * next.length())
        Math.toDegrees(acos(cos.coerceIn(-1.0, 1.0)))
    }

    private companion object {
        const val MIN_AREA = 0.20
        const val MAX_AREA = 0.85
        const val MAX_ANGLE_ERROR = 10.0
        const val MAX_ASPECT_ERROR = 0.15
        const val STEADY_TOLERANCE = 0.015
    }
}
