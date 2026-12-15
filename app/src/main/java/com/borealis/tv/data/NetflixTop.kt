package com.borealis.tv.data

import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/** How much a title was watched on Netflix: [recent] is this month's lists only, [total] counts every week. */
class Watched(val recent: Double, val total: Double, /** Year the title first entered the chart. */ val since: Int = 0)

/**
 * Netflix's own public weekly Top 10 (worldwide views), the only measure of what people really watch that needs no account.
 * One plain download of a public file, at most once a day; nothing about the viewer is sent.
 */
object NetflixTop {
    private const val ADDRESS = "https://www.netflix.com/tudum/top10/data/all-weeks-global.tsv"
    private const val DAY = 24 * 60 * 60 * 1000L

    private val marks = Regex("\\p{Mn}+")
    private val others = Regex("[^\\p{L}\\p{N}]+")

    /** The same title written two ways must meet: no accents, no case, no punctuation. */
    fun key(title: String): String =
        Normalizer.normalize(title, Normalizer.Form.NFD).replace(marks, "").lowercase(Locale.ROOT).replace("&", " and ").replace(others, " ").trim()

    /** Films and series apart: title key to what was watched. */
    class Chart(val films: Map<String, Watched>, val series: Map<String, Watched>) {
        val isEmpty get() = films.isEmpty() && series.isEmpty()
    }

    fun parse(lines: Sequence<String>): Chart {
        val rows = lines.iterator()
        if (!rows.hasNext()) return Chart(emptyMap(), emptyMap())
        val head = rows.next().split('\t').map { it.trim() }
        val week = head.indexOf("week"); val category = head.indexOf("category"); val title = head.indexOf("show_title")
        val views = head.indexOf("weekly_views"); val hours = head.indexOf("weekly_hours_viewed")
        if (week < 0 || category < 0 || title < 0) return Chart(emptyMap(), emptyMap())
        val date = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("UTC") }
        class Row(val time: Long, val series: Boolean, val key: String, val views: Double)
        val all = ArrayList<Row>(12_000)
        // the same week and the same title come back on many lines: worked out once each
        val weeks = HashMap<String, Long>(); val keys = HashMap<String, String>()
        while (rows.hasNext()) {
            val cells = rows.next().split('\t')
            val time = cells.getOrNull(week)?.let { w -> weeks.getOrPut(w) { runCatching { date.parse(w)?.time }.getOrNull() ?: -1L } }?.takeIf { it >= 0 } ?: continue
            val name = cells.getOrNull(title)?.let { n -> keys.getOrPut(n) { key(n) } }?.takeIf { it.isNotEmpty() } ?: continue
            // older weeks give hours only: two hours count as one view
            val seen = cells.getOrNull(views)?.toDoubleOrNull() ?: cells.getOrNull(hours)?.toDoubleOrNull()?.div(2) ?: continue
            all += Row(time, cells.getOrNull(category)?.startsWith("TV") == true, name, seen)
        }
        val latest = all.maxOfOrNull { it.time } ?: return Chart(emptyMap(), emptyMap())
        val year = java.util.Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        // The month in progress: its weekly lists only. Netflix publishes a week late, so early in a month the latest
        // published month stands until the new one appears
        fun month(time: Long) = year.apply { timeInMillis = time }.let { it.get(java.util.Calendar.YEAR) * 12 + it.get(java.util.Calendar.MONTH) }
        val current = month(latest)
        fun sum(series: Boolean) = all.filter { it.series == series }.groupBy { it.key }.mapValues { (_, weeks) ->
            Watched(
                weeks.sumOf { if (month(it.time) == current) it.views else 0.0 },
                weeks.sumOf { it.views },
                year.apply { timeInMillis = weeks.minOf { it.time } }.get(java.util.Calendar.YEAR),
            )
        }
        return Chart(sum(false), sum(true))
    }

    private var memo: Pair<Long, Chart>? = null

    /** Blocking. The copy of the day, downloaded if needed; an older copy rather than nothing. */
    fun load(folder: File): Chart {
        val file = File(folder, "netflix-top10.tsv")
        if (!file.exists() || System.currentTimeMillis() - file.lastModified() > DAY) {
            runCatching {
                val http = OkHttpClient.Builder().callTimeout(12, TimeUnit.SECONDS).build()
                http.newCall(Request.Builder().url(ADDRESS).header("User-Agent", "Mozilla/5.0").build()).execute().use { answer ->
                    val body = answer.body
                    if (answer.isSuccessful && body != null) {
                        val part = File(folder, "netflix-top10.part")
                        part.outputStream().use { out -> body.byteStream().copyTo(out) }
                        if (part.length() in 1..20_000_000) part.renameTo(file) else part.delete()
                    }
                }
            }
        }
        memo?.let { if (it.first == file.lastModified()) return it.second }
        val chart = runCatching { file.bufferedReader().useLines(::parse) }.getOrDefault(Chart(emptyMap(), emptyMap()))
        if (!chart.isEmpty) memo = file.lastModified() to chart
        android.util.Log.i("OstiTop", "netflix: ${chart.films.size} films, ${chart.series.size} series")
        return chart
    }
}
