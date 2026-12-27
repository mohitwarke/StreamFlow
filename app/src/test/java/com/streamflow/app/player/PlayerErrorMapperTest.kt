package com.streamflow.app.player

import androidx.media3.common.PlaybackException
import com.streamflow.app.playback.PlaybackDecisionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerErrorMapperTest {

    @Test
    fun mapsDrmUnsupportedAndNetworkErrors() {
        val drm = PlayerErrorMapper.mapErrorCode(PlaybackException.ERROR_CODE_DRM_LICENSE_ACQUISITION_FAILED, null)
        assertEquals(PlaybackDecisionState.PROTECTED_PLAYBACK_CONFIRMED, drm.decisionState)
        assertTrue(drm.shouldOfferWebFallback)

        val unsupported = PlayerErrorMapper.mapErrorCode(PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED, null)
        assertEquals(PlaybackDecisionState.UNSUPPORTED_FORMAT, unsupported.decisionState)
        assertTrue(unsupported.shouldOfferWebFallback)

        val network = PlayerErrorMapper.mapErrorCode(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT, "Timed out")
        assertEquals(PlaybackDecisionState.NATIVE_PLAYER_INIT_FAILED, network.decisionState)
        assertEquals("Timed out", network.userMessage)
    }
}
