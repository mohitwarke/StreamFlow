package com.streamflow.app.data.repository

import com.streamflow.app.core.common.UrlValidationResult
import com.streamflow.app.core.common.UrlValidator
import com.streamflow.app.core.database.NativeSourceDao
import com.streamflow.app.core.database.NativeSourceEntity
import com.streamflow.app.core.database.WatchlistDao
import com.streamflow.app.core.database.toStreamContent
import com.streamflow.app.core.database.toWatchlistEntity
import com.streamflow.app.integrations.catalog.CatalogFeedType
import com.streamflow.app.integrations.catalog.CatalogMerger
import com.streamflow.app.integrations.catalog.CatalogProviderRegistry
import com.streamflow.app.integrations.catalog.VidSrcCatalogClient
import com.streamflow.app.integrations.core.ContentType
import com.streamflow.app.integrations.core.ImdbIdParser
import com.streamflow.app.integrations.core.StreamContent
import com.streamflow.app.integrations.imdb.ImdbCatalogRepository
import com.streamflow.app.integrations.imdb.ImdbCatalogSearchClient
import com.streamflow.app.integrations.providers.M3uPlaylistParser
import com.streamflow.app.integrations.providers.OpenCatalogSourceAdapter
import com.streamflow.app.integrations.providers.TmdbCatalogClient
import com.streamflow.app.integrations.providers.TmdbContentDetails
import com.streamflow.app.integrations.providers.TmdbEpisodeDetails
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

data class NativeSourceInfo(
    val id: String,
    val name: String,
    val playlistUrl: String,
)

data class NativeCatalogLoadResult(
    val items: List<StreamContent>,
    val errorMessage: String? = null,
)

interface NativeCatalogRepository {
    fun observeWatchlist(): Flow<List<StreamContent>>
    fun observeNativeSources(): Flow<List<NativeSourceInfo>>
    suspend fun loadCatalog(sources: List<NativeSourceInfo>, tmdbApiKey: String = ""): NativeCatalogLoadResult
    suspend fun searchTmdb(query: String, tmdbApiKey: String): List<StreamContent>
    suspend fun fetchTrailerUrl(tmdbApiKey: String, tmdbId: Int, contentType: ContentType): String?
    suspend fun fetchContentDetails(tmdbApiKey: String, content: StreamContent): TmdbContentDetails?
    suspend fun fetchSeasonEpisodes(tmdbApiKey: String, tmdbId: Int, seasonNumber: Int): List<TmdbEpisodeDetails>
    suspend fun toggleWatchlist(item: StreamContent, currentlyInWatchlist: Boolean)
    suspend fun addM3uSource(name: String, rawUrl: String): Result<NativeSourceInfo>
    suspend fun deleteNativeSource(id: String)
}

