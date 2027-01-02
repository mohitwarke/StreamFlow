package com.streamflow.app.player

import android.content.Context
import android.os.Looper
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
import androidx.media3.exoplayer.ForwardingRenderer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.text.TextOutput
import com.streamflow.app.browser.DetectedMediaStream
import com.streamflow.app.data.model.BrowserPreferences
import com.streamflow.app.integrations.scrapers.ScraperLanguage
import java.util.concurrent.atomic.AtomicLong

/**
 * Shared Media3 ExoPlayer factory with bounded buffers tuned for 2 GB RAM Android TV devices
 * (Hisense A71F), host-scoped HTTP header forwarding, live subtitle sync offset, and ISO-normalized
 * sidecar subtitle selection.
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
        dynamicCrossOriginSubtitleUrls: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet(),
        subtitleOffsetUs: AtomicLong = AtomicLong(0L),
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
        // scoped away from cross-origin sidecar subtitle URLs — including dynamically loaded ones.
        stream.subtitleTracks
            .mapNotNull { it.url.trim().takeIf(String::isNotEmpty) }
            .filterNot { subUrl -> SubtitleMimeType.isSameOriginFamily(stream.url, subUrl) }
            .forEach { dynamicCrossOriginSubtitleUrls.add(normalizeSubtitleUrlKey(it)) }
        val cleanSubtitleHttpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(stream.userAgent)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
        val routedHttpFactory: DataSource.Factory = HostScopedSubtitleHttpDataSourceFactory(
            primaryFactory = httpFactory,
            cleanSubtitleFactory = cleanSubtitleHttpFactory,
            crossOriginSubtitleUrls = dynamicCrossOriginSubtitleUrls,
        )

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
        // Wrap TextRenderer with SubtitleOffsetRenderer for live zero-rebuffer subtitle sync.
        val renderersFactory = object : DefaultRenderersFactory(context) {
            override fun buildTextRenderers(
                context: Context,
                output: TextOutput,
                outputLooper: Looper,
                extensionRendererMode: Int,
                out: ArrayList<Renderer>,
            ) {
                val built = ArrayList<Renderer>()
                super.buildTextRenderers(context, output, outputLooper, extensionRendererMode, built)
                built.forEach { renderer ->
                    out.add(SubtitleOffsetRenderer(renderer) { subtitleOffsetUs.get() })
                }
            }
        }.setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)

        val preferredSubLang = preferences.preferredSubtitleLanguage.languageCode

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
                if (preferredSubLang == null) {
                    trackParamsBuilder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                } else {
                    trackParamsBuilder
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                        .setPreferredTextLanguage(preferredSubLang)
                }
                trackSelectionParameters = trackParamsBuilder.build()

                setMediaItem(
                    buildMediaItem(
                        stream = stream,
                        preferredSubtitleLanguageCode = preferredSubLang,
                    ),
                )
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
        preferredSubtitleLanguageCode: String? = null,
    ): MediaItem {
        val labelCounts = mutableMapOf<String, Int>()
        fun uniqueLabel(raw: String): String {
            val base = raw.trim().ifEmpty { "Subtitle" }
            val seen = (labelCounts[base] ?: 0) + 1
            labelCounts[base] = seen
            return if (seen == 1) base else "$base $seen"
        }

        val wantedIso = normalizeIsoLanguage(preferredSubtitleLanguageCode)
        var assignedDefault = false

        val remoteConfigs = stream.subtitleTracks
            .distinctBy { it.url.trim() }
            .filter { it.url.isNotBlank() }
            .sortedBy { if (it.label.contains("forced", ignoreCase = true)) 1 else 0 }
            .map { sub ->
                val resolvedMime = SubtitleMimeType.infer(sub.url, sub.mimeType)
                val normalizedLang = normalizeIsoLanguage(sub.language) ?: normalizeIsoLanguage(sub.label)
                val isForced = sub.label.contains("forced", ignoreCase = true)
                val isDefault = !assignedDefault && !isForced && wantedIso != null && normalizedLang == wantedIso
                if (isDefault) assignedDefault = true
                val builder = MediaItem.SubtitleConfiguration.Builder(sub.url.trim().toUri())
                    .setMimeType(resolvedMime)
                    .setLanguage(normalizedLang ?: sub.language?.trim()?.takeIf { it.isNotEmpty() })
                    .setLabel(uniqueLabel(sub.label))
                if (isDefault) {
                    builder.setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                }
                builder.build()
            }
        val localConfigs = localSubtitles.map { sub ->
            val resolvedMime = SubtitleMimeType.infer(sub.uri, sub.mimeType)
            val normalizedLang = normalizeIsoLanguage(sub.language) ?: "und"
            MediaItem.SubtitleConfiguration.Builder(sub.uri.toUri())
                .setMimeType(resolvedMime)
                .setLanguage(normalizedLang)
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

    internal fun normalizeSubtitleUrlKey(rawUrl: String): String =
        rawUrl.trim().substringBefore('#')

    private fun normalizeIsoLanguage(raw: String?): String? {
        val clean = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return ScraperLanguage.subtitleLanguageCode(clean)
            ?: clean.lowercase().takeIf { it.length in 2..3 && it.all(Char::isLetter) }
    }
}

/**
 * Live subtitle sync wrapper around Media3's TextRenderer.
 * Sign convention: positive offset (e.g. +500 ms) delays subtitles; negative (-500 ms) shows them earlier.
 */
@OptIn(UnstableApi::class)
private class SubtitleOffsetRenderer(
    delegate: Renderer,
    private val offsetUsProvider: () -> Long,
) : ForwardingRenderer(delegate) {
    override fun render(positionUs: Long, elapsedRealtimeUs: Long) {
        val shifted = (positionUs - offsetUsProvider()).coerceAtLeast(0L)
        super.render(shifted, elapsedRealtimeUs)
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
            val rawUrl = dataSpec.uri.toString().trim()
            val urlKey = Media3PlayerFactory.normalizeSubtitleUrlKey(rawUrl)
            val isKnownExternalSubHost = urlKey.contains(".strem.io/en/download/", ignoreCase = true) ||
                urlKey.contains("opensubtitles", ignoreCase = true) ||
                urlKey.contains("wyzie", ignoreCase = true)
            val chosenFactory = if (urlKey in crossOriginSubtitleUrls || isKnownExternalSubHost) {
                cleanSubtitleFactory
            } else {
                primaryFactory
            }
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
    val language: String? = null,
)
