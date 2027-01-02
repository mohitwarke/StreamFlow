package com.streamflow.app.player

internal data class PlayerTimelineUi(
    val displayedMs: Long,
    val sliderFraction: Float,
    val bufferedFraction: Float,
    val remainingMs: Long,
)

/**
 * Pure timeline math for the native player scrubber so progress polling only recomposes
 * the small timeline composable and stays unit-testable on the JVM.
 */
internal fun computePlayerTimeline(
    positionMs: Long,
    bufferedMs: Long,
    durationMs: Long,
    isScrubbing: Boolean,
    scrubFraction: Float,
): PlayerTimelineUi {
    val safePosition = positionMs.coerceAtLeast(0L)
    val safeDuration = durationMs.coerceAtLeast(0L)
    val displayedMs = if (isScrubbing && safeDuration > 0L) {
        (scrubFraction * safeDuration).toLong()
    } else {
        safePosition
    }
    val sliderFraction = if (isScrubbing) {
        scrubFraction.coerceIn(0f, 1f)
    } else if (safeDuration > 0L) {
        (safePosition.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val bufferedFraction = if (safeDuration > 0L) {
        (bufferedMs.coerceAtLeast(0L).toFloat() / safeDuration.toFloat()).coerceIn(sliderFraction, 1f)
    } else {
        0f
    }
    val remainingMs = (safeDuration - displayedMs).coerceAtLeast(0L)
    return PlayerTimelineUi(
        displayedMs = displayedMs,
        sliderFraction = sliderFraction,
        bufferedFraction = bufferedFraction,
        remainingMs = remainingMs,
    )
}

internal enum class VerticalGestureSide {
    NONE,
    VOLUME,
    BRIGHTNESS,
}

/**
 * Resolves a mobile player vertical swipe into Volume (left half), Brightness (right half),
 * or NONE when starting inside the top/bottom system-bar gesture edge zones.
 */
internal fun resolveVerticalGestureSide(
    touchX: Float,
    widthPx: Float,
    touchY: Float,
    heightPx: Float,
    edgeGuardFraction: Float = 0.10f,
): VerticalGestureSide {
    if (widthPx <= 0f || heightPx <= 0f) return VerticalGestureSide.NONE
    val minY = heightPx * edgeGuardFraction
    val maxY = heightPx * (1f - edgeGuardFraction)
    if (touchY < minY || touchY > maxY) return VerticalGestureSide.NONE
    return if (touchX < widthPx / 2f) {
        VerticalGestureSide.VOLUME
    } else {
        VerticalGestureSide.BRIGHTNESS
    }
}

/** Maps a horizontal touch position along the scrub bar to a clamped [0f, 1f] fraction. */
internal fun computeScrubFraction(touchX: Float, widthPx: Float): Float {
    if (widthPx <= 0f) return 0f
    return (touchX / widthPx).coerceIn(0f, 1f)
}
