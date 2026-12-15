package com.borealis.tv.ui.home

import java.io.File

/** The last charts, kept so the home page shows at once; they are worked out again behind, once a day. */
internal object HomeCache {
    private const val RULES = "21" // changes when the way of choosing the titles does: the kept charts are then drawn again

    class Saved(val day: Long, val stamp: Long, val rails: List<Rail>)

    fun today(): Long = (System.currentTimeMillis() + java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis())) / 86_400_000L

    private fun file(folder: File, account: Long) = File(folder, "home-$account.tsv")
    private fun clean(text: String) = text.replace('\t', ' ').replace('\n', ' ')

    fun read(folder: File, account: Long): Saved? = runCatching {
        val lines = file(folder, account).readLines()
        val head = lines.first().split('\t')
        if (head.getOrNull(2) != RULES) return@runCatching null
        val cards = lines.drop(1).mapNotNull { line ->
            val c = line.split('\t')
            if (c.size < 6) null else Card(c[1].toInt(), c[5], c[4], c[0], c[2] == "1", c[3].toFloatOrNull(), c.getOrNull(6)?.toIntOrNull() ?: 0, c.getOrNull(7)?.takeIf { it.isNotBlank() })
        }
        // the month is in the names of the charts: last month's are not shown again
        val rails = cards.groupBy { it.band }.map { (band, list) -> Rail(band, list) }.filter { it.title == TOP_FILMS || it.title == TOP_SERIES }
        if (rails.isEmpty()) null else Saved(head[0].toLong(), head[1].toLong(), rails.sortedBy { if (it.title == TOP_FILMS) 0 else 1 })
    }.getOrNull()

    fun write(folder: File, account: Long, stamp: Long, rails: List<Rail>) {
        val charts = rails.filter { it.title == TOP_FILMS || it.title == TOP_SERIES }
        if (charts.isEmpty()) return
        runCatching {
            file(folder, account).writeText(today().toString() + "\t" + stamp + "\t" + RULES + "\n" + charts.flatMap { r ->
                r.cards.map { c -> listOf(clean(r.title), c.id, if (c.series) 1 else 0, c.rating ?: "", clean(c.image), clean(c.title), c.year, c.genre.orEmpty()).joinToString("\t") }
            }.joinToString("\n"))
        }
    }
}
