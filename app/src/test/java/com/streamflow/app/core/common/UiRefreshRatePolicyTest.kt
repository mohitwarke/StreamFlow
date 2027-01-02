package com.streamflow.app.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UiRefreshRatePolicyTest {

    @Test
    fun phonePicksHighestSupportedHighRefreshModeUpTo120() {
        assertEquals(
            120f,
            UiRefreshRatePolicy.chooseUiRefreshRate(
                supportedRates = listOf(48f, 60f, 90f, 120f, 144f, 165f),
                isTv = false,
                powerSaveMode = false,
            ),
        )
        assertEquals(
            90f,
            UiRefreshRatePolicy.chooseUiRefreshRate(
                supportedRates = listOf(60f, 90f),
                isTv = false,
                powerSaveMode = false,
            ),
        )
    }

    @Test
    fun sixtyHertzOnlyPhoneDoesNotForceAChange() {
        assertNull(
            UiRefreshRatePolicy.chooseUiRefreshRate(
                supportedRates = listOf(60f),
                isTv = false,
                powerSaveMode = false,
            ),
        )
    }

    @Test
    fun tvAndBatterySaverKeepDefaultRefreshRate() {
        assertNull(
            UiRefreshRatePolicy.chooseUiRefreshRate(
                supportedRates = listOf(60f, 120f),
                isTv = true,
                powerSaveMode = false,
            ),
        )
        assertNull(
            UiRefreshRatePolicy.chooseUiRefreshRate(
                supportedRates = listOf(60f, 120f),
                isTv = false,
                powerSaveMode = true,
            ),
        )
    }
}
