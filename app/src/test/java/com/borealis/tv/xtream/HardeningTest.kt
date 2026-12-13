package com.borealis.tv.xtream

import com.borealis.tv.model.Account
import com.borealis.tv.model.Channel
import com.borealis.tv.model.Kind
import com.borealis.tv.ui.login.LoginLogic
import com.google.gson.stream.JsonReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HardeningTest {
    private val client = XtreamClient()

    @Test fun `special characters in the login do not break the stream address`() {
        val a = Account(1, "x", "http://host:8080", "jean dupont")
        assertEquals("http://host:8080/movie/jean%20dupont/a%23b%3Fc%2Fd%25/7.mkv", client.streamUrl(a, "a#b?c/d%", Kind.MOVIE, 7, "mkv"))
        assertEquals("http://host:8080/live/u/p.-_~@!/7.ts", client.streamUrl(a.copy(user = "u"), "p.-_~@!", Kind.LIVE, 7, "ts"))
    }

    @Test fun `only web addresses are accepted as pictures`() {
        val json = """[{"stream_id":1,"stream_icon":"file:///data/x.png"},{"stream_id":2,"stream_icon":"https://a/b.png"}]"""
        val out = mutableListOf<Channel>()
        XtreamParser.parseChannels(JsonReader(json.reader())) { out += it }
        assertNull(out[0].logo)
        assertEquals("https://a/b.png", out[1].logo)
    }

    @Test fun `adding a list again reuses the account, so favourites stay`() {
        val a = Account(3, "x", "http://Host:8080", "me")
        assertEquals(a, LoginLogic.existing(listOf(a), "http://host:8080", "me"))
        assertNull(LoginLogic.existing(listOf(a), "http://host:8080", "other"))
        assertNull(LoginLogic.existing(listOf(a), "http://elsewhere:8080", "me"))
    }
}
