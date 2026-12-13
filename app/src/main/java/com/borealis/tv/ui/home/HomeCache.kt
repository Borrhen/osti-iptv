package com.borealis.tv.ui.home

import java.io.File

/** The last charts, kept so the home page shows at once; they are worked out again behind, once a day. */
internal object HomeCache {
    class Saved(val day: Long, val rails: List<Rail>)

    fun today(): Long = (System.currentTimeMillis() + java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis())) / 86_400_000L

    private fun file(folder: File, account: Long) = File(folder, "home-$account.tsv")
    private fun clean(text: String) = text.replace('\t', ' ').replace('\n', ' ')

    fun read(folder: File, account: Long): Saved? = runCatching {
        val lines = file(folder, account).readLines()
        val cards = lines.drop(1).mapNotNull { line ->
            val c = line.split('\t')
            if (c.size < 6) null else Card(c[1].toInt(), c[5], c[4], c[0], c[2] == "1", c[3].toFloatOrNull())
        }
        // the month is in the names of the charts: last month's are not shown again
        val rails = cards.groupBy { it.band }.map { (band, list) -> Rail(band, list) }.filter { it.title == TOP_FILMS || it.title == TOP_SERIES }
        if (rails.isEmpty()) null else Saved(lines.first().toLong(), rails.sortedBy { if (it.title == TOP_FILMS) 0 else 1 })
    }.getOrNull()

    fun write(folder: File, account: Long, rails: List<Rail>) {
        val charts = rails.filter { it.title == TOP_FILMS || it.title == TOP_SERIES }
        if (charts.isEmpty()) return
        runCatching {
            file(folder, account).writeText(today().toString() + "\n" + charts.flatMap { r ->
                r.cards.map { c -> listOf(clean(r.title), c.id, if (c.series) 1 else 0, c.rating ?: "", clean(c.image), clean(c.title)).joinToString("\t") }
            }.joinToString("\n"))
        }
    }
}
