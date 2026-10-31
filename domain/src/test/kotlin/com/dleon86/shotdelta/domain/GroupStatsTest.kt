package com.dleon86.shotdelta.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GroupStatsTest {
    @Test fun twoHoleGroup() {
        val s = computeGroupStats(listOf(Vec2(0.0, 0.0), Vec2(30.0, 40.0)), aim = Vec2(0.0, 0.0), distanceM = 10.0)!!
        assertEquals(Vec2(15.0, 20.0), s.center)
        assertEquals(15.0, s.rightMm, 1e-9)
        assertEquals(-20.0, s.upMm, 1e-9)
        assertEquals(50.0, s.extremeSpreadMm, 1e-9)
        assertEquals(25.0, s.meanRadiusMm, 1e-9)
        assertEquals(17.19, s.spreadMoa, 0.01)
        assertEquals(5.0, s.spreadMil, 0.001)
    }

    @Test fun singleAndEmpty() {
        assertEquals(0.0, computeGroupStats(listOf(Vec2(5.0, 5.0)), Vec2(0.0, 0.0), 10.0)!!.extremeSpreadMm, 0.0)
        assertNull(computeGroupStats(emptyList(), Vec2(0.0, 0.0), 10.0))
    }
}
