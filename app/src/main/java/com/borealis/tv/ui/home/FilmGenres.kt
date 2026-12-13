package com.borealis.tv.ui.home

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.io.File

/** Genres of films read from the provider's sheets, kept so each film is asked only once. */
internal object FilmGenres {
    private fun file(folder: File) = File(folder, "film-genres.tsv")

    fun read(folder: File): Map<Int, String> = runCatching {
        file(folder).readLines().mapNotNull { line -> line.split('\t', limit = 2).takeIf { it.size == 2 }?.let { (id, g) -> id.toIntOrNull()?.let { it to g } } }.toMap()
    }.getOrDefault(emptyMap())

    /** Asked behind the screen, four at most at a time. */
    suspend fun ask(folder: File, ids: List<Int>, sheet: suspend (Int) -> String?): Map<Int, String> {
        val found = java.util.concurrent.ConcurrentHashMap<Int, String>()
        ids.chunked(4).forEach { four ->
            coroutineScope { four.map { id -> async(Dispatchers.IO) { sheet(id)?.let { found[id] = it.replace('\t', ' ').replace('\n', ' ') } } }.awaitAll() }
        }
        if (found.isNotEmpty()) runCatching { file(folder).appendText(found.entries.joinToString("") { "${it.key}\t${it.value}\n" }) }
        return found
    }
}
