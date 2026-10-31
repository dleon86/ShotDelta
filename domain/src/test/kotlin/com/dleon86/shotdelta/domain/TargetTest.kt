package com.dleon86.shotdelta.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TargetTest {
    @Test fun stadiumContainsAndScoresInnermostFirst() {
        val inner = ScoringZone("X", 10, Stadium(Vec2(0.0, 0.0), 10.0, 20.0))
        val outer = ScoringZone("9", 9, Stadium(Vec2(0.0, 0.0), 40.0, 60.0))
        val t = TargetGeometry("t", "t", 100.0, 100.0, Vec2(0.0, 0.0), listOf(inner, outer))
        assertEquals("X", t.score(Vec2(0.0, 7.0))?.label)   // inside the straight section
        assertEquals("9", t.score(Vec2(4.9, 9.9))?.label)  // outside the X's rounded end
        assertNull(t.score(Vec2(30.0, 0.0)))
    }

    @Test fun lookupById() {
        assertEquals(Targets.BC27_12x18, Targets.byId(Targets.BC27_12x18.id))
    }
}
