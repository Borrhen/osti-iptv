package com.borealis.tv.ui.vod

import androidx.compose.runtime.compositionLocalOf
import com.borealis.tv.data.CatalogRepository
import com.borealis.tv.data.UserRepository
import com.borealis.tv.xtream.XtreamClient

/** What the Films / Séries screens need, bundled so tests can pass in-memory repositories. [password] reads the vault (blocking). */
class VodServices(
    val user: UserRepository,
    val catalog: CatalogRepository,
    val client: XtreamClient,
    val password: (accountId: Long) -> String?,
)

/** Goes up each time the player closes: pages showing a resume position read it again. */
val LocalPlaybackCount = compositionLocalOf { 0 }
