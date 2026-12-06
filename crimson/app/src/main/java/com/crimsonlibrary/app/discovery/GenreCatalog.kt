package com.crimsonlibrary.app.discovery

data class GenreInterest(val id: String, val label: String)

/** Shared genre vocabulary used by first-run onboarding and Google Books discovery queries. */
object GenreCatalog {
    val all = listOf(
        GenreInterest("fantasy", "Fantasy"),
        GenreInterest("romance", "Romance"),
        GenreInterest("romantasy", "Romantasy"),
        GenreInterest("dark_romance", "Dark Romance"),
        GenreInterest("mystery", "Mystery"),
        GenreInterest("cozy_mystery", "Cozy Mystery"),
        GenreInterest("thriller", "Thriller"),
        GenreInterest("horror", "Horror"),
        GenreInterest("scifi", "Science Fiction"),
        GenreInterest("historical", "Historical Fiction"),
        GenreInterest("hist_romance", "Historical Romance"),
        GenreInterest("contemporary", "Contemporary Romance"),
        GenreInterest("adventure", "Adventure"),
        GenreInterest("ya", "Young Adult"),
        GenreInterest("na", "New Adult"),
        GenreInterest("paranormal", "Paranormal"),
        GenreInterest("literary", "Literary Fiction")
    )
    fun labels(ids: Set<String>): List<String> = all.filter { it.id in ids }.map { it.label }
}
