package com.streamflow.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerTrackCompatibilityTest {

    @Test
    fun detectsLegacySurroundAudioCodecs() {
        assertEquals("AC3", PlayerTrackCompatibility.detectLegacyAudioCodec("audio/ac3", null))
        assertEquals("AC3", PlayerTrackCompatibility.detectLegacyAudioCodec(null, "ac-3"))
        assertEquals("EAC3", PlayerTrackCompatibility.detectLegacyAudioCodec("audio/eac3", null))
        assertEquals("EAC3", PlayerTrackCompatibility.detectLegacyAudioCodec("audio/eac3-joc", "ec-3"))
        assertEquals("DTS", PlayerTrackCompatibility.detectLegacyAudioCodec("audio/vnd.dts", null))
        assertEquals("DTS-HD", PlayerTrackCompatibility.detectLegacyAudioCodec("audio/vnd.dts.hd", null))
        assertEquals("Dolby TrueHD", PlayerTrackCompatibility.detectLegacyAudioCodec("audio/true-hd", null))
        assertNull(PlayerTrackCompatibility.detectLegacyAudioCodec("audio/mp4a-latm", "mp4a.40.2"))
    }

    @Test
    fun detectsAssAndSsaSubtitleFormatsOnly() {
        assertTrue(PlayerTrackCompatibility.isAssSubtitleFormat("text/x-ssa", null))
        assertTrue(PlayerTrackCompatibility.isAssSubtitleFormat("text/x-ass", null))
        assertTrue(PlayerTrackCompatibility.isAssSubtitleFormat(null, "ass"))
        assertFalse(PlayerTrackCompatibility.isAssSubtitleFormat("application/x-subrip", "srt"))
        assertFalse(PlayerTrackCompatibility.isAssSubtitleFormat("text/vtt", "vtt"))
    }

    @Test
    fun buildsNoticeForSelectedLegacyAudioOrAssSubtitles() {
        val legacyAudioNotice = PlayerTrackCompatibility.buildCompatibilityNotice(
            listOf(
                TrackFormatInfo(
                    kind = TrackMediaKind.AUDIO,
                    sampleMimeType = "audio/eac3",
                    codecs = "ec-3",
                    isSelected = true,
                    isSupported = false,
                ),
            ),
        )
        assertTrue(legacyAudioNotice?.contains("EAC3") == true)

        val assNotice = PlayerTrackCompatibility.buildCompatibilityNotice(
            listOf(
                TrackFormatInfo(
                    kind = TrackMediaKind.TEXT,
                    sampleMimeType = "text/x-ssa",
                    codecs = "ssa",
                    isSelected = true,
                    isSupported = true,
                ),
            ),
        )
        assertTrue(assNotice?.contains("ASS/SSA") == true)

        val safeTrackNotice = PlayerTrackCompatibility.buildCompatibilityNotice(
            listOf(
                TrackFormatInfo(
                    kind = TrackMediaKind.AUDIO,
                    sampleMimeType = "audio/ac3",
                    codecs = "ac-3",
                    isSelected = false,
                    isSupported = true,
                ),
                TrackFormatInfo(
                    kind = TrackMediaKind.AUDIO,
                    sampleMimeType = "audio/mp4a-latm",
                    codecs = "mp4a.40.2",
                    isSelected = true,
                    isSupported = true,
                ),
                TrackFormatInfo(
                    kind = TrackMediaKind.TEXT,
                    sampleMimeType = "text/x-ssa",
                    codecs = "ssa",
                    isSelected = false,
                    isSupported = true,
                ),
            ),
        )
        assertNull(safeTrackNotice)
    }

    @Test
    fun warnsWhenOnlyUnsupportedLegacyAudioExists() {
        val notice = PlayerTrackCompatibility.buildCompatibilityNotice(
            listOf(
                TrackFormatInfo(
                    kind = TrackMediaKind.AUDIO,
                    sampleMimeType = "audio/vnd.dts",
                    codecs = "dts",
                    isSelected = false,
                    isSupported = false,
                ),
            ),
        )
        assertTrue(notice?.contains("DTS") == true)
    }

    @Test
    fun suppressesLegacyAudioWarningWhenFfmpegAudioSupportsTrack() {
        val supportedByFfmpeg = PlayerTrackCompatibility.buildCompatibilityNotice(
            tracks = listOf(
                TrackFormatInfo(
                    kind = TrackMediaKind.AUDIO,
                    sampleMimeType = "audio/eac3",
                    codecs = "ec-3",
                    isSelected = true,
                    isSupported = true,
                ),
            ),
            ffmpegAudioAvailable = true,
        )
        assertNull(supportedByFfmpeg)

        val stillWarnsWhenUnsupported = PlayerTrackCompatibility.buildCompatibilityNotice(
            tracks = listOf(
                TrackFormatInfo(
                    kind = TrackMediaKind.AUDIO,
                    sampleMimeType = "audio/eac3",
                    codecs = "ec-3",
                    isSelected = true,
                    isSupported = false,
                ),
            ),
            ffmpegAudioAvailable = true,
        )
        assertTrue(stillWarnsWhenUnsupported?.contains("EAC3") == true)

        val stillWarnsForAssSubtitles = PlayerTrackCompatibility.buildCompatibilityNotice(
            tracks = listOf(
                TrackFormatInfo(
                    kind = TrackMediaKind.AUDIO,
                    sampleMimeType = "audio/ac3",
                    codecs = "ac-3",
                    isSelected = true,
                    isSupported = true,
                ),
                TrackFormatInfo(
                    kind = TrackMediaKind.TEXT,
                    sampleMimeType = "text/x-ssa",
                    codecs = "ssa",
                    isSelected = true,
                    isSupported = true,
                ),
            ),
            ffmpegAudioAvailable = true,
        )
        assertTrue(stillWarnsForAssSubtitles?.contains("ASS/SSA") == true)
    }
}
