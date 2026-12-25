package com.streamflow.app.integrations.providers

import com.streamflow.app.integrations.core.ContentSourceAdapter
import com.streamflow.app.integrations.core.ContentType
import com.streamflow.app.integrations.core.PlaybackSource
import com.streamflow.app.integrations.core.SourceCapabilities
import com.streamflow.app.integrations.core.StreamContent

/**
 * Built-in Open Cinema & Adaptive HLS catalog (Creative Commons Blender Open Movies & open HLS streams)
 * so StreamFlow's native Discover, Details, Watchlist, and ExoPlayer UI work out of the box with zero WebView.
 */
class OpenCatalogSourceAdapter : ContentSourceAdapter {

    override val sourceId: String = "open-cinema"
    override val displayName: String = "Open Cinema"

    override val capabilities: SourceCapabilities = SourceCapabilities(
        supportsNativeCatalogue = true,
        supportsSearch = true,
        supportsSeriesEpisodes = false,
        supportsDirectNativePlayback = true,
        requiresWebViewFallback = false,
    )

    private val catalog: List<StreamContent> = listOf(
        StreamContent(
            id = "open-tears-of-steel",
            title = "Tears of Steel",
            posterUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/TearsOfSteel.jpg",
            description = "In an apocalyptic future Amsterdam, a group of warriors and scientists gather at the Oude Kerk to stage a desperate attempt to save the world from destructive robots. (Blender Foundation — Creative Commons)",
            contentType = ContentType.MOVIE,
            sourceId = sourceId,
            sourceName = displayName,
            category = "Open Cinema",
            releaseYear = 2012,
            streamUrl = "https://demo.unified-streaming.com/k8s/features/stable/video/tears-of-steel/tears-of-steel.ism/.m3u8",
        ),
        StreamContent(
            id = "open-angel-one",
            title = "Angel One (Multi-Audio & Subtitles)",
            posterUrl = "https://storage.googleapis.com/shaka-demo-assets/angel-one-hls/poster.jpg",
            description = "Multi-bitrate adaptive HLS stream with multiple audio languages and embedded subtitle tracks — ideal for testing Quality, Audio & Captions switching in Media3 ExoPlayer.",
            contentType = ContentType.MOVIE,
            sourceId = sourceId,
            sourceName = displayName,
            category = "Open Cinema",
            releaseYear = 2016,
            streamUrl = "https://storage.googleapis.com/shaka-demo-assets/angel-one-hls/hls.m3u8",
        ),
        StreamContent(
            id = "open-big-buck-bunny",
            title = "Big Buck Bunny",
            posterUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/BigBuckBunny.jpg",
            description = "A giant, gentle rabbit deals with three mischievous rodents who ruin his peaceful forest morning. Multi-bitrate adaptive HLS stream. (Blender Foundation — Creative Commons)",
            contentType = ContentType.MOVIE,
            sourceId = sourceId,
            sourceName = displayName,
            category = "Open Cinema",
            releaseYear = 2008,
            streamUrl = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8",
        ),
        StreamContent(
            id = "open-bipbop-16x9",
            title = "Apple 16:9 Adaptive HLS Demo",
            posterUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/ForBiggerEscapes.jpg",
            description = "Apple's official 16:9 multi-bitrate HLS stream with alternate audio and closed captions.",
            contentType = ContentType.LIVE_CHANNEL,
            sourceId = sourceId,
            sourceName = displayName,
            category = "Adaptive Test Streams",
            releaseYear = 2024,
            streamUrl = "https://devstreaming-cdn.apple.com/videos/streaming/examples/bipbop_16x9/bipbop_16x9_variant.m3u8",
        ),
        StreamContent(
            id = "open-apple-bipbop-hls",
            title = "Adaptive Multi-Quality & Captions Demo",
            posterUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/ForBiggerBlazes.jpg",
            description = "Apple's official multi-bitrate HLS test stream with multiple video resolutions, audio tracks, and closed captions — ideal for verifying native Quality, Audio & CC switching on your TV.",
            contentType = ContentType.LIVE_CHANNEL,
            sourceId = sourceId,
            sourceName = displayName,
            category = "Adaptive Test Streams",
            releaseYear = 2024,
            streamUrl = "https://devstreaming-cdn.apple.com/videos/streaming/examples/img_bipbop_adv_example_fmp4/master.m3u8",
        ),
    )

    override suspend fun getMovies(page: Int): Result<List<StreamContent>> {
        return Result.success(catalog)
    }

    override suspend fun search(query: String, page: Int): Result<List<StreamContent>> {
        val q = query.trim()
        if (q.isEmpty()) return Result.success(catalog)
        return Result.success(
            catalog.filter {
                it.title.contains(q, ignoreCase = true) ||
                    it.category.contains(q, ignoreCase = true) ||
                    (it.description?.contains(q, ignoreCase = true) == true)
            },
        )
    }

    override suspend fun getDetails(contentId: String): Result<StreamContent?> {
        return Result.success(catalog.find { it.id == contentId })
    }

    override suspend fun resolvePlayback(contentId: String): Result<PlaybackSource?> {
        val item = catalog.find { it.id == contentId } ?: return Result.success(null)
        val url = item.streamUrl ?: return Result.success(null)
        return Result.success(PlaybackSource(streamUrl = url, title = item.title))
    }
}
