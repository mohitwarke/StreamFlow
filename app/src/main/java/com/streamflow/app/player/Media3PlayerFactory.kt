package com.streamflow.app.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.streamflow.app.browser.DetectedMediaStream
import com.streamflow.app.data.model.BrowserPreferences

/**
 * Shared Media3 ExoPlayer factory with bounded buffers tuned for 2 GB RAM Android TV devices
 * (Hisense A71F) and full HTTP header + sidecar subtitle forwarding.
 */
object Media3PlayerFactory {

    /**
     * Checks at runtime whether the Jellyfin Media3 FFmpeg audio extension class and its native
     * library (`libffmpegJNI.so`) are actually loaded and available on this device.
     */
    val isFfmpegAudioAvailable: Boolean by lazy {
        runCatching {
            Class.forName("androidx.media3.decoder.ffmpeg.FfmpegAudioRenderer")
            val libraryClass = Class.forName("androidx.media3.decoder.ffmpeg.FfmpegLibrary")
            val isAvailable = libraryClass.getMethod("isAvailable")
            (isAvailable.invoke(null) as? Boolean) == true
        }.getOrDefault(false)
    }

    @OptIn(UnstableApi::class)
    fun create(
        context: Context,
        stream: DetectedMediaStream,
        preferences: BrowserPreferences,
        initialPositionMs: Long = 0L,
    ): ExoPlayer {
        val headers = mutableMapOf<String, String>()
        stream.extraHeaders.forEach { (key, value) -> if (key.isNotBlank() && value.isNotBlank()) headers[key] = value }
        if (!stream.refererUrl.isNullOrBlank()) headers["Referer"] = stream.refererUrl
        if (!stream.originUrl.isNullOrBlank()) headers["Origin"] = stream.originUrl
        if (!stream.cookieHeader.isNullOrBlank()) headers["Cookie"] = stream.cookieHeader

        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(stream.userAgent)
            .setDefaultRequestProperties(headers)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)

