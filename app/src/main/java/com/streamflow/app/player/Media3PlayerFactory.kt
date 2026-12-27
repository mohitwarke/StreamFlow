package com.streamflow.app.player

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.streamflow.app.browser.DetectedMediaStream
import com.streamflow.app.data.model.BrowserPreferences

/**
 * Shared Media3 ExoPlayer factory with bounded buffers tuned for 2 GB RAM Android TV devices
 * (Hisense A71F) and full HTTP header + sidecar subtitle forwarding.
 */
object Media3PlayerFactory {

    @OptIn(UnstableApi::class)
    fun create(
        context: Context,
        stream: DetectedMediaStream,
        preferences: BrowserPreferences,
        initialPositionMs: Long = 0L,
    ): ExoPlayer {
        val headers = mutableMapOf<String, String>()
        if (!stream.refererUrl.isNullOrBlank()) headers["Referer"] = stream.refererUrl
        if (!stream.originUrl.isNullOrBlank()) headers["Origin"] = stream.originUrl
        if (!stream.cookieHeader.isNullOrBlank()) headers["Cookie"] = stream.cookieHeader

        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(stream.userAgent)
            .setDefaultRequestProperties(headers)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                12_000,
                30_000,
                1_000,
                2_000,
            )
            .build()

        return ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(httpFactory))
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

                val subtitleConfigs = stream.subtitleTracks.map { sub ->
                    MediaItem.SubtitleConfiguration.Builder(Uri.parse(sub.url))
                        .setMimeType(sub.mimeType)
                        .setLanguage(sub.language)
                        .setLabel(sub.label)
                        .build()
                }
                val mediaItem = MediaItem.Builder()
                    .setUri(stream.url)
                    .setSubtitleConfigurations(subtitleConfigs)
                    .build()

                setMediaItem(mediaItem)
                if (initialPositionMs >= 10_000L) {
                    seekTo(initialPositionMs)
                }
                playWhenReady = true
                prepare()
            }
    }
}
