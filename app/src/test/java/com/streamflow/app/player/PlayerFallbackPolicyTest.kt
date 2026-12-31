package com.streamflow.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerFallbackPolicyTest {

    @Test
    fun errorFallbackFiresOnlyWhenNoCandidateRemains() {
        assertTrue(
            PlayerFallbackPolicy.shouldFallbackOnError(
                autoFallbackAvailable = true,
                alreadyTriggered = false,
                errorMessage = "Unsupported stream",
                hasRemainingCandidates = false,
            ),
        )
        assertFalse(
            PlayerFallbackPolicy.shouldFallbackOnError(
                autoFallbackAvailable = true,
                alreadyTriggered = false,
                errorMessage = "Unsupported stream",
                hasRemainingCandidates = true,
            ),
        )
        assertFalse(
            PlayerFallbackPolicy.shouldFallbackOnError(
                autoFallbackAvailable = false,
                alreadyTriggered = false,
                errorMessage = "Unsupported stream",
                hasRemainingCandidates = false,
            ),
        )
        assertFalse(
            PlayerFallbackPolicy.shouldFallbackOnError(
                autoFallbackAvailable = true,
                alreadyTriggered = true,
                errorMessage = "Unsupported stream",
                hasRemainingCandidates = false,
            ),
        )
        assertFalse(
            PlayerFallbackPolicy.shouldFallbackOnError(
                autoFallbackAvailable = true,
                alreadyTriggered = false,
                errorMessage = null,
                hasRemainingCandidates = false,
            ),
        )
    }

    @Test
    fun noVideoWatchdogAccumulatesWhileAudioAdvancesAndFiresAfterGrace() {
        var elapsed = 0L
        var result = PlayerFallbackPolicy.NoVideoWatchdogResult(0L, false)
        repeat(8) {
            result = PlayerFallbackPolicy.advanceNoVideoWatchdog(
                autoFallbackAvailable = true,
                alreadyTriggered = false,
                errorMessage = null,
                isBuffering = false,
                isPlaying = true,
                hasRenderedVideoFrame = false,
                positionMs = 2_000L,
                hasAudioTrack = true,
                elapsedMs = elapsed,
            )
            elapsed = result.accumulatedMs
        }
        assertEquals(4_000L, elapsed)
        assertFalse(result.shouldFallback)

        result = PlayerFallbackPolicy.advanceNoVideoWatchdog(
            autoFallbackAvailable = true,
            alreadyTriggered = false,
            errorMessage = null,
            isBuffering = false,
            isPlaying = true,
            hasRenderedVideoFrame = false,
            positionMs = 2_000L,
            hasAudioTrack = true,
            elapsedMs = elapsed,
        )
        assertEquals(PlayerFallbackPolicy.NO_VIDEO_GRACE_MS, result.accumulatedMs)
        assertTrue(result.shouldFallback)
    }

    @Test
    fun noVideoWatchdogResetsOnFrameOrBufferingOrError() {
        assertReset(
            PlayerFallbackPolicy.advanceNoVideoWatchdog(
                autoFallbackAvailable = true,
                alreadyTriggered = false,
                errorMessage = null,
                isBuffering = false,
                isPlaying = true,
                hasRenderedVideoFrame = true,
                positionMs = 5_000L,
                hasAudioTrack = true,
                elapsedMs = 4_000L,
            ),
        )
        assertReset(
            PlayerFallbackPolicy.advanceNoVideoWatchdog(
                autoFallbackAvailable = true,
                alreadyTriggered = false,
                errorMessage = null,
                isBuffering = true,
                isPlaying = true,
                hasRenderedVideoFrame = false,
                positionMs = 5_000L,
                hasAudioTrack = true,
                elapsedMs = 4_000L,
            ),
        )
        assertReset(
            PlayerFallbackPolicy.advanceNoVideoWatchdog(
                autoFallbackAvailable = true,
                alreadyTriggered = false,
                errorMessage = "Decoder error",
                isBuffering = false,
                isPlaying = true,
                hasRenderedVideoFrame = false,
                positionMs = 5_000L,
                hasAudioTrack = true,
                elapsedMs = 4_000L,
            ),
        )
        assertReset(
            PlayerFallbackPolicy.advanceNoVideoWatchdog(
                autoFallbackAvailable = true,
                alreadyTriggered = false,
                errorMessage = null,
                isBuffering = false,
                isPlaying = true,
                hasRenderedVideoFrame = false,
                positionMs = 200L,
                hasAudioTrack = true,
                elapsedMs = 4_000L,
            ),
        )
        assertReset(
            PlayerFallbackPolicy.advanceNoVideoWatchdog(
                autoFallbackAvailable = true,
                alreadyTriggered = false,
                errorMessage = null,
                isBuffering = false,
                isPlaying = false,
                hasRenderedVideoFrame = false,
                positionMs = 5_000L,
                hasAudioTrack = true,
                elapsedMs = 4_000L,
            ),
        )
        assertReset(
            PlayerFallbackPolicy.advanceNoVideoWatchdog(
                autoFallbackAvailable = true,
                alreadyTriggered = true,
                errorMessage = null,
                isBuffering = false,
                isPlaying = true,
                hasRenderedVideoFrame = false,
                positionMs = 5_000L,
                hasAudioTrack = true,
                elapsedMs = 4_000L,
            ),
        )
    }

    private fun assertReset(result: PlayerFallbackPolicy.NoVideoWatchdogResult) {
        assertEquals(0L, result.accumulatedMs)
        assertFalse(result.shouldFallback)
    }
}
