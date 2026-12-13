package com.ipvio.stream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The parts TN TV changed or generated around the ported player. */
class PlayerPortTest {
    private val fr = I18nCore.CODES.indexOf("fr")

    @Test fun liveAddressHasOneOtherForm() {
        assertEquals("http://h/live/u/p/1.m3u8", otherLiveForm("http://h/live/u/p/1.ts"))
        assertEquals("http://h/live/u/p/1.ts", otherLiveForm("http://h/live/u/p/1.m3u8"))
        assertNull(otherLiveForm("http://h/movie/u/p/1.mp4"))
    }

    @Test fun playerTextsAreFrench() {
        I18nCore.load(DictTn)
        assertEquals("Audio et sous-titres", I18nCore.translate("Audio & Untertitel", fr))
        assertEquals("Saison 3", I18nCore.translate("Staffel 3", fr))
        assertEquals("Gauche : liste des chaînes  ·  Haut et Bas changent de chaîne", I18nCore.translate("Links: Senderliste  ·  Hoch und Runter wechseln den Sender", fr))
    }

    @org.junit.Test fun holdingAnArrowStartsGentlyThenSpeedsUpToALimit() {
        val film = 7_200_000L
        org.junit.Assert.assertEquals(30_000L, ScrubGlide.speed(0L, film))
        org.junit.Assert.assertTrue(ScrubGlide.speed(2_000L, film) > ScrubGlide.speed(1_000L, film))
        org.junit.Assert.assertEquals(film / 12, ScrubGlide.speed(60_000L, film))
    }

    @org.junit.Test fun aRefusedStreamIsNotedWithoutAddressUserOrPassword() {
        val line = StreamHttp.note(400, listOf("movie", "jean", "secret", "42.mkv"), listOf("vod", "token123", "Mon film.mkv"), "bytes=100-", "other host", "Bad Request", "nginx")
        org.junit.Assert.assertTrue(line.startsWith("HTTP 400 Bad Request | movie .mkv -> .mkv | other host | range=bytes=100- | unusual characters=true"))
        listOf("jean", "secret", "token123", "Mon film", "42").forEach { org.junit.Assert.assertFalse(line.contains(it)) }
    }

    @org.junit.Test fun aRefusedTitleIsNotAskedAgain() {
        listOf(400, 403, 406, 551).forEach { org.junit.Assert.assertTrue(isPermanentHttp(it)) }
        listOf(0, 408, 429, 500, 502).forEach { org.junit.Assert.assertFalse(isPermanentHttp(it)) }
    }

    @org.junit.Test fun liveKeepsTheScreenOnWhileReconnectingAndLetsGoOnlyWhenGivenUp() {
        // an error or an end sent by the server, being reconnected: still on
        org.junit.Assert.assertTrue(liveMustStayOn(playWhenReady = true, gaveUp = false, foreground = true))
        // paused by the user: the picture stays
        org.junit.Assert.assertTrue(liveMustStayOn(playWhenReady = false, gaveUp = false, foreground = true))
        org.junit.Assert.assertFalse(liveMustStayOn(playWhenReady = true, gaveUp = true, foreground = true))
        org.junit.Assert.assertFalse(liveMustStayOn(playWhenReady = true, gaveUp = false, foreground = false))
        org.junit.Assert.assertFalse(liveMustStayOn(playWhenReady = false, gaveUp = false, foreground = true, sleepExpired = true))
    }
}
