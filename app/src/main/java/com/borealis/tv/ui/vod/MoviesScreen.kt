package com.borealis.tv.ui.vod

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.borealis.tv.model.Kind
import com.borealis.tv.player.PlayRequest

@Composable
fun MoviesScreen(accountId: Long, services: VodServices, onPlay: (PlayRequest) -> Unit) {
    var open by rememberSaveable { mutableStateOf<Int?>(null) }
    var lastRow by rememberSaveable { mutableStateOf<String?>(null) } // the tile that opened the page: Back lands on it
    var lastId by rememberSaveable { mutableStateOf(0) }
    val browse = androidx.compose.runtime.remember { BrowseState() }
    val id = open
    if (id != null) {
        BackHandler { open = null }
        MovieDetail(accountId, id, services, onPlay) { open = it }
        return
    }
    VodBrowser(
        Kind.MOVIE, accountId, services,
        loadPage = { cat, limit, offset -> services.catalog.moviesOfCategory(accountId, cat, limit, offset).map { Poster(it.streamId, it.name, it.poster, it.rating) } },
        loadSorted = { cats, sort, limit, offset -> services.catalog.moviesSorted(accountId, cats, sort, limit, offset).map { Poster(it.streamId, it.name, it.poster, it.rating) } },
        loadSearch = { q, limit -> services.catalog.searchMovies(accountId, q, limit).map { Poster(it.streamId, it.name, it.poster, it.rating) } },
        onOpen = { row, tile -> lastRow = row; lastId = tile; open = tile },
        browse = browse,
        restore = lastRow?.let { Restore(it, lastId) }, onRestored = { lastRow = null },
        extraRows = listOf(
            "Continuer la lecture" to {
                val gone = services.user.dismissedResumes(accountId, Kind.MOVIE)
                services.user.resumeEntries(accountId, Kind.MOVIE, 100).filterNot { it.resume.watched || it.itemId.toIntOrNull() in gone }.take(20).mapNotNull { e -> e.itemId.toIntOrNull()?.let { services.catalog.movieById(accountId, it) } }
                    .map { Poster(it.streamId, it.name, it.poster, it.rating) }
            },
            "★  Favoris" to { services.catalog.favoriteMovies(accountId).map { Poster(it.streamId, it.name, it.poster, it.rating) } },
        ),
    )
}
