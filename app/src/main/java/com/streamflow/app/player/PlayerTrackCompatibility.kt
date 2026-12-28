package com.streamflow.app.player

enum class TrackMediaKind {
    AUDIO,
    TEXT,
}

data class TrackFormatInfo(
    val kind: TrackMediaKind,
    val sampleMimeType: String?,
    val codecs: String?,
    val isSelected: Boolean,
    val isSupported: Boolean,
)

/**
 * Pure track inspection helpers used to warn about audio/subtitle formats that Media3 or the
 * device's hardware decoders may reject before playback fails (AC3/EAC3/DTS audio, ASS/SSA subs).
 */
object PlayerTrackCompatibility {

    private val ASS_MIME_HINTS = listOf(
        "text/x-ssa",
        "text/x-ass",
        "application/x-ssa",
        "application/x-ass",
        "application/ssa",
        "application/ass",
    )
    private val ASS_CODEC_REGEX = Regex("(^|[^a-z0-9])(ssa|ass)([^a-z0-9]|$)")

    fun detectLegacyAudioCodec(sampleMimeType: String?, codecs: String?): String? {
        val combined = listOfNotNull(sampleMimeType, codecs)
            .joinToString(" ")
            .lowercase()
        if (combined.isBlank()) return null
        return when {
            combined.contains("eac3") || combined.contains("eac-3") ||
                combined.contains("ec-3") || combined.contains("ec3") -> "EAC3"
            combined.contains("dts") -> if (combined.contains("hd")) "DTS-HD" else "DTS"
            combined.contains("true-hd") || combined.contains("truehd") || combined.contains("mlp") -> "Dolby TrueHD"
            combined.contains("ac3") || combined.contains("ac-3") -> "AC3"
            combined.contains("ac4") || combined.contains("ac-4") -> "AC4"
            else -> null
        }
    }

    fun isAssSubtitleFormat(sampleMimeType: String?, codecs: String?): Boolean {
        val mime = sampleMimeType?.lowercase().orEmpty()
        if (ASS_MIME_HINTS.any { mime.contains(it) }) return true
        return ASS_CODEC_REGEX.containsMatchIn(codecs?.lowercase().orEmpty())
    }

    fun buildCompatibilityNotice(
        tracks: List<TrackFormatInfo>,
        ffmpegAudioAvailable: Boolean = false,
    ): String? {
        val audio = tracks.filter { it.kind == TrackMediaKind.AUDIO }
        val subtitles = tracks.filter { it.kind == TrackMediaKind.TEXT }

        val selectedAudioCodec = audio.firstNotNullOfOrNull { track ->
            if (!track.isSelected) return@firstNotNullOfOrNull null
            if (ffmpegAudioAvailable && track.isSupported) return@firstNotNullOfOrNull null
            detectLegacyAudioCodec(track.sampleMimeType, track.codecs)
        }
        val fallbackAudioCodec = if (
            selectedAudioCodec == null &&
            audio.isNotEmpty() &&
            audio.none { it.isSupported }
        ) {
            audio.firstNotNullOfOrNull { detectLegacyAudioCodec(it.sampleMimeType, it.codecs) }
        } else {
            null
        }
        val audioCodec = selectedAudioCodec ?: fallbackAudioCodec
        val hasAssSubtitles = subtitles.any { track ->
            track.isSelected && isAssSubtitleFormat(track.sampleMimeType, track.codecs)
        }

        return when {
            audioCodec != null && hasAssSubtitles ->
                "This stream uses $audioCodec audio and ASS/SSA subtitles that may not play correctly with the built-in player. Use an external player like VLC for full support."
            audioCodec != null ->
                "$audioCodec audio may not play on this device's built-in decoder. Use an external player like VLC for full support."
            hasAssSubtitles ->
                "ASS/SSA subtitles may lose styling or fail in the built-in player. Use an external player like VLC for full subtitle support."
            else -> null
        }
    }
}
