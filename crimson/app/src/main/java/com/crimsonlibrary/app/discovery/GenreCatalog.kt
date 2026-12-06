package com.crimsonlibrary.app.discovery

data class GenreInterest(val id: String, val label: String, val queries: List<String>)

/** Lore's genre vocabulary and query recipes, reused by Crimson's first-run onboarding. */
object GenreCatalog {
    val all = listOf(
        GenreInterest("fantasy", "Fantasy", listOf("subject:Fantasy")),
        GenreInterest("romance", "Romance", listOf("subject:Romance")),
        GenreInterest("romantasy", "Romantasy", listOf("romantasy", "subject:Fantasy subject:Romance")),
        GenreInterest("dark_romance", "Dark Romance", listOf("\"dark romance\"")),
        GenreInterest("mystery", "Mystery", listOf("subject:Mystery")),
        GenreInterest("cozy_mystery", "Cozy Mystery", listOf("\"cozy mystery\"")),
        GenreInterest("thriller", "Thriller", listOf("subject:Thriller")),
        GenreInterest("horror", "Horror", listOf("subject:Horror")),
        GenreInterest("scifi", "Science Fiction", listOf("subject:\"Science Fiction\"")),
        GenreInterest("historical", "Historical Fiction", listOf("subject:\"Historical Fiction\"")),
        GenreInterest("hist_romance", "Historical Romance", listOf("subject:\"Historical Romance\"")),
        GenreInterest("contemporary", "Contemporary Romance", listOf("subject:\"Contemporary Romance\"")),
        GenreInterest("adventure", "Adventure", listOf("subject:Adventure")),
        GenreInterest("ya", "Young Adult", listOf("subject:\"Young Adult\"")),
        GenreInterest("na", "New Adult", listOf("\"new adult\"")),
        GenreInterest("paranormal", "Paranormal", listOf("subject:Paranormal")),
        GenreInterest("literary", "Literary Fiction", listOf("subject:\"Literary Fiction\""))
    )

    fun labels(ids: Set<String>): List<String> = all.filter { it.id in ids }.map { it.label }
    fun queries(ids: Set<String>): List<String> = all.filter { it.id in ids }.flatMap { it.queries }.distinct()

    /** Category/title terms used by Lore's relevance ranking, including parent genres for subgenres. */
    fun matchTerms(ids: Set<String>): List<String> = all.filter { it.id in ids }.flatMap { genre ->
        when (genre.id) {
            "romantasy" -> listOf("romantasy", "fantasy", "romance")
            "dark_romance" -> listOf("dark romance", "romance")
            "cozy_mystery" -> listOf("cozy mystery", "mystery")
            "hist_romance" -> listOf("historical romance", "romance", "historical")
            "contemporary" -> listOf("contemporary romance", "romance")
            "scifi" -> listOf("science fiction", "sci fi")
            "historical" -> listOf("historical fiction", "historical")
            "ya" -> listOf("young adult")
            "na" -> listOf("new adult")
            else -> listOf(genre.label.lowercase())
        }
    }.distinct()
}
