package com.dleon86.shotdelta.domain

/**
 * Where a group landed relative to the aim point and how tight it was.
 * [rightMm] is positive right of the aim point; [upMm] is positive above it.
 */
data class GroupStats(
    val count: Int,
    val center: Vec2,
    val rightMm: Double,
    val upMm: Double,
    val extremeSpreadMm: Double,
    val meanRadiusMm: Double,
    val spreadMoa: Double,
    val spreadMil: Double,
)

/** Stats for hole centers in target coordinates (mm, +y down). Null for an empty group. */
fun computeGroupStats(holes: List<Vec2>, aim: Vec2, distanceM: Double): GroupStats? {
    if (holes.isEmpty()) return null
    val center = Vec2(holes.sumOf { it.x } / holes.size, holes.sumOf { it.y } / holes.size)

    var extremeSpread = 0.0
    for (i in holes.indices) for (j in i + 1 until holes.size) {
        extremeSpread = maxOf(extremeSpread, (holes[i] - holes[j]).length())
    }
    val meanRadius = holes.sumOf { (it - center).length() } / holes.size

    return GroupStats(
        count = holes.size,
        center = center,
        rightMm = center.x - aim.x,
        upMm = aim.y - center.y,
        extremeSpreadMm = extremeSpread,
        meanRadiusMm = meanRadius,
        spreadMoa = moa(extremeSpread, distanceM),
        spreadMil = mil(extremeSpread, distanceM),
    )
}
