package com.borealis.tv.ui.home

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.io.File
import com.borealis.tv.xtream.VodMeta
import com.borealis.tv.data.NetflixTop
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** What the provider's sheet says of a title: its genre ("" if none) and year (0 if none). */
internal class Sheet(val genre: String, val year: Int, /** Null: read before notes were kept. 0: the sheet gives none. */ val rating: Float? = null,
    /** Null: read before it was kept. "": the sheet gives none. */ val tmdb: String? = null)

/** Sheets already read, kept so each title is asked only once. Ids: a film's own, a series' negated. */
internal object Sheets {
    private fun file(folder: File) = File(folder, "sheets.tsv")

    fun read(folder: File): Map<Int, Sheet> = runCatching {
        file(folder).readLines().mapNotNull { line ->
            val c = line.split('\t', limit = 3)
            if (c.size < 3) null else c[0].toIntOrNull()?.let { id -> val last = c[2].split('\t'); id to Sheet(last[0], c[1].toIntOrNull() ?: 0, last.getOrNull(1)?.toFloatOrNull(), last.getOrNull(2)?.takeIf { it.startsWith("=") }?.drop(1)) }
        }.toMap()
    }.getOrDefault(emptyMap())

    private fun identity(m: VodMeta): String {
        m.tmdb?.let { return it.replace('\t', ' ') }
        val who = listOf(m.director.orEmpty(), m.cast.orEmpty().split(',').take(3).joinToString(",")).map { NetflixTop.key(it) }
        return if (who.any { it.isEmpty() }) "" else "c:" + who.joinToString("|")
    }

    /** Asked behind the screen, two at a time and unhurried. Returns how many answered. */
    suspend fun ask(folder: File, ids: List<Int>, fetch: suspend (Int) -> VodMeta?): Int = withContext(Dispatchers.IO) {
        var answered = 0
        for (two in ids.chunked(2)) {
            val found = coroutineScope { two.map { id -> async(Dispatchers.IO) { fetch(id)?.let { id to it } } }.awaitAll() }.filterNotNull()
            if (found.isNotEmpty()) runCatching {
                file(folder).appendText(found.joinToString("") { (id, m) -> "$id\t${m.year?.toIntOrNull() ?: 0}\t${m.genre.orEmpty().replace('\t', ' ').replace('\n', ' ')}\t${m.rating ?: 0f}\t=${identity(m)}\n" })
            }
            answered += found.size
            delay(250)
        }
        answered
    }
}
