package com.streamflow.app.player

import androidx.media3.common.PlaybackException
import com.streamflow.app.playback.PlaybackDecisionState

data class MappedPlayerError(
    val userMessage: String,
    val decisionState: PlaybackDecisionState,
    val shouldOfferWebFallback: Boolean,
)

object PlayerErrorMapper {

    fun map(error: PlaybackException): MappedPlayerError {
        return mapErrorCode(error.errorCode, error.localizedMessage)
    }

    internal fun mapErrorCode(errorCode: Int, rawMessage: String?): MappedPlayerError {
        return when (errorCode) {
            PlaybackException.ERROR_CODE_DRM_PROVISIONING_FAILED,
            PlaybackException.ERROR_CODE_DRM_LICENSE_ACQUISITION_FAILED,
            PlaybackException.ERROR_CODE_DRM_CONTENT_ERROR,
            PlaybackException.ERROR_CODE_DRM_DEVICE_REVOKED,
            PlaybackException.ERROR_CODE_DRM_DISALLOWED_OPERATION,
            PlaybackException.ERROR_CODE_DRM_SYSTEM_ERROR,
            PlaybackException.ERROR_CODE_DRM_UNSPECIFIED,
            -> MappedPlayerError(
                userMessage = "Protected DRM stream — switch to Web Player for playback.",
                decisionState = PlaybackDecisionState.PROTECTED_PLAYBACK_CONFIRMED,
                shouldOfferWebFallback = true,
            )

            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
            -> MappedPlayerError(
                userMessage = "Unsupported media format or codec on this device. Try Web Player or External Player.",
                decisionState = PlaybackDecisionState.UNSUPPORTED_FORMAT,
                shouldOfferWebFallback = true,
            )

            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
            -> MappedPlayerError(
                userMessage = rawMessage?.takeIf { it.isNotBlank() }
                    ?: "Stream network error — check connection or retry.",
                decisionState = PlaybackDecisionState.NATIVE_PLAYER_INIT_FAILED,
                shouldOfferWebFallback = true,
            )

            else -> MappedPlayerError(
                userMessage = rawMessage?.takeIf { it.isNotBlank() }
                    ?: "Unable to play this stream natively.",
                decisionState = PlaybackDecisionState.NATIVE_PLAYER_INIT_FAILED,
                shouldOfferWebFallback = true,
            )
        }
    }
}
