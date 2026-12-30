package com.streamflow.app.player

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerTimelineTest {

    @Test
    fun computesProgressBufferedAndRemainingFractions() {
        val ui = computePlayerTimeline(
            positionMs = 30_000L,
            bufferedMs = 60_000L,
            durationMs = 120_000L,
            isScrubbing = false,
            scrubFraction = 0f,
        )
        assertEquals(30_000L, ui.displayedMs)
        assertEquals(0.25f, ui.sliderFraction, 0.0001f)
        assertEquals(0.5f, ui.bufferedFraction, 0.0001f)
        assertEquals(90_000L, ui.remainingMs)
    }

    @Test
    fun usesScrubFractionWhileScrubbingAndClampsBufferedTrack() {
        val ui = computePlayerTimeline(
            positionMs = 10_000L,
            bufferedMs = 20_000L,
            durationMs = 100_000L,
            isScrubbing = true,
            scrubFraction = 0.5f,
        )
        assertEquals(50_000L, ui.displayedMs)
        assertEquals(0.5f, ui.sliderFraction, 0.0001f)
        assertEquals(0.5f, ui.bufferedFraction, 0.0001f)
        assertEquals(50_000L, ui.remainingMs)
    }

    @Test
    fun clampsNegativeInputsAndHandlesUnknownDuration() {
        val noDuration = computePlayerTimeline(
            positionMs = -1_000L,
            bufferedMs = -5_000L,
            durationMs = 0L,
            isScrubbing = false,
            scrubFraction = 0.4f,
        )
        assertEquals(0L, noDuration.displayedMs)
        assertEquals(0f, noDuration.sliderFraction, 0.0001f)
        assertEquals(0f, noDuration.bufferedFraction, 0.0001f)
        assertEquals(0L, noDuration.remainingMs)

        val liveScrub = computePlayerTimeline(
            positionMs = 15_000L,
            bufferedMs = 0L,
            durationMs = 0L,
            isScrubbing = true,
            scrubFraction = 0.4f,
        )
        assertEquals(15_000L, liveScrub.displayedMs)
        assertEquals(0.4f, liveScrub.sliderFraction, 0.0001f)
    }

    @Test
    fun clampsPositionAndBufferPastDuration() {
        val ui = computePlayerTimeline(
            positionMs = 130_000L,
            bufferedMs = 200_000L,
            durationMs = 120_000L,
            isScrubbing = false,
            scrubFraction = 0f,
        )
        assertEquals(130_000L, ui.displayedMs)
        assertEquals(1f, ui.sliderFraction, 0.0001f)
        assertEquals(1f, ui.bufferedFraction, 0.0001f)
        assertEquals(0L, ui.remainingMs)
    }

    @Test
    fun accumulatesConsecutiveSeeksInSameDirectionWithinWindow() {
        assertEquals(20, accumulateSeekDeltaSeconds(previousDeltaSeconds = 10, newDeltaSeconds = 10, elapsedSinceLastSeekMs = 300L))
        assertEquals(30, accumulateSeekDeltaSeconds(previousDeltaSeconds = 20, newDeltaSeconds = 10, elapsedSinceLastSeekMs = 500L))
        assertEquals(-20, accumulateSeekDeltaSeconds(previousDeltaSeconds = -10, newDeltaSeconds = -10, elapsedSinceLastSeekMs = 200L))
        // Opposite direction resets cleanly.
        assertEquals(-10, accumulateSeekDeltaSeconds(previousDeltaSeconds = 20, newDeltaSeconds = -10, elapsedSinceLastSeekMs = 200L))
        // Expired window starts a fresh delta.
        assertEquals(10, accumulateSeekDeltaSeconds(previousDeltaSeconds = 30, newDeltaSeconds = 10, elapsedSinceLastSeekMs = 2_000L))
    }
}
