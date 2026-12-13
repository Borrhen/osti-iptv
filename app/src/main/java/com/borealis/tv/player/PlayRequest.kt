package com.borealis.tv.player

import com.borealis.tv.model.Channel
import com.borealis.tv.model.Kind

/** One episode of the series being played, with its ready stream URL. */
data class EpisodeRef(val id: String, val season: Int, val number: Int, val title: String, val url: String)

/**
 * What the player needs to start. [id] identifies the item for resume: the channel's stream id for live, the movie's
 * stream id, or the episode id (as text). [zapList] is the list a live channel was picked from (Up/Down zap in it).
 */
data class PlayRequest(
    val kind: Kind,
    val id: String,
    val title: String,
    val url: String,
    val zapList: List<Channel>?,
    val startMs: Long,
    /** Episodes only: the series and all its episodes (previous / next / episode menu). */
    val seriesId: Int = 0,
    val seriesTitle: String = "",
    val episodes: List<EpisodeRef> = emptyList(),
)
