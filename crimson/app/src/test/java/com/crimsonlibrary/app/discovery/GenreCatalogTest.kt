package com.crimsonlibrary.app.discovery

import org.junit.Assert.*
import org.junit.Test

class GenreCatalogTest {
    @Test fun exposesTheLoreGenreChoicesWithoutDuplicateIds() {
        assertEquals(17, GenreCatalog.all.size)
        assertEquals(GenreCatalog.all.size, GenreCatalog.all.map { it.id }.distinct().size)
        assertTrue(GenreCatalog.all.any { it.label == "Romantasy" })
        assertTrue(GenreCatalog.all.any { it.label == "Cozy Mystery" })
        assertTrue(GenreCatalog.all.any { it.label == "Historical Romance" })
    }

    @Test fun selectedGenreIdsResolveToStableDisplayLabelsInCatalogOrder() {
        assertEquals(
            listOf("Fantasy", "Romantasy", "Mystery"),
            GenreCatalog.labels(setOf("mystery", "romantasy", "fantasy"))
        )
    }
    @Test fun selectedGenresResolveToLoreQueryRecipes() {
        assertEquals(
            listOf("romantasy", "subject:Fantasy subject:Romance", "\"dark romance\""),
            GenreCatalog.queries(setOf("romantasy", "dark_romance"))
        )
    }
    @Test fun subgenreRankingIncludesParentGenreTerms() {
        assertEquals(
            listOf("romantasy", "fantasy", "romance", "dark romance"),
            GenreCatalog.matchTerms(setOf("romantasy", "dark_romance"))
        )
    }


}
