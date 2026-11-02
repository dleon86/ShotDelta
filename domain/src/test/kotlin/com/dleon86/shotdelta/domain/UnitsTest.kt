package com.dleon86.shotdelta.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UnitsTest {
    @Test fun formatsLength() {
        assertEquals("0.62 in", formatLength(15.75, UnitSystem.IMPERIAL))
        assertEquals("15.8 mm", formatLength(15.75, UnitSystem.METRIC))
    }

    @Test fun formatsDistance() {
        assertEquals("10 yd", formatDistance(9.144, UnitSystem.IMPERIAL))
        assertEquals("9.1 m", formatDistance(9.144, UnitSystem.METRIC))
    }

    @Test fun parsesDistance() {
        assertEquals(9.144, parseDistance("10", UnitSystem.IMPERIAL)!!, 1e-9)
        assertEquals(25.0, parseDistance("25", UnitSystem.METRIC)!!, 1e-9)
        assertNull(parseDistance("abc", UnitSystem.METRIC))
        assertNull(parseDistance("0", UnitSystem.METRIC))
    }

    @Test fun angularSize() {
        assertEquals(17.19, moa(50.0, 10.0), 0.01)
        assertEquals(5.0, mil(50.0, 10.0), 0.001)
    }

    @Test fun vectorMath() {
        assertEquals(5.0, (Vec2(4.0, 6.0) - Vec2(1.0, 2.0)).length(), 1e-9)
        assertEquals(Vec2(2.0, 4.0), Vec2(1.0, 2.0) * 2.0)
    }

    @Test fun distanceFieldTextRoundsToATenthAndDropsTrailingZero() {
        assertEquals("19", distanceFieldText(19 * METERS_PER_YARD, UnitSystem.IMPERIAL))
        assertEquals("17.4", distanceFieldText(17.3736, UnitSystem.METRIC))
        assertEquals("10", distanceFieldText(10.0, UnitSystem.METRIC))
    }
}
