package com.ipvio.stream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SubSearchTest {
    @Test fun titleLosesTagsAndKeepsTheYear() {
        val (name, year) = SubSearch.cleanTitle("Pris au piège - Caught Stealing (MULTI) FHD 2025")
        assertEquals("Pris au piège - Caught Stealing", name)
        assertEquals("2025", year)
    }

    @Test fun episodeSuffixIsDropped() {
        val (name, year) = SubSearch.cleanTitle("Cruel Summer (MULTI) FHD S1E4")
        assertEquals("Cruel Summer", name)
        assertEquals(null, year)
    }

    @Test fun onlyArabicAndFrenchAnswersAreKeptMostDownloadedFirst() {
        val json = """{"data":[
          {"attributes":{"language":"en","release":"x","download_count":999,"files":[{"file_id":1}]}},
          {"attributes":{"language":"fr","release":"Film.2025.WEB","download_count":42,"files":[{"file_id":7}]}},
          {"attributes":{"language":"ar","release":"Film.2025.BluRay","download_count":100,"files":[{"file_id":9}]}},
          {"attributes":{"language":"fr","release":"no-file","download_count":5,"files":[]}}
        ]}"""
        val hits = SubSearch.parseHits(json)
        assertEquals(listOf(9, 7), hits.map { it.fileId })
        assertEquals(listOf("ar", "fr"), hits.map { it.lang })
    }

    @Test fun brokenAnswerGivesNothing() {
        assertTrue(SubSearch.parseHits("not json").isEmpty())
        assertTrue(SubSearch.parseHits("{}").isEmpty())
    }

    @Test fun legacyArabicFileIsReadWithItsCodePage() {
        val bytes = "مرحبا".toByteArray(charset("windows-1256"))
        assertEquals("مرحبا", SubSearch.decode(bytes, "ar"))
    }

    @Test fun utf8FileKeepsItsAccentsAndLosesTheBom() {
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "À bientôt".toByteArray(Charsets.UTF_8)
        assertEquals("À bientôt", SubSearch.decode(bytes, "fr"))
    }

    @Test fun fileHashOfAnEmptyLookingFileIsItsSize() {
        val zeros = ByteArray(65536)
        assertEquals("%016x".format(200_000L), SubSearch.hashOf(zeros, zeros, 200_000L))
    }

    @Test fun fileHashAddsLittleEndianWordsOfBothEnds() {
        val first = ByteArray(65536).also { it[0] = 1 }          // the number 1
        val last = ByteArray(65536).also { it[8] = 2 }           // the number 2
        assertEquals("%016x".format(300_000L + 1 + 2), SubSearch.hashOf(first, last, 300_000L))
    }

    @Test fun exactMatchesComeFirstEvenWithFewerDownloads() {
        val json = """{"data":[
          {"attributes":{"language":"fr","release":"popular","download_count":900,"files":[{"file_id":1}]}},
          {"attributes":{"language":"fr","release":"exact","download_count":3,"moviehash_match":true,"files":[{"file_id":2}]}}
        ]}"""
        val hits = SubSearch.parseHits(json)
        assertEquals(listOf(2, 1), hits.map { it.fileId })
        assertTrue(hits[0].exact && !hits[1].exact)
    }
}
