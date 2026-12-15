package com.borealis.tv.model

enum class Kind { LIVE, MOVIE, SERIES }

data class Account(val id: Long, val name: String, val server: String, val user: String)

data class Category(val id: String, val name: String)

data class Channel(val streamId: Int, val name: String, val logo: String?, val categoryId: String)

data class Movie(
    val streamId: Int,
    val name: String,
    val poster: String?,
    val categoryId: String,
    val rating: Float?,
    val ext: String,
    val year: Int? = null,
    /** The TMDB number, when the list gives it: two copies of one film share it. */
    val tmdb: String? = null,
)

data class Series(
    val seriesId: Int,
    val name: String,
    val poster: String?,
    val categoryId: String,
    val plot: String?,
    /** As the provider writes it ("Thriller, Drama"), when it does. */
    val genre: String? = null,
    val rating: Float? = null,
    val year: Int? = null,
    val tmdb: String? = null,
)

/** One entry of the TV guide. Times in milliseconds since 1970. */
data class Programme(val title: String, val description: String, val startMs: Long, val endMs: Long)

data class Episode(
    val id: String,
    val season: Int,
    val number: Int,
    val title: String,
    val ext: String,
)
