package com.borealis.tv.xtream

import com.borealis.tv.model.Channel
import com.borealis.tv.model.Episode
import com.borealis.tv.model.Movie
import com.borealis.tv.model.Series
import com.google.gson.stream.JsonReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.StringReader

class XtreamParserTest {
    private fun reader(json: String) = JsonReader(StringReader(json))

    private fun channels(json: String): List<Channel> {
        val out = mutableListOf<Channel>()
        XtreamParser.parseChannels(reader(json)) { out += it }
        return out
    }

    @Test
    fun parsesCategoryIdAsStringOrNumber() {
        val c = channels("""[{"stream_id":1,"name":"A","category_id":"12"},{"stream_id":2,"name":"B","category_id":12}]""")
        assertEquals(listOf("12", "12"), c.map { it.categoryId })
    }

    @Test
    fun nullLogoBecomesNull_notCrash() {
        val c = channels("""[{"stream_id":1,"name":"A","stream_icon":null,"category_id":"1"},{"stream_id":2,"name":"B","stream_icon":"","category_id":"1"}]""")
        assertNull(c[0].logo)
        assertNull(c[1].logo)
    }

    @Test
    fun itemWithoutStreamIdIsSkippedAndNameFallsBack() {
        val c = channels("""[{"name":"no id"},{"stream_id":5,"name":"","category_id":"1"}]""")
        assertEquals(1, c.size)
        assertEquals("Chaîne 5", c[0].name)
    }

    @Test
    fun errorObjectInsteadOfListThrowsFormatException() {
        var thrown = false
        try { channels("""{"user_info":{"auth":0}}""") } catch (e: XtreamFormatException) { thrown = true }
        assertTrue(thrown)
    }

    @Test
    fun falseOrNullMeansEmptyList() {
        assertEquals(0, channels("false").size)
        assertEquals(0, channels("null").size)
    }

    @Test
    fun missingRatingIsNull() {
        val out = mutableListOf<Movie>()
        XtreamParser.parseMovies(reader("""[{"stream_id":9,"name":"M","category_id":"3","rating":null},{"stream_id":10,"name":"N","category_id":"3","rating":"7.5","container_extension":"mkv"}]""")) { out += it }
        assertNull(out[0].rating)
        assertEquals("mp4", out[0].ext)
        assertEquals(7.5f, out[1].rating!!, 0.001f)
        assertEquals("mkv", out[1].ext)
    }

    @Test
    fun htmlInPlotIsStripped() {
        val out = mutableListOf<Series>()
        XtreamParser.parseSeries(reader("""[{"series_id":1,"name":"S","category_id":"1","plot":"<b>Une</b> histoire &amp; des gens."}]""")) { out += it }
        assertEquals("Une histoire & des gens.", out[0].plot)
    }

    @Test
    fun parsesCategories() {
        val c = XtreamParser.parseCategories(reader("""[{"category_id":"1","category_name":"Sport"},{"category_id":2,"category_name":"Films"}]"""))
        assertEquals(listOf("1" to "Sport", "2" to "Films"), c.map { it.id to it.name })
    }

    private val asObject = """{"info":{},"episodes":{"1":[{"id":"101","episode_num":1,"season":1,"title":"A","container_extension":"mp4"},{"id":"102","episode_num":2,"season":1,"title":"B","container_extension":"mkv"}],"2":[{"id":"201","episode_num":"1","title":"C"}]}}"""
    private val asList = """{"info":{},"episodes":[{"id":"101","episode_num":1,"season":1,"title":"A","container_extension":"mp4"},{"id":"102","episode_num":2,"season":1,"title":"B","container_extension":"mkv"},{"id":"201","episode_num":"1","season":2,"title":"C"}]}"""

    @Test
    fun episodesAsObjectAndAsListGiveSameResult() {
        val a: List<Episode> = XtreamParser.parseEpisodes(reader(asObject))
        val b: List<Episode> = XtreamParser.parseEpisodes(reader(asList))
        assertEquals(b, a)
        assertEquals(listOf(1 to 1, 1 to 2, 2 to 1), a.map { it.season to it.number })
        assertEquals("mp4", a.last().ext)
    }

    @Test
    fun seriesWithNoEpisodesGivesEmptyList() {
        assertEquals(0, XtreamParser.parseEpisodes(reader("""{"info":{},"episodes":[]}""")).size)
        assertEquals(0, XtreamParser.parseEpisodes(reader("""{"info":{}}""")).size)
    }

    @org.junit.Test fun shortGuideDecodesBase64SortsByTimeAndDropsUnusableEntries() {
        fun b(s: String) = java.util.Base64.getEncoder().encodeToString(s.toByteArray())
        val json = """{"epg_listings":[
            {"title":"${b("Soir")}","description":"","start_timestamp":"200","stop_timestamp":"300"},
            {"title":"${b("الأخبار")}","description":"${b("<b>Direct</b>")}","start_timestamp":100,"stop_timestamp":200},
            {"title":"${b("Sans heure")}"},
            {"title":"Texte simple !","start_timestamp":"300","stop_timestamp":"400"}]}"""
        val list = XtreamParser.parseShortEpg(com.google.gson.stream.JsonReader(java.io.StringReader(json)))
        org.junit.Assert.assertEquals(listOf("الأخبار", "Soir", "Texte simple !"), list.map { it.title })
        org.junit.Assert.assertEquals("Direct", list[0].description)
        org.junit.Assert.assertEquals(100_000L, list[0].startMs)
        org.junit.Assert.assertTrue(XtreamParser.parseShortEpg(com.google.gson.stream.JsonReader(java.io.StringReader("[]"))).isEmpty())
    }

    private fun minutes(info: String) = XtreamParser.parseVodMeta(reader("""{"info":{$info}}"""))?.minutes

    @Test
    fun aLengthOfAFewMinutesIsNotBelieved() {
        assertEquals(92, minutes(""" "duration_secs":"92","duration":"01:32:00" """))
        assertNull(minutes(""" "duration_secs":"92" """))
        assertEquals(105, minutes(""" "duration_secs":6300 """))
    }
}
