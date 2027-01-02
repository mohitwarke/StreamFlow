package com.streamflow.app.core.common

/**
 * Chooses a high-refresh display mode for phone UI only.
 *
 * TV stays on its native 60 Hz mode; phones with 90/120 Hz panels get the highest mode up to
 * 120 Hz, which also divides cleanly into 24/30/60 fps video cadence. Battery saver is respected.
 */
object UiRefreshRatePolicy {
    const val MAX_UI_REFRESH_RATE = 120f

    fun chooseUiRefreshRate(
        supportedRates: List<Float>,
        isTv: Boolean,
        powerSaveMode: Boolean,
    ): Float? {
        if (isTv || powerSaveMode) return null
        return supportedRates
            .filter { it > 60.5f && it <= MAX_UI_REFRESH_RATE + 0.01f }
            .maxOrNull()
    }
}
