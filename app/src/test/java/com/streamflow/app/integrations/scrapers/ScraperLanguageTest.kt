package com.streamflow.app.integrations.scrapers

import com.streamflow.app.playback.StreamScoring
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScraperLanguageTest {

    @Test
    fun subtitleLanguageDoesNotCountAsSecondAudioLanguage() {
        val info = ScraperLanguage.detect("Movie 2025 1080p Hindi English Subtitles")
        assertEquals(listOf("Hindi"), info.languages)
        assertFalse(StreamScoring.detectMultiAudio("Movie 2025 1080p Hindi English Subtitles"))
    }

    @Test
    fun subtitleOnlyLabelDoesNotInventAnAudioLanguage() {
        val info = ScraperLanguage.detect("Movie 2025 1080p English Subtitles")
        assertTrue(info.languages.isEmpty())
        assertEquals(AudioKind.SUB, info.kind)
        assertNull(ScraperLanguage.normalisedLabel("Movie 2025 1080p English Subtitles"))
    }

    @Test
    fun explicitDualAudioAndLanguagePairsStillDetect() {
        val dual = ScraperLanguage.detect("Movie 2025 1080p Dual Audio Hindi English")
        assertEquals(AudioKind.DUAL, dual.kind)
        assertEquals(listOf("Hindi", "English"), dual.languages)
        assertTrue(StreamScoring.detectMultiAudio("Movie 2025 1080p Dual Audio"))

        val pair = ScraperLanguage.detect("Movie 2025 Hindi + English")
        assertEquals(AudioKind.DUAL, pair.kind)
        assertTrue(StreamScoring.detectMultiAudio("Movie 2025 Hindi + English"))

        val multi = ScraperLanguage.detect("Show S01E01 Multi-Audio HLS")
        assertEquals(AudioKind.MULTI, multi.kind)
        assertTrue(StreamScoring.detectMultiAudio("Show S01E01 Multi-Audio HLS"))
    }

    @Test
    fun bareDualAndMultiWordsNoLongerTriggerMultiAudio() {
        assertFalse(StreamScoring.detectMultiAudio("Movie 1080p Multi Server"))
        assertFalse(StreamScoring.detectMultiAudio("Movie 1080p Dual"))
        assertFalse(StreamScoring.detectMultiAudio("Movie 1080p Dual Subs"))
        assertEquals(AudioKind.UNKNOWN, ScraperLanguage.detect("Movie 1080p Dual").kind)
        assertEquals(AudioKind.UNKNOWN, ScraperLanguage.detect("Movie 1080p Multi Server").kind)
    }

    @Test
    fun subtitleMarkersBeforeOrAfterLanguageAreExcluded() {
        assertEquals(emptyList<String>(), ScraperLanguage.detect("Movie 2025 Sub: English").languages)
        assertEquals(listOf("Hindi"), ScraperLanguage.detect("Movie 2025 Hindi Audio English Sub").languages)
        assertEquals(listOf("Hindi"), ScraperLanguage.detect("Movie.2025.1080p.Hindi.English.ESub").languages)
    }
}
