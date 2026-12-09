package com.crimsonlibrary.app

import org.junit.Assert.assertEquals
import org.junit.Test

class ComicReadingDirectionTest {
    @Test fun directionReversesPageTurnWithoutChangingIndices() {
        assertEquals(1, comicSwipePageDelta(-100f, ComicReadingDirection.LEFT_TO_RIGHT, false))
        assertEquals(-1, comicSwipePageDelta(100f, ComicReadingDirection.LEFT_TO_RIGHT, false))
        assertEquals(-1, comicSwipePageDelta(-100f, ComicReadingDirection.RIGHT_TO_LEFT, false))
        assertEquals(1, comicSwipePageDelta(100f, ComicReadingDirection.RIGHT_TO_LEFT, false))
    }

    @Test fun shortAndZoomedDragsDoNotTurnPages() {
        ComicReadingDirection.values().forEach { direction ->
            assertEquals(0, comicSwipePageDelta(60f, direction, false))
            assertEquals(0, comicSwipePageDelta(-60f, direction, false))
            assertEquals(0, comicSwipePageDelta(200f, direction, true))
            assertEquals(0, comicSwipePageDelta(Float.NaN, direction, false))
            assertEquals(0, comicSwipePageDelta(Float.POSITIVE_INFINITY, direction, false))
        }
    }
}
