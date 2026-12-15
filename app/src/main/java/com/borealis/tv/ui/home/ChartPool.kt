package com.borealis.tv.ui.home

import com.borealis.tv.data.CatalogRepository
import com.borealis.tv.data.NetflixTop
import com.borealis.tv.model.Kind
import kotlin.random.Random

private const val ROW = 20
/** Series may be this old at the earliest; films are this year's only. */
private const val OLDEST_SERIES = 2023

/** The titles of the two charts, ready to show. */
class ChartPool(val films: List<ChartEntry>, val shows: List<ChartEntry>)

/**
 * Blocking, and quick: everything comes from the playlist kept on the TV (and the sheets already read), nothing is asked
 * of anyone. Note of 7,5 and more; films of this year, series from 2023 to this year, both by the system date.
 */
internal fun localCharts(accountId: Long, catalog: CatalogRepository): ChartPool {
    val year = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
    val sheets = java.io.File(catalog.cacheFolder(), "list-$accountId").apply { mkdirs() }
    val known = Sheets.read(sheets)

    val filmCats = catalog.categories(accountId, Kind.MOVIE)
    val filmNames = filmCats.associate { it.id to it.name }
    val filmShelves = allowedCategories(filmCats).toSet()
    val films = ArrayList<ChartEntry>()
    catalog.chartRows(accountId, false, MIN_NOTE, year) { id, name, poster, category, rating, _, _, tmdb ->
        // the year written in the name is the only one believed for a film
        if (category !in filmShelves || releaseYear(name) != year) return@chartRows
        val label = filmNames[category].orEmpty()
        val genres = known[id]?.genre?.takeIf { it.isNotBlank() } ?: label
        if (!wanted(genres) || !wanted(label.takeIf { genreTier(it) == null }.orEmpty())) return@chartRows
        val spoken = versionOf(name, label, false) ?: return@chartRows
        films += ChartEntry(id, name, poster, genres, rating, spoken, year, tmdb ?: known[id]?.tmdb)
    }

    val seriesCats = catalog.categories(accountId, Kind.SERIES)
    val seriesNames = seriesCats.associate { it.id to it.name }
    val seriesShelves = allowedCategories(seriesCats).toSet()
    // Egyptian shelves, never one for a year to come: it holds titles not out yet
    val egypt = seriesCats.filter { it.id in seriesShelves && arabicSeriesShelf(it.name) && Regex("20\\d\\d").findAll(it.name).none { y -> y.value.toInt() > year } }
        .map { it.id }.toSet()
    val shows = ArrayList<ChartEntry>()
    val arabic = ArrayList<ChartEntry>()
    catalog.chartRows(accountId, true, MIN_NOTE, null) { id, name, poster, category, rating, genre, listed, tmdb ->
        if (category !in seriesShelves) return@chartRows
        val sheet = known[-id]
        val label = seriesNames[category].orEmpty()
        val eg = category in egypt
        val released = releaseYear(name).takeIf { it > 0 } ?: sheet?.year?.takeIf { it > 0 } ?: listed.takeIf { it > 0 }
            ?: Regex("20\\d\\d").find(label)?.value?.toInt() ?: return@chartRows
        if (released !in OLDEST_SERIES..year) return@chartRows
        var genres = sheet?.genre?.takeIf { it.isNotBlank() } ?: genre?.takeIf { it.isNotBlank() } ?: label
        // an Arab serial that says nothing of its kind is a drama
        if (eg && genreTier(genres) == null) genres = "دراما $genres"
        if (!wanted(genres)) return@chartRows
        val spoken = if (eg) "AR" else versionOf(name, label, false) ?: return@chartRows
        (if (eg) arabic else shows) += ChartEntry(id, name, poster, genres, rating, spoken, released, tmdb ?: sheet?.tmdb)
    }
    android.util.Log.i("OstiTop", "local charts: ${films.size} films, ${shows.size} series, ${arabic.size} Egyptian")
    return ChartPool(topList(films, ROW), blend(topList(shows, ROW), topList(arabic, ROW), ROW))
}

/** Blocking. The shelves the other home styles also show. */
internal fun otherRails(accountId: Long, catalog: CatalogRepository, random: Random): List<Rail> {
    val films = catalog.categories(accountId, Kind.MOVIE)
    fun cards(band: String, rows: List<Triple<Int, String, String>>, series: Boolean = false) =
        rows.shuffled(random).take(18).map { (id, title, image) -> Card(id, title, image, band, series) }
    val list = buildList {
        pickBands(films).forEach { b -> add(Rail(b.title, cards(b.title, catalog.latestPosters(accountId, b.categoryIds, 80)))) }
        add(Rail("Séries récentes", cards("Séries récentes", catalog.latestSeries(accountId, 80), series = true)))
    }.filter { it.cards.isNotEmpty() }
    val all = list.flatMap { it.cards }
    val filmNotes = catalog.ratings(accountId, false, all.filter { !it.series }.map { it.id })
    val showNotes = catalog.ratings(accountId, true, all.filter { it.series }.map { it.id })
    return list.map { r -> Rail(r.title, r.cards.map { c -> Card(c.id, c.title, c.image, c.band, c.series, (if (c.series) showNotes else filmNotes)[c.id]) }) }
}
