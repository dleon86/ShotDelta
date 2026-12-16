package com.dleon86.shotdelta.domain

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt

private const val LEVEL_WITHIN_DEG = 1.5

/**
 * How far the sheet is turned in the picture, in degrees; positive is clockwise.
 * [corners] are top-left, top-right, bottom-right, bottom-left in image pixels (+y down).
 */
fun tiltDegrees(corners: List<Vec2>): Double {
    // Adding the top and bottom edges averages their directions, so perspective mostly cancels.
    val across = (corners[1] - corners[0]) + (corners[2] - corners[3])
    return Math.toDegrees(atan2(across.y, across.x))
}

/** For the capture screen: "Level" or e.g. "Tilted 4° left". Only a help for setting up the phone holder. */
fun tiltText(corners: List<Vec2>): String {
    val tilt = tiltDegrees(corners)
    if (abs(tilt) < LEVEL_WITHIN_DEG) return "Level"
    return "Tilted ${abs(tilt).roundToInt()}° ${if (tilt > 0) "right" else "left"}"
}
