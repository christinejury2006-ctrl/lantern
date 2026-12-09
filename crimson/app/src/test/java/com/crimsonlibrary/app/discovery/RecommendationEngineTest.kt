package com.crimsonlibrary.app.discovery

import org.junit.Assert.*
import org.junit.Test

class RecommendationEngineTest {
    private fun book(
        id: String,
        title: String = "Fantasy $id",
        author: String = "Author $id",
        isbn: String? = null,
        rating: Float = 0f,
        ratings: Int = 0,
        published: String? = "2025",
        categories: List<String> = listOf("Fantasy")
    ) = GoogleBook(
        id = id, title = title, authors = listOf(author), description = null,
        categories = categories, publishedDate = published, language = "en",
        thumbnailUrl = null, previewUrl = null, infoUrl = null, pageCount = null,
        isEbook = false, averageRating = rating, ratingsCount = ratings, isbn = isbn
    )

    @Test fun excludesLibraryWorksByIsbnAndByNormalisedTitleAndAuthor() {
        val candidates = listOf(
            book("same-isbn", title = "A Different Edition", isbn = "9780306406157"),
            book("same-work", title = "The Glass Garden", author = "Jane Example"),
            book("fresh", title = "A New Fantasy", author = "Other Writer")
        )
        val library = listOf(
            LibraryWorkIdentity("Owned Book", "Someone Else", "9780306406157"),
            LibraryWorkIdentity("The Glass-Garden!", "Jane Example")
        )

        val result = RecommendationEngine.filterAndRank(
            candidates, listOf("Fantasy"), library, emptyList(), emptySet(), emptySet()
        )

        assertEquals(listOf("fresh"), result.map { it.id })
    }

    @Test fun sameWorkRecognisesDifferentVolumeIdsForSameIsbn() {
        val first = book("volume-a", isbn = "9780306406157")
        val second = book("volume-b", isbn = "9780306406157")
        assertTrue(RecommendationEngine.sameWork(first, second))
    }

    @Test fun validIsbn10And13AreEquivalentButInvalidIdentifiersDoNotHideBooks() {
        val first = book("a", title = "First", author = "One", isbn = "0-306-40615-2")
        val second = book("b", title = "Second", author = "Two", isbn = "9780306406157")
        assertTrue(RecommendationEngine.sameWork(first, second))
        val bad1 = book("c", title = "Third", author = "Three", isbn = "1234567890")
        val bad2 = book("d", title = "Fourth", author = "Four", isbn = "1234567890")
        assertFalse(RecommendationEngine.sameWork(bad1, bad2))
    }

    @Test fun rankingCapsRepeatedAuthorsAndKeepsAvoidedBooksBehindFreshOnes() {
        val candidates = (1..24).map { index ->
            val author = "Writer ${(index - 1) / 3 + 1}"
            book(
                id = "book-$index",
                title = "Fantasy Story $index",
                author = author,
                rating = if (index <= 4) 4.9f else 3.8f,
                ratings = if (index <= 4) 2_000 else 120,
                published = if (index % 2 == 0) "2026" else "2023"
            )
        }
        val avoided = setOf("book-1", "book-2", "book-3", "book-4")

        val result = RecommendationEngine.rank(candidates, listOf("Fantasy"), avoided)

        assertEquals(12, result.size)
        assertTrue(result.none { it.id in avoided })
        val authorCounts = result.groupingBy { it.authors.first() }.eachCount()
        assertTrue(authorCounts.values.all { it <= 2 })
    }

    @Test fun savedAndDismissedVolumeIdsAreNeverRecommended() {
        val candidates = (1..15).map { book("book-$it") }
        val result = RecommendationEngine.filterAndRank(
            candidates, listOf("Fantasy"), emptyList(), emptyList(),
            savedIds = setOf("book-1", "book-2"),
            dismissedIds = setOf("book-3")
        )
        assertEquals(12, result.size)
        assertTrue(result.none { it.id in setOf("book-1", "book-2", "book-3") })
    }
    @Test fun savedAndRejectedWorksStayExcludedWhenGoogleReturnsAnotherVolumeId() {
        val savedEdition = book("saved-edition", title = "The Glass Garden", author = "Jane Example")
        val rejectedEdition = book("rejected-edition", title = "The Dark Orchard", author = "Alex Writer")
        val alternateIds = listOf(
            book("new-saved-id", title = "The Glass-Garden!", author = "Jane Example"),
            book("new-rejected-id", title = "The Dark Orchard", author = "A. Writer"),
            book("fresh", title = "A Different Fantasy", author = "New Author")
        )

        val result = RecommendationEngine.filterAndRank(
            candidates = alternateIds,
            subjects = listOf("Fantasy"),
            library = emptyList(),
            excludedTitles = emptyList(),
            savedIds = emptySet(),
            dismissedIds = emptySet(),
            savedWorks = listOf(savedEdition),
            dismissedWorks = listOf(rejectedEdition)
        )

        assertEquals(listOf("fresh"), result.map { it.id })
    }


    @Test fun ownedWorksStayExcludedWhenGoogleReturnsAnotherVolumeId() {
        val owned = book("owned-id", title = "The Glass Garden", author = "Jane Example")
        val result = RecommendationEngine.filterAndRank(
            candidates = listOf(
                book("alternate-owned-id", title = "The Glass-Garden!", author = "Jane Example"),
                book("fresh", title = "A New Fantasy", author = "Other Writer")
            ),
            subjects = listOf("Fantasy"),
            library = emptyList(),
            excludedTitles = emptyList(),
            savedIds = emptySet(),
            dismissedIds = emptySet(),
            ownedWorks = listOf(owned)
        )

        assertEquals(listOf("fresh"), result.map { it.id })
    }

    @Test fun unknownAuthorIsNotEvidenceOfTheSameWork() {
        val candidate = book("candidate", title = "Common Title", author = "Unknown author")
        val result = RecommendationEngine.filterAndRank(
            candidates = listOf(candidate),
            subjects = emptyList(),
            library = listOf(LibraryWorkIdentity("Common Title", "unknown author")),
            excludedTitles = emptyList(),
            savedIds = emptySet(),
            dismissedIds = emptySet(),
            savedWorks = listOf(book("other", title = "Common Title", author = "Unknown author"))
        )
        assertEquals(listOf("candidate"), result.map { it.id })
        val saved = RecommendationEngine.filterAndRank(
            candidates = listOf(candidate), subjects = emptyList(), library = emptyList(),
            excludedTitles = emptyList(), savedIds = setOf("candidate"), dismissedIds = emptySet()
        )
        assertTrue("A saved wishlist item must remain excluded from recommendations", saved.isEmpty())
        assertFalse(RecommendationEngine.sameWork(candidate, book("other", title = "Common Title", author = "Unknown author")))
        assertTrue(RecommendationEngine.sameWork(candidate, candidate.copy(title = "Different title")))
        assertTrue(RecommendationEngine.sameWork(candidate.copy(isbn = "9780306406157"),
            candidate.copy(id = "another", isbn = "9780306406157")))
    }

    @Test fun candidatePoolCanHoldMoreThanTheVisibleTwelve() {
        val candidates = (1..60).map { index ->
            book("volume-$index", title = "Fantasy Book $index", author = "Writer $index Family $index")
        }

        val pool = RecommendationEngine.filterAndRank(
            candidates, listOf("Fantasy"), emptyList(), emptyList(),
            emptySet(), emptySet(), limit = 48
        )

        assertEquals(48, pool.size)
    }

}
