package com.borealis.tv.player

import com.borealis.tv.data.CatalogRepository
import com.borealis.tv.data.UserRepository
import com.borealis.tv.model.Channel
import com.borealis.tv.ui.common.FavState
import kotlinx.coroutines.CoroutineScope

/** What the player needs from the app. [io] must outlive the screen: the last watch time and resume position are written as it closes. */
class PlayerEnv(
    val accountId: Long,
    val user: UserRepository,
    val catalog: CatalogRepository,
    val favs: FavState,
    val io: CoroutineScope,
    /** Stream URL of a live channel (live only). */
    val urlOf: (Channel) -> String = { "" },
    /** Told which live channel is on screen, so the list comes back on that one. */
    val onLive: (Int) -> Unit = {},
    /** A player already showing the channel (the live preview): the full screen takes it over instead of opening its own. */
    val shared: androidx.media3.exoplayer.ExoPlayer? = null,
    /** The video surface of that player, already on screen: it is only made bigger, never replaced. */
    val sharedView: androidx.media3.ui.PlayerView? = null,
    /** The channel watched before the one being opened. */
    val previous: Int? = null,
)
