package com.streamflow.app.player

/**
 * Pure decision logic for automatically returning to the in-app web player when a native
 * playback session launched from the browser cannot play a stream.
 *
 * All functions are intentionally free of Android dependencies so they can be unit tested.
 */
object PlayerFallbackPolicy {

    /** Audio-only playback (or a black video surface) must persist this long before falling back. */
    const val NO_VIDEO_GRACE_MS = 4_500L

    /** Watchdog polling interval used by the native player screen. */
    const val WATCHDOG_TICK_MS = 500L

    /** Small grace period after a hard error so late-arriving backup candidates can still fail over. */
    const val ERROR_GRACE_MS = 900L

    /** Position threshold that proves the audio track is actually advancing. */
    const val MIN_ADVANCING_POSITION_MS = 1_000L

    data class NoVideoWatchdogResult(
        val accumulatedMs: Long,
        val shouldFallback: Boolean,
    )

    /**
     * Whether a hard player error should trigger an automatic web-player fallback.
     * Only fires when a fallback is wired, nothing has been triggered yet, an error is present,
     * and no backup candidate remains to fail over to.
     */
    fun shouldFallbackOnError(
        autoFallbackAvailable: Boolean,
        alreadyTriggered: Boolean,
        errorMessage: String?,
        hasRemainingCandidates: Boolean,
    ): Boolean = autoFallbackAvailable &&
        !alreadyTriggered &&
        !errorMessage.isNullOrBlank() &&
        !hasRemainingCandidates

    /**
     * Advances the "audio is playing but no video frame rendered" watchdog.
     * Returns the updated accumulated playback time and whether a fallback should fire.
     */
    fun advanceNoVideoWatchdog(
        autoFallbackAvailable: Boolean,
        alreadyTriggered: Boolean,
        errorMessage: String?,
        isBuffering: Boolean,
        isPlaying: Boolean,
        hasRenderedVideoFrame: Boolean,
        positionMs: Long,
        hasAudioTrack: Boolean,
        elapsedMs: Long,
        tickMs: Long = WATCHDOG_TICK_MS,
        graceMs: Long = NO_VIDEO_GRACE_MS,
    ): NoVideoWatchdogResult {
        if (!autoFallbackAvailable || alreadyTriggered) {
            return NoVideoWatchdogResult(accumulatedMs = 0L, shouldFallback = false)
        }
        if (!errorMessage.isNullOrBlank() || hasRenderedVideoFrame) {
            return NoVideoWatchdogResult(accumulatedMs = 0L, shouldFallback = false)
        }
        val audioAdvancing = !isBuffering &&
            isPlaying &&
            hasAudioTrack &&
            positionMs >= MIN_ADVANCING_POSITION_MS
        if (!audioAdvancing) {
            return NoVideoWatchdogResult(accumulatedMs = 0L, shouldFallback = false)
        }
        val nextElapsed = (elapsedMs + tickMs).coerceAtLeast(0L)
        return NoVideoWatchdogResult(
            accumulatedMs = nextElapsed,
            shouldFallback = nextElapsed >= graceMs,
        )
    }
}