class LocalNativeCatalogRepository(
    private val watchlistDao: WatchlistDao,
    private val nativeSourceDao: NativeSourceDao,
    private val openAdapter: OpenCatalogSourceAdapter = OpenCatalogSourceAdapter(),
    private val clock: () -> Long = { System.currentTimeMillis() },
) : NativeCatalogRepository {

    @Volatile
    private var latestTmdbApiKey: String = ""

    private val vidSrcClient = VidSrcCatalogClient(
        tmdbApiKeyProvider = { latestTmdbApiKey },
    )
    private val catalogRegistry = CatalogProviderRegistry(listOf(vidSrcClient))
    private val imdbRepository = ImdbCatalogRepository(
        ImdbCatalogSearchClient(tmdbApiKeyProvider = { latestTmdbApiKey }),
    )

    override fun observeWatchlist(): Flow<List<StreamContent>> {
        return watchlistDao.observeAll().map { entities ->
            entities.map { it.toStreamContent() }
        }
    }

    override fun observeNativeSources(): Flow<List<NativeSourceInfo>> {
        return nativeSourceDao.observeAll().map { entities ->
            entities.map { NativeSourceInfo(it.id, it.name, it.playlistUrl) }
        }
    }

    override suspend fun loadCatalog(
        sources: List<NativeSourceInfo>,
        tmdbApiKey: String,
    ): NativeCatalogLoadResult {
        latestTmdbApiKey = tmdbApiKey.trim()
        val tmdbItems = mutableListOf<StreamContent>()
        var tmdbError: String? = null
        if (latestTmdbApiKey.isNotEmpty()) {
            val tmdbResult = TmdbCatalogClient.fetchDiscoverRows(latestTmdbApiKey)
            tmdbItems.addAll(tmdbResult.items)
            tmdbError = tmdbResult.errorMessage
        }

        // VidSrc feeds are fetched independently; failure does not block TMDB or Open Cinema.
        val vidSrcItems = runCatching {
            catalogRegistry.fetchAllFeeds(
                feeds = listOf(
                    CatalogFeedType.LATEST_MOVIES,
                    CatalogFeedType.RECENTLY_ADDED_MOVIES,
                    CatalogFeedType.LATEST_TV,
                    CatalogFeedType.LATEST_EPISODES,
                ),
                page = 1,
            )
        }.getOrDefault(emptyList())

        val imdbTop = runCatching { imdbRepository.getTopRated(page = 1).items }.getOrDefault(emptyList())
        val openItems = openAdapter.getMovies().getOrDefault(emptyList())
        val m3uItems = mutableListOf<StreamContent>()
        for (source in sources) {
            val playlistText = fetchM3uTextBounded(source.playlistUrl) ?: continue
            m3uItems.addAll(
                M3uPlaylistParser.parse(
                    rawContent = playlistText,
                    sourceId = source.id,
                    sourceName = source.name,
                ),
            )
        }

        val merged = CatalogMerger.mergeByCategory(
            tmdbItems,
            vidSrcItems,
            imdbTop,
            openItems,
            m3uItems,
        )
        return NativeCatalogLoadResult(items = merged, errorMessage = tmdbError)
    }

    override suspend fun searchTmdb(query: String, tmdbApiKey: String): List<StreamContent> {
        val cleanKey = tmdbApiKey.trim()
        latestTmdbApiKey = cleanKey
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) return emptyList()

        val results = mutableListOf<StreamContent>()
        val imdbId = ImdbIdParser.normalize(cleanQuery)
        if (imdbId != null) {
            imdbRepository.lookupByImdbId(imdbId)?.let { results.add(it) }
        }

        val numericId = cleanQuery.toIntOrNull()?.takeIf { it > 0 }
        if (numericId != null && cleanKey.isNotEmpty()) {
            TmdbCatalogClient.fetchMovieDetails(cleanKey, numericId)?.let { d ->
                results.add(
                    StreamContent(
                        id = "tmdb-movie-${d.tmdbId}",
                        title = d.title,
                        posterUrl = d.posterUrl,
                        backdropUrl = d.backdropUrl,
                        description = d.overview,
                        contentType = ContentType.MOVIE,
                        sourceId = "tmdb",
                        sourceName = "TMDB",
                        category = "TMDB Lookup",
                        releaseYear = d.releaseYear,
                        rating = d.voteAverage,
                        tmdbId = d.tmdbId,
                        imdbId = d.imdbId,
                        runtimeMinutes = d.runtimeMinutes,
                        genres = d.genres,
                    ),
                )
            }
        }

        if (cleanKey.isNotEmpty() && cleanQuery.length >= 2 && imdbId == null) {
            results.addAll(TmdbCatalogClient.searchMulti(cleanKey, cleanQuery))
        }
        return CatalogMerger.mergeByCategory(results)
    }

    override suspend fun fetchTrailerUrl(
        tmdbApiKey: String,
        tmdbId: Int,
        contentType: ContentType,
    ): String? {
        if (tmdbApiKey.isBlank()) return null
        return TmdbCatalogClient.fetchYoutubeTrailerUrl(tmdbApiKey, tmdbId, contentType)
    }

    override suspend fun fetchContentDetails(
        tmdbApiKey: String,
        content: StreamContent,
    ): TmdbContentDetails? {
        val cleanKey = tmdbApiKey.trim()
        if (cleanKey.isEmpty()) return null
        val tmdbId = content.tmdbId?.takeIf { it > 0 }
            ?: content.imdbId?.let { TmdbCatalogClient.findByImdbId(cleanKey, it)?.tmdbId }
            ?: return null
        return if (content.contentType == ContentType.SERIES || content.contentType == ContentType.EPISODE) {
            TmdbCatalogClient.fetchTvDetails(cleanKey, tmdbId)
        } else {
            TmdbCatalogClient.fetchMovieDetails(cleanKey, tmdbId)
        }
    }

    override suspend fun fetchSeasonEpisodes(
        tmdbApiKey: String,
        tmdbId: Int,
        seasonNumber: Int,
    ): List<TmdbEpisodeDetails> {
        if (tmdbApiKey.isBlank() || tmdbId <= 0) return emptyList()
        return TmdbCatalogClient.fetchTvSeasonEpisodes(tmdbApiKey, tmdbId, seasonNumber)
    }

    override suspend fun toggleWatchlist(item: StreamContent, currentlyInWatchlist: Boolean) {
        if (currentlyInWatchlist) {
            watchlistDao.deleteById(item.id)
        } else {
            watchlistDao.upsert(item.toWatchlistEntity(addedAt = clock()))
        }
    }

    override suspend fun addM3uSource(name: String, rawUrl: String): Result<NativeSourceInfo> {
        val validation = UrlValidator.validateAndNormalize(rawUrl)
        if (validation is UrlValidationResult.Invalid) {
            return Result.failure(IllegalArgumentException(validation.reason))
        }
        val normalizedUrl = (validation as UrlValidationResult.Valid).normalizedUrl
        val resolvedName = name.trim().ifEmpty { UrlValidator.extractDisplayHost(normalizedUrl) }
        val info = NativeSourceInfo(
            id = "m3u-${UUID.randomUUID()}",
            name = resolvedName,
            playlistUrl = normalizedUrl,
        )
        nativeSourceDao.upsert(
            NativeSourceEntity(
                id = info.id,
                name = info.name,
                playlistUrl = info.playlistUrl,
                addedAt = clock(),
            ),
        )
        return Result.success(info)
    }

    override suspend fun deleteNativeSource(id: String) {
        nativeSourceDao.deleteById(id)
    }

    private suspend fun fetchM3uTextBounded(urlString: String): String? = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8_000
                readTimeout = 10_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "StreamFlow/1.0")
            }
            if (connection.responseCode !in 200..299) return@withContext null

            val sb = StringBuilder()
            BufferedReader(InputStreamReader(connection.inputStream)).use { reader ->
                val buffer = CharArray(4096)
                var totalRead = 0
                while (totalRead < MAX_PLAYLIST_CHARS) {
                    val count = reader.read(buffer)
                    if (count <= 0) break
                    val toAppend = minOf(count, MAX_PLAYLIST_CHARS - totalRead)
                    sb.append(buffer, 0, toAppend)
                    totalRead += toAppend
                }
            }
            sb.toString()
        } catch (_: Exception) {
            null
        } finally {
            connection?.disconnect()
        }
    }

    companion object {
        private const val MAX_PLAYLIST_CHARS = 750_000
    }
}
