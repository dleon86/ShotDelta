package com.dleon86.shotdelta.domain

import kotlin.math.roundToInt

/** One rear camera as the phone reports it. */
data class PhysicalLens(val id: String, val focalMm: Double, val sensorWidthMm: Double)

enum class LensKind(val displayName: String) { ULTRAWIDE("Ultrawide"), MAIN("Main"), TELEPHOTO("Telephoto") }

/** A lens the user can pick. [zoom] is how much it magnifies compared with the main lens. */
data class CameraLens(val id: String, val kind: LensKind, val zoom: Double, val focalMm: Double) {
    val label: String
        get() = "${kind.displayName} ${if (zoom < 1) "${(zoom * 10).roundToInt() / 10.0}" else "${zoom.roundToInt()}"}x"
}

/**
 * Turns the phone's raw camera list into a short menu, widest lens first. Phones can list the same
 * lens twice, once with its full sensor and once cropped; the full sensor is kept. Returns an empty
 * list when there's nothing to choose between.
 */
fun lensMenu(all: List<PhysicalLens>, mainFocalMm: Double): List<CameraLens> {
    val lenses = all.groupBy { it.focalMm }.values.map { same -> same.maxBy { it.sensorWidthMm } }
    val main = lenses.find { it.focalMm == mainFocalMm } ?: return emptyList()
    if (lenses.size < 2) return emptyList()
    // A longer focal length or a smaller sensor both narrow the view, so their ratio gives the zoom.
    fun reach(lens: PhysicalLens) = lens.focalMm / lens.sensorWidthMm
    return lenses.map { lens ->
        val zoom = reach(lens) / reach(main)
        val kind = when {
            lens == main -> LensKind.MAIN
            zoom < 1 -> LensKind.ULTRAWIDE
            else -> LensKind.TELEPHOTO
        }
        CameraLens(lens.id, kind, zoom, lens.focalMm)
    }.sortedBy { it.zoom }
}

/** The lens of this [kind], or the main lens if this phone doesn't have one. */
fun List<CameraLens>.choose(kind: LensKind): CameraLens? =
    find { it.kind == kind } ?: find { it.kind == LensKind.MAIN }
