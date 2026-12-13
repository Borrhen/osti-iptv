package com.borealis.tv.ui.live

import com.borealis.tv.AppContainer
import com.borealis.tv.model.Kind
import com.borealis.tv.model.Programme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What the preview needs about a live channel of the active list. Reads the password only when asked, off the main thread. */
class LiveSource(private val c: AppContainer, private val accountId: Long) {
    private fun login() = c.user.account(accountId)?.let { a -> c.vault.get(accountId)?.let { a to it } }

    /** The stream addresses to try in order: .ts works on every server, .m3u8 on some. */
    suspend fun urls(streamId: Int): List<String> = withContext(Dispatchers.IO) {
        val (a, p) = login() ?: return@withContext emptyList()
        listOf("ts", "m3u8").map { c.client.streamUrl(a, p, Kind.LIVE, streamId, it) }
    }

    suspend fun guide(streamId: Int): List<Programme> = withContext(Dispatchers.IO) {
        val (a, p) = login() ?: return@withContext emptyList()
        c.client.shortEpg(a, p, streamId)
    }
}
