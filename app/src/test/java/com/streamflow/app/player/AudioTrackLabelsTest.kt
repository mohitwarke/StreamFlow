package com.streamflow.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioTrackLabelsTest {

    @Test
    fun prefersExplicitMediaLabel() {
        assertEquals("Hindi Stereo", AudioTrackLabels.display("Hindi Stereo", "hin", 1))
    }

    @Test
    fun mapsIso639CodesToReadableNames() {
        assertEquals("Hindi", AudioTrackLabels.display(null, "hin", 1))
        assertEquals("English", AudioTrackLabels.display(null, "eng", 2))
        assertEquals("Portuguese", AudioTrackLabels.display(null, "pt-BR", 3))
        assertEquals("Japanese", AudioTrackLabels.display(null, "ja", 4))
    }

    @Test
    fun matchesSavedRawLanguageCodeAgainstReadableLabel() {
        assertTrue(AudioTrackLabels.matchesPreference("HIN", "Hindi"))
        assertTrue(AudioTrackLabels.matchesPreference("English Stereo", "English Stereo"))
        assertFalse(AudioTrackLabels.matchesPreference("ENG", "Hindi"))
    }

    @Test
    fun fallsBackToNumberedAudioForUnknownOrMissingLanguage() {
        assertEquals("Audio 1", AudioTrackLabels.display(null, null, 1))
        assertEquals("Audio 2", AudioTrackLabels.display("", "und", 2))
        assertEquals("XYZ", AudioTrackLabels.display(null, "xyz", 3))
    }
}
