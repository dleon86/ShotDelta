package com.dleon86.shotdelta.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraLensTest {
    // What the owner's Pixel 10 Pro XL reports: three lenses, each listed full and cropped.
    private val pixel = listOf(
        PhysicalLens("2", 6.9, 9.792), PhysicalLens("5", 6.9, 4.896),
        PhysicalLens("4", 17.906, 5.6448), PhysicalLens("6", 17.906, 2.8224),
        PhysicalLens("3", 2.02, 5.6448), PhysicalLens("9", 2.02, 2.8224),
    )

    @Test fun `each lens appears once, widest first, with its full sensor`() {
        val menu = lensMenu(pixel, mainFocalMm = 6.9)
        assertEquals(listOf("3", "2", "4"), menu.map { it.id })
        assertEquals(listOf("Ultrawide 0.5x", "Main 1x", "Telephoto 5x"), menu.map { it.label })
    }

    @Test fun `nothing to choose between gives no menu`() {
        assertTrue(lensMenu(emptyList(), 6.9).isEmpty())
        assertTrue(lensMenu(pixel.take(2), 6.9).isEmpty())
        assertTrue(lensMenu(pixel, mainFocalMm = 5.0).isEmpty())
    }

    @Test fun `a lens this phone lacks falls back to main`() {
        val noTele = lensMenu(pixel.filter { it.focalMm < 10 }, 6.9)
        assertEquals(LensKind.MAIN, noTele.choose(LensKind.TELEPHOTO)?.kind)
        assertEquals(LensKind.ULTRAWIDE, noTele.choose(LensKind.ULTRAWIDE)?.kind)
        assertNull(emptyList<CameraLens>().choose(LensKind.MAIN))
    }
}