        // Many external subtitle CDNs (OpenSubtitles, Wyzie, etc.) reject requests carrying a
        // foreign video CDN's Referer/Origin/Cookie headers with 403. Keep video headers strictly
        // scoped away from cross-origin sidecar subtitle URLs.
        val crossOriginSubtitleUrls = stream.subtitleTracks
            .mapNotNull { it.url.trim().takeIf(String::isNotEmpty) }
            .filterNot { subUrl -> SubtitleMimeType.isSameOriginFamily(stream.url, subUrl) }
            .toSet()
        val cleanSubtitleHttpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(stream.userAgent)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
        val routedHttpFactory: DataSource.Factory = if (crossOriginSubtitleUrls.isEmpty()) {
            httpFactory
        } else {
            HostScopedSubtitleHttpDataSourceFactory(
                primaryFactory = httpFactory,
                cleanSubtitleFactory = cleanSubtitleHttpFactory,
                crossOriginSubtitleUrls = crossOriginSubtitleUrls,
            )
        }

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                12_000,
                30_000,
                1_000,
                2_000,
            )
            .build()

        // Prefer device hardware decoders; fall back to bundled FFmpeg audio extension
        // for AC3/EAC3/DTS/TrueHD/FLAC/Opus/Vorbis/ALAC when hardware cannot decode them.
        val renderersFactory = DefaultRenderersFactory(context)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)

        return ExoPlayer.Builder(context, renderersFactory)
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(DefaultDataSource.Factory(context, routedHttpFactory)),
            )
            .setLoadControl(loadControl)
            .build()
            .apply {
                val trackParamsBuilder = trackSelectionParameters.buildUpon()
                preferences.defaultVideoQuality.maxHeight?.let { maxHeight ->
                    trackParamsBuilder.setMaxVideoSize(Int.MAX_VALUE, maxHeight)
                }
                preferences.preferredAudioLanguage.languageCode?.let { lang ->
                    trackParamsBuilder.setPreferredAudioLanguage(lang)
                }
                val subLang = preferences.preferredSubtitleLanguage.languageCode
                if (subLang == null) {
                    trackParamsBuilder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                } else {
                    trackParamsBuilder
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                        .setPreferredTextLanguage(subLang)
                }
                trackSelectionParameters = trackParamsBuilder.build()

                setMediaItem(buildMediaItem(stream))
                if (initialPositionMs >= 10_000L) {
                    seekTo(initialPositionMs)
                }
                playWhenReady = true
                prepare()
            }
    }

    @OptIn(UnstableApi::class)
    fun buildMediaItem(
        stream: DetectedMediaStream,
        localSubtitles: List<LocalSubtitleConfig> = emptyList(),
    ): MediaItem {
        val labelCounts = mutableMapOf<String, Int>()
        fun uniqueLabel(raw: String): String {
            val base = raw.trim().ifEmpty { "Subtitle" }
            val seen = (labelCounts[base] ?: 0) + 1
            labelCounts[base] = seen
            return if (seen == 1) base else "$base $seen"
        }

        val remoteConfigs = stream.subtitleTracks
            .distinctBy { it.url.trim() }
            .filter { it.url.isNotBlank() }
            .map { sub ->
                val resolvedMime = SubtitleMimeType.infer(sub.url, sub.mimeType)
                MediaItem.SubtitleConfiguration.Builder(sub.url.trim().toUri())
                    .setMimeType(resolvedMime)
                    .setLanguage(sub.language?.trim()?.takeIf { it.isNotEmpty() })
                    .setLabel(uniqueLabel(sub.label))
                    .build()
            }
        val localConfigs = localSubtitles.map { sub ->
            val resolvedMime = SubtitleMimeType.infer(sub.label, sub.mimeType)
            MediaItem.SubtitleConfiguration.Builder(sub.uri.toUri())
                .setMimeType(resolvedMime)
                .setLanguage("und")
                .setLabel(uniqueLabel(sub.label))
                .build()
        }
        val mediaItemBuilder = MediaItem.Builder()
            .setUri(stream.url)
            .setSubtitleConfigurations(remoteConfigs + localConfigs)
        Media3MimeTypes.resolveForMedia3(stream.url, stream.mimeType)?.let { mime ->
            mediaItemBuilder.setMimeType(mime)
        }
        return mediaItemBuilder.build()
    }
}

@OptIn(UnstableApi::class)
private class HostScopedSubtitleHttpDataSourceFactory(
    private val primaryFactory: DataSource.Factory,
    private val cleanSubtitleFactory: DataSource.Factory,
    private val crossOriginSubtitleUrls: Set<String>,
) : DataSource.Factory {
    override fun createDataSource(): DataSource = RoutedDataSource(
        primaryFactory = primaryFactory,
        cleanSubtitleFactory = cleanSubtitleFactory,
        crossOriginSubtitleUrls = crossOriginSubtitleUrls,
    )

    private class RoutedDataSource(
        private val primaryFactory: DataSource.Factory,
        private val cleanSubtitleFactory: DataSource.Factory,
        private val crossOriginSubtitleUrls: Set<String>,
    ) : DataSource {
        private val listeners = mutableListOf<TransferListener>()
        private var delegate: DataSource? = null

        override fun addTransferListener(transferListener: TransferListener) {
            listeners.add(transferListener)
            delegate?.addTransferListener(transferListener)
        }

        override fun open(dataSpec: DataSpec): Long {
            val url = dataSpec.uri.toString().trim()
            val chosenFactory = if (url in crossOriginSubtitleUrls) cleanSubtitleFactory else primaryFactory
            val source = chosenFactory.createDataSource()
            listeners.forEach { source.addTransferListener(it) }
            delegate = source
            return source.open(dataSpec)
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
            delegate?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT

        override fun getUri() = delegate?.uri

        override fun getResponseHeaders(): Map<String, List<String>> =
            delegate?.responseHeaders ?: emptyMap()

        override fun close() {
            try {
                delegate?.close()
            } finally {
                delegate = null
            }
        }
    }
}

data class LocalSubtitleConfig(
    val uri: String,
    val mimeType: String,
    val label: String,
)
