package com.crimsonlibrary.app.discovery

import org.junit.Assert.*
import org.junit.Test

class DiscoveryEligibilityTest {
    private fun book(id: String, title: String) = GoogleBook(
        id = id, title = title, authors = emptyList(), description = null, categories = emptyList(),
        publishedDate = null, language = "en", thumbnailUrl = null, previewUrl = null,
        infoUrl = null, pageCount = null, isEbook = false
    )

    @Test fun excludesOwnedTitlesSavedBooksAndDismissedBooksCaseInsensitively() {
        val results = listOf(
            book("owned", "The Glass Garden"),
            book("saved", "A Saved Book"),
            book("dismissed", "A Dismissed Book"),
            book("fresh", "A Fresh Discovery")
        )
        val eligible = DiscoveryEligibility.filter(
            results, listOf("  THE   GLASS GARDEN "), setOf("saved"), setOf("dismissed")
        )
        assertEquals(listOf("fresh"), eligible.map { it.id })
    }

    @Test fun removesDuplicateVolumeIdsAndIgnoresBlankOwnedTitles() {
        val results = listOf(book("same", "One"), book("same", "One"), book("next", "Two"))
        val eligible = DiscoveryEligibility.filter(results, listOf("", "  "), emptySet(), emptySet())
        assertEquals(listOf("same", "next"), eligible.map { it.id })
    }

    @Test fun replenishesTwelveVisibleSlotsFromTheRemainingCandidatePool() {
        val candidates = (1..15).map { book("volume-$it", "Discovery $it") }
        val initial = DiscoveryEligibility.filter(candidates, emptyList(), emptySet(), emptySet()).take(12)
        assertEquals(12, initial.size)

        val saved = setOf("volume-2", "volume-5")
        val dismissed = setOf("volume-1")
        val replenished = DiscoveryEligibility.filter(candidates, emptyList(), saved, dismissed).take(12)

        assertEquals(12, replenished.size)
        assertFalse(replenished.any { it.id in saved || it.id in dismissed })
        assertTrue(replenished.any { it.id == "volume-13" })
        assertEquals(12, replenished.map { it.id }.distinct().size)
    }

    @Test fun ownedTitleExclusionIgnoresPunctuationDifferences() {
        val eligible = DiscoveryEligibility.filter(
            listOf(book("owned", "The Glass-Garden!"), book("fresh", "A Different Book")),
            listOf("The Glass Garden"), emptySet(), emptySet()
        )
        assertEquals(listOf("fresh"), eligible.map { it.id })
    }

    @Test fun interleavesSubjectResultsInsteadOfLettingTheFirstGenreDominate() {
        val fiction = listOf(book("f1", "Fiction 1"), book("f2", "Fiction 2"), book("f3", "Fiction 3"))
        val fantasy = listOf(book("a1", "Fantasy 1"), book("a2", "Fantasy 2"))
        val mystery = listOf(book("m1", "Mystery 1"))

        val mixed = DiscoveryEligibility.interleave(listOf(fiction, fantasy, mystery))

        assertEquals(listOf("f1", "a1", "m1", "f2", "a2", "f3"), mixed.map { it.id })
    }

    @Test fun interleaveDeduplicatesVolumesAcrossSubjectsWithoutChangingFirstSeenOrder() {
        val first = listOf(book("shared", "Shared"), book("first", "First"))
        val second = listOf(book("shared", "Shared copy"), book("second", "Second"))

        val mixed = DiscoveryEligibility.interleave(listOf(first, second))

        assertEquals(listOf("shared", "first", "second"), mixed.map { it.id })
        assertEquals("Shared", mixed.first().title)
    }
}
