package com.crimsonlibrary.app

import org.junit.Assert.*
import org.junit.Test

class BlossomPetalMotionTest {
    @Test fun petalsMoveAndRemainWithinBoundedDrift() {
        val start = BlossomPetalMotion.positions(0f)
        val later = BlossomPetalMotion.positions(0.25f)
        assertEquals(BLOSSOM_FLECK_COUNT, start.size)
        val petals = (0 until BLOSSOM_FLECK_COUNT).count { BlossomPetalMotion.isPetal(it) }
        assertTrue("Petals must outnumber leaves: petals=$petals flecks=$BLOSSOM_FLECK_COUNT",
            petals > BLOSSOM_FLECK_COUNT / 2)
        assertNotEquals(start, later)
        (start + later).forEach { petal ->
            assertTrue(petal.x in -0.05f..1.05f)
            assertTrue(petal.y in -0.061f..1.061f)
            assertTrue(petal.size in 7f..13f)
            assertTrue(petal.opacity in 0f..0.51f)
        }
    }

    @Test fun repeatingCycleReturnsToTheSamePositionsWithoutVisibleReset() {
        val start = BlossomPetalMotion.positions(0f)
        val repeat = BlossomPetalMotion.positions(1f)
        start.zip(repeat).forEach { (a, b) ->
            assertEquals(a.x, b.x, 0.0001f)
            assertEquals(a.y, b.y, 0.0001f)
            assertEquals(a.angle, b.angle, 0.0001f)
            assertEquals(a.opacity, b.opacity, 0.0001f)
        }
    }
}
