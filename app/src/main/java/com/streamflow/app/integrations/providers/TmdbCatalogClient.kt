package com.streamflow.app.integrations.providers

import androidx.compose.runtime.Immutable
import com.streamflow.app.integrations.core.ContentType
import com.streamflow.app.integrations.core.ImdbIdParser
import com.streamflow.app.integrations.core.StreamContent
import com.streamflow.app.integrations.scrapers.ScraperHttp
import java.io.IOException
import java.io.InputStreamReader
import java.net.URLEncoder
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject

data class TmdbFetchResult(
    val items: List<StreamContent>,
    val errorMessage: String? = null,
    val page: Int = 1,
    val totalPages: Int = 1,
) {
    val hasMore: Boolean get() = page < totalPages
}

data class TmdbExternalIds(
    val imdbId: String? = null,
    val tvdbId: Int? = null,
)

@Immutable
data class TmdbCastMember(
    val name: String,
    val character: String?,
)

@Immutable
data class TmdbSeasonSummary(
    val seasonNumber: Int,
    val name: String,
    val episodeCount: Int,
    val airDate: String?,
    val posterUrl: String?,
)

@Immutable
data class TmdbEpisodeDetails(
    val episodeNumber: Int,
    val seasonNumber: Int,
    val name: String,
    val overview: String?,
    val airDate: String?,
    val stillUrl: String?,
    val runtimeMinutes: Int?,
    val voteAverage: Double?,
)

@Immutable
data class TmdbDetailsArtwork(
    val heroPosterUrl: String? = null,
    val heroBackdropUrl: String? = null,
    val logoUrl: String? = null,
)

@Immutable
data class TmdbContentDetails(
    val tmdbId: Int,
    val imdbId: String?,
    val title: String,
    val contentType: ContentType,
    val overview: String?,
    val posterUrl: String?,
    val backdropUrl: String?,
    val releaseYear: Int?,
    val runtimeMinutes: Int?,
    val voteAverage: Double?,
    val genres: List<String>,
    val cast: List<TmdbCastMember>,
    val directorsOrCreators: List<String>,
    val seasons: List<TmdbSeasonSummary> = emptyList(),
    val trailerUrl: String? = null,
    val releaseDate: String? = null,
    val status: String? = null,
    val networks: List<String> = emptyList(),
    val originalLanguage: String? = null,
    val totalEpisodes: Int? = null,
    val heroPosterUrl: String? = null,
    val heroBackdropUrl: String? = null,
    val logoUrl: String? = null,
)

/**
 * Homepage/browse curation strength. Search lookups stay unfiltered so users can always find
 * a specific title by name; curated shelves aggressively drop low-signal catalogue noise.
 */
internal enum class TmdbCuration {
    NONE,
    BROWSE,
    HOME,
}

private val JunkCurationGenreIds = setOf(10763, 10764, 10766, 10767, 10770) // News, Reality, Soap, Talk, TV Movie

internal fun passesTmdbCuration(
    curation: TmdbCuration,
    contentType: ContentType,
    genreIds: Collection<Int>,
    voteCount: Int,
    voteAverage: Double,
    originalLanguage: String?,
    hasPoster: Boolean,
    isAdult: Boolean = false,
): Boolean {
    if (curation == TmdbCuration.NONE) return true
    if (isAdult || !hasPoster) return false
    if (genreIds.any { it in JunkCurationGenreIds }) return false
    val isTv = contentType == ContentType.SERIES || contentType == ContentType.EPISODE
    val minVotes: Int
    val minRating: Double
    when (curation) {
        TmdbCuration.HOME -> {
            minVotes = if (isTv) 25 else 30
            minRating = if (isTv) 5.8 else 5.4
        }
        TmdbCuration.BROWSE -> {
            minVotes = 15
            minRating = 4.8
        }
        TmdbCuration.NONE -> return true
    }
    val isNonEnglish = !originalLanguage.isNullOrBlank() &&
        !originalLanguage.equals("en", ignoreCase = true)
    val effectiveMinVotes = when {
        curation == TmdbCuration.HOME && isNonEnglish -> 50
        curation == TmdbCuration.BROWSE && isNonEnglish -> 25
        else -> minVotes
    }
    val effectiveMinRating = when {
        curation == TmdbCuration.HOME && isNonEnglish -> 5.8
        else -> minRating
    }
    return voteCount >= effectiveMinVotes && voteAverage >= effectiveMinRating
}

/**
 * Lightweight TMDB v3 metadata client using OkHttp (shared connection pool, cancellable async calls) + org.json.
 * Supports both TMDB v3 API keys and v4 Bearer Read Access Tokens.
 * Uses w500 posters, w780 stills and w1280 backdrops: sharp on 1080p TVs without upscaling blur,
 * while Coil's request sizing keeps decoded bitmaps bounded for 2 GB RAM devices.
 * API keys are supplied at runtime from local DataStore and never hardcoded in source control.
 */
object TmdbCatalogClient {

    private const val API_BASE = "https://api.themoviedb.org/3"
    private const val POSTER_BASE = "https://image.tmdb.org/t/p/w500"
    private const val HERO_POSTER_BASE = "https://image.tmdb.org/t/p/w780"
    private const val BACKDROP_BASE = "https://image.tmdb.org/t/p/w1280"
    private const val LOGO_BASE = "https://image.tmdb.org/t/p/w500"
    private const val METAHUB_LOGO_BASE = "https://images.metahub.space/logo/medium"
    private const val STILL_BASE = "https://image.tmdb.org/t/p/w780"

    /** Public Metahub CDN logo fallback (free PNGs covering movies, TV series, and anime). */
    fun metahubLogoUrl(imdbId: String?): String? {
        val normalized = ImdbIdParser.normalize(imdbId) ?: return null
        return "$METAHUB_LOGO_BASE/$normalized/img"
    }
    private const val MAX_ITEMS_PER_ROW = 20
    private const val JSON_CACHE_MAX_ENTRIES = 64
    private const val JSON_CACHE_TTL_MS = 2 * 60_000L
    private const val SEARCH_CACHE_MAX_ENTRIES = 32
    private const val MAX_JSON_CHARS = 2 * 1024 * 1024
    private const val ARTWORK_CACHE_MAX_ENTRIES = 192
    private val detailsArtworkCache = ConcurrentHashMap<String, TmdbDetailsArtwork>()
    @Volatile private var artworkCacheListener: ((String) -> Unit)? = null
    @Volatile private var artworkPersistDebounceMs: Long = 0L
    private val artworkPersistScheduled = java.util.concurrent.atomic.AtomicBoolean(false)
    private val artworkPersistExecutor by lazy {
        java.util.concurrent.Executors.newSingleThreadScheduledExecutor { runnable ->
            Thread(runnable, "streamflow-artwork-persist").apply { isDaemon = true }
        }
    }

    /** Attaches a lightweight persistence hook (e.g. SharedPreferences) for cold-start logo hits. */
    fun bindArtworkCachePersistence(
        initialJson: String?,
        debounceMs: Long = 0L,
        onSaveJson: (String) -> Unit,
    ) {
        artworkPersistDebounceMs = debounceMs.coerceAtLeast(0L)
        artworkCacheListener = onSaveJson
        if (initialJson.isNullOrBlank()) return
        runCatching {
            val root = JSONObject(initialJson)
            val keys = root.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val obj = root.optJSONObject(key) ?: continue
                if (detailsArtworkCache.size >= ARTWORK_CACHE_MAX_ENTRIES) break
                detailsArtworkCache.putIfAbsent(
                    key,
                    TmdbDetailsArtwork(
                        heroPosterUrl = obj.optString("p").takeIf { it.isNotBlank() && it != "null" },
                        heroBackdropUrl = obj.optString("b").takeIf { it.isNotBlank() && it != "null" },
                        logoUrl = obj.optString("l").takeIf { it.isNotBlank() && it != "null" },
                    ),
                )
            }
        }
    }

    internal fun exportArtworkCacheJson(): String {
        val root = JSONObject()
        detailsArtworkCache.entries.take(ARTWORK_CACHE_MAX_ENTRIES).forEach { (key, value) ->
            val obj = JSONObject()
            value.heroPosterUrl?.let { obj.put("p", it) }
            value.heroBackdropUrl?.let { obj.put("b", it) }
            value.logoUrl?.let { obj.put("l", it) }
            root.put(key, obj)
        }
        return root.toString()
    }

    private fun artworkCacheKey(tmdbId: Int, contentType: ContentType): String =
        if (contentType == ContentType.SERIES || contentType == ContentType.EPISODE) "tv:$tmdbId" else "movie:$tmdbId"

    /** Synchronous zero-I/O lookup so Hero and Details can apply preloaded logos/art on frame 1. */
    fun getCachedDetailsArtwork(content: StreamContent): TmdbDetailsArtwork? {
        val id = content.tmdbId?.takeIf { it > 0 } ?: return null
        return detailsArtworkCache[artworkCacheKey(id, content.contentType)]
    }

    fun getCachedDetailsArtwork(tmdbId: Int, contentType: ContentType): TmdbDetailsArtwork? {
        if (tmdbId <= 0) return null
        return detailsArtworkCache[artworkCacheKey(tmdbId, contentType)]
    }

    private fun putArtworkCache(tmdbId: Int, contentType: ContentType, artwork: TmdbDetailsArtwork) {
        if (tmdbId <= 0) return
        val key = artworkCacheKey(tmdbId, contentType)
        if (detailsArtworkCache.size >= ARTWORK_CACHE_MAX_ENTRIES && !detailsArtworkCache.containsKey(key)) {
            val iterator = detailsArtworkCache.keys.iterator()
            repeat((detailsArtworkCache.size - ARTWORK_CACHE_MAX_ENTRIES + 1).coerceAtLeast(1)) {
                if (iterator.hasNext()) {
                    iterator.next()
                    iterator.remove()
                }
            }
        }
        detailsArtworkCache[key] = artwork
        scheduleArtworkCachePersist()
    }

    private fun scheduleArtworkCachePersist() {
        val listener = artworkCacheListener ?: return
        val delayMs = artworkPersistDebounceMs
        if (delayMs <= 0L) {
            listener(exportArtworkCacheJson())
            return
        }
        if (!artworkPersistScheduled.compareAndSet(false, true)) return
        artworkPersistExecutor.schedule(
            {
                artworkPersistScheduled.set(false)
                val currentListener = artworkCacheListener ?: return@schedule
                runCatching { currentListener(exportArtworkCacheJson()) }
            },
            delayMs,
            java.util.concurrent.TimeUnit.MILLISECONDS,
        )
    }

    /**
     * Lightweight `/images` fetch for Discover Hero slides (much smaller than full `/movie`/`/tv` details).
     * Populates [detailsArtworkCache] so opening Details from Hero renders logo & clean art immediately.
     */
    suspend fun fetchDetailsArtwork(
        apiKey: String,
        tmdbId: Int,
        contentType: ContentType,
        fallbackPosterUrl: String? = null,
        fallbackBackdropUrl: String? = null,
        fallbackImdbId: String? = null,
    ): TmdbDetailsArtwork? {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty() || tmdbId <= 0) return null
        getCachedDetailsArtwork(tmdbId, contentType)?.let { cached ->
            if (!cached.logoUrl.isNullOrBlank()) return cached
            val metaLogo = metahubLogoUrl(fallbackImdbId)
            if (metaLogo != null) {
                val enriched = cached.copy(logoUrl = metaLogo)
                putArtworkCache(tmdbId, contentType, enriched)
                return enriched
            }
            return cached
        }
        val typeSegment = if (contentType == ContentType.SERIES || contentType == ContentType.EPISODE) "tv" else "movie"
        val (json, _) = getJson(
            "$API_BASE/$typeSegment/$tmdbId/images?include_image_language=en,null",
            cleanKey,
        )
        val raw = json ?: return null
        val artwork = parseOffMain {
            parseImagesResponseJson(
                rawJson = raw,
                fallbackPosterPath = fallbackPosterUrl?.substringAfterLast("/")?.takeIf { it.isNotBlank() }?.let { "/$it" },
                fallbackBackdropPath = fallbackBackdropUrl?.substringAfterLast("/")?.takeIf { it.isNotBlank() }?.let { "/$it" },
                fallbackImdbId = fallbackImdbId,
            )
        } ?: return null
        putArtworkCache(tmdbId, contentType, artwork)
        return artwork
    }

    internal fun parseImagesResponseJson(
        rawJson: String,
        fallbackPosterPath: String? = null,
        fallbackBackdropPath: String? = null,
        fallbackImdbId: String? = null,
    ): TmdbDetailsArtwork? {
        val images = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
        return parseImagesObject(images, fallbackPosterPath, fallbackBackdropPath, fallbackImdbId)
    }

    private val jsonClient: OkHttpClient by lazy {
        ScraperHttp.sharedBaseClient.newBuilder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .callTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    internal data class JsonFetchOutcome(
        val body: String?,
        val error: String?,
        val cancelled: Boolean = false,
    )

    private val jsonCache = BoundedTtlCache<String, String>(
        maxEntries = JSON_CACHE_MAX_ENTRIES,
        ttlMs = JSON_CACHE_TTL_MS,
    )
    private val searchCache = BoundedTtlCache<String, List<StreamContent>>(
        maxEntries = SEARCH_CACHE_MAX_ENTRIES,
        ttlMs = JSON_CACHE_TTL_MS,
    )
    private val inFlightJson = ConcurrentHashMap<String, CompletableDeferred<JsonFetchOutcome>>()

    private val movieGenreIdByCanonicalName: Map<String, Int> = mapOf(
        "Action" to 28,
        "Action & Adventure" to 28,
        "Adventure" to 12,
        "Animation" to 16,
        "Anime" to 16,
        "Comedy" to 35,
        "Crime" to 80,
        "Documentary" to 99,
        "Drama" to 18,
        "Family" to 10751,
        "Fantasy" to 14,
        "Horror" to 27,
        "Mystery" to 9648,
        "Romance" to 10749,
        "Sci-Fi" to 878,
        "Thriller" to 53,
        "War" to 10752,
        "Western" to 37,
    )

    /**
     * TMDB TV genre IDs differ from Movies:
     * - Action & Adventure is a single combined genre (10759) — do not split them into fake distinct lists.
     * - Horror, Romance, and Thriller have no standard TMDB TV genre IDs and are intentionally omitted.
     * - Anime uses Animation (16) constrained by `with_original_language=ja` so it is distinct from Animation.
     */
    private val tvGenreIdByCanonicalName: Map<String, Int> = mapOf(
        "Action & Adventure" to 10759,
        "Animation" to 16,
        "Anime" to 16,
        "Comedy" to 35,
        "Crime" to 80,
        "Documentary" to 99,
        "Drama" to 18,
        "Family" to 10751,
        "Fantasy" to 10765,
        "Mystery" to 9648,
        "Sci-Fi" to 10765,
        "War" to 10768,
        "Western" to 37,
    )

    val allCanonicalGenres: List<String> = listOf(
        "Action", "Action & Adventure", "Adventure", "Thriller", "Sci-Fi", "Comedy",
        "Drama", "Crime", "Mystery", "Animation", "Anime", "Romance", "Horror",
        "Fantasy", "Family", "Documentary", "War", "Western",
    )

    fun supportsGenre(categoryName: String, contentType: ContentType?): Boolean = when (contentType) {
        ContentType.MOVIE -> categoryName in movieGenreIdByCanonicalName && categoryName != "Action & Adventure"
        ContentType.SERIES, ContentType.EPISODE -> categoryName in tvGenreIdByCanonicalName
        ContentType.LIVE_CHANNEL -> false
        null -> (categoryName in movieGenreIdByCanonicalName || categoryName in tvGenreIdByCanonicalName) &&
            categoryName != "Action & Adventure"
    }

    fun supportedGenres(contentType: ContentType?): List<String> =
        allCanonicalGenres.filter { supportsGenre(it, contentType) }

    fun stableContentKey(item: StreamContent): String {
        val typeKey = when (item.contentType) {
            ContentType.EPISODE -> ContentType.SERIES.name
            else -> item.contentType.name
        }
        val tmdb = item.tmdbId?.takeIf { it > 0 }
        return if (tmdb != null) "$typeKey:$tmdb" else "$typeKey:${item.id}"
    }

    private val genreNamesById: Map<Int, String> = mapOf(
        28 to "Action",
        12 to "Adventure",
        16 to "Animation",
        35 to "Comedy",
        80 to "Crime",
        99 to "Documentary",
        18 to "Drama",
        10751 to "Family",
        14 to "Fantasy",
        36 to "History",
        27 to "Horror",
        10402 to "Music",
        9648 to "Mystery",
        10749 to "Romance",
        878 to "Science Fiction",
        10770 to "TV Movie",
        53 to "Thriller",
        10752 to "War",
        37 to "Western",
        10759 to "Action & Adventure",
        10762 to "Kids",
        10763 to "News",
        10764 to "Reality",
        10765 to "Sci-Fi & Fantasy",
        10766 to "Soap",
        10767 to "Talk",
        10768 to "War & Politics",
    )

    /**
     * Curated Discover endpoints. Quality filters are applied server-side where TMDB supports
     * them so low-signal titles never consume the 20-result page window before client curation.
     */
    internal fun buildDiscoverEndpoints(
        today: LocalDate = LocalDate.now(),
    ): List<Triple<String, String, ContentType?>> {
        val todayStr = today.toString()
        val recentStart = today.minusMonths(9).toString()
        val movieBase = "$API_BASE/discover/movie?language=en-US&include_adult=false"
        val tvBase = "$API_BASE/discover/tv?language=en-US&include_adult=false"
        val movieQuality = "&vote_count.gte=60&vote_average.gte=5.6&without_genres=10770&with_runtime.gte=60"
        val tvQuality = "&vote_count.gte=40&vote_average.gte=6.0&without_genres=10763,10764,10766,10767"
        return listOf(
            // Core trending & current movies
            Triple("$API_BASE/trending/all/day?language=en-US&page=1", "Trending Today", null),
            Triple("$API_BASE/trending/movie/week?language=en-US&page=1", "Trending Movies This Week", ContentType.MOVIE),
            Triple("$API_BASE/trending/tv/day?language=en-US&page=1", "Trending TV Shows", ContentType.SERIES),
            Triple("$API_BASE/movie/now_playing?language=en-US&page=1", "Now Playing", ContentType.MOVIE),
            Triple(
                "$movieBase&sort_by=popularity.desc&primary_release_date.gte=$recentStart&primary_release_date.lte=$todayStr&vote_count.gte=20&vote_average.gte=5.5&without_genres=10770&page=1",
                "New Releases",
                ContentType.MOVIE,
            ),
            Triple("$API_BASE/movie/popular?language=en-US&page=1", "Popular Movies", ContentType.MOVIE),
            Triple("$API_BASE/movie/popular?language=en-US&page=2", "Popular Movies", ContentType.MOVIE),
            Triple(
                "$movieBase&sort_by=revenue.desc&vote_count.gte=500&vote_average.gte=6.0&without_genres=10770&with_runtime.gte=60&page=1",
                "Box Office Hits",
                ContentType.MOVIE,
            ),
            Triple("$API_BASE/movie/top_rated?language=en-US&page=1", "Top Rated Movies", ContentType.MOVIE),
            Triple("$API_BASE/movie/top_rated?language=en-US&page=2", "Top Rated Movies", ContentType.MOVIE),
            Triple(
                "$movieBase&sort_by=vote_average.desc&vote_count.gte=1000&vote_average.gte=7.5&without_genres=10770&with_runtime.gte=60&page=1",
                "Critically Acclaimed",
                ContentType.MOVIE,
            ),
            Triple(
                "$movieBase&sort_by=vote_average.desc&vote_count.gte=250&vote_average.gte=7.2&popularity.lte=30&primary_release_date.lte=$todayStr&without_genres=10770&with_runtime.gte=60&page=1",
                "Hidden Gems",
                ContentType.MOVIE,
            ),
            Triple(
                "$movieBase&sort_by=popularity.desc&with_genres=16&vote_count.gte=100&vote_average.gte=6.0&with_runtime.gte=60&page=1",
                "Animated Movies",
                ContentType.MOVIE,
            ),
            Triple(
                "$movieBase&sort_by=popularity.desc&with_genres=16&with_original_language=ja&vote_count.gte=50&vote_average.gte=6.5&with_runtime.gte=60&page=1",
                "Anime Movies",
                ContentType.MOVIE,
            ),
            Triple(
                "$movieBase&sort_by=popularity.desc&primary_release_date.lte=1999-12-31&vote_count.gte=500&vote_average.gte=6.5&without_genres=10770&with_runtime.gte=70&page=1",
                "Classic Movies",
                ContentType.MOVIE,
            ),
            // Core multi-page TV Series
            Triple("$API_BASE/tv/popular?language=en-US&page=1", "Popular TV Shows", ContentType.SERIES),
            Triple("$API_BASE/tv/popular?language=en-US&page=2", "Popular TV Shows", ContentType.SERIES),
            Triple("$API_BASE/tv/top_rated?language=en-US&page=1", "Top Rated TV Shows", ContentType.SERIES),
            Triple("$API_BASE/tv/top_rated?language=en-US&page=2", "Top Rated TV Shows", ContentType.SERIES),
            Triple(
                "$tvBase&sort_by=popularity.desc&first_air_date.gte=$recentStart&first_air_date.lte=$todayStr&vote_count.gte=20&vote_average.gte=5.8&without_genres=10763,10764,10766,10767&page=1",
                "New TV Shows",
                ContentType.SERIES,
            ),
            // Movie genres
            Triple("$movieBase&sort_by=popularity.desc&with_genres=28$movieQuality&page=1", "Action & Adventure", ContentType.MOVIE),
            Triple("$movieBase&sort_by=popularity.desc&with_genres=878$movieQuality&page=1", "Sci-Fi & Fantasy", ContentType.MOVIE),
            Triple("$movieBase&sort_by=popularity.desc&with_genres=53$movieQuality&page=1", "Thriller & Mystery", ContentType.MOVIE),
            Triple("$movieBase&sort_by=popularity.desc&with_genres=80$movieQuality&page=1", "Crime Movies", ContentType.MOVIE),
            Triple("$movieBase&sort_by=popularity.desc&with_genres=18$movieQuality&page=1", "Drama Movies", ContentType.MOVIE),
            Triple("$movieBase&sort_by=popularity.desc&with_genres=35$movieQuality&page=1", "Comedy", ContentType.MOVIE),
            Triple("$movieBase&sort_by=popularity.desc&with_genres=27$movieQuality&page=1", "Horror Movies", ContentType.MOVIE),
            Triple("$movieBase&sort_by=popularity.desc&with_genres=10749$movieQuality&page=1", "Romance", ContentType.MOVIE),
            Triple("$movieBase&sort_by=popularity.desc&with_genres=10751$movieQuality&page=1", "Family Movies", ContentType.MOVIE),
            Triple("$movieBase&sort_by=popularity.desc&with_genres=99$movieQuality&page=1", "Documentaries", ContentType.MOVIE),
            // TV Series genres
            Triple("$tvBase&sort_by=popularity.desc&with_genres=10759$tvQuality&page=1", "Action & Adventure TV", ContentType.SERIES),
            Triple("$tvBase&sort_by=popularity.desc&with_genres=10765$tvQuality&page=1", "Sci-Fi & Fantasy TV", ContentType.SERIES),
            Triple("$tvBase&sort_by=popularity.desc&with_genres=18$tvQuality&page=1", "Drama Series", ContentType.SERIES),
            Triple("$tvBase&sort_by=popularity.desc&with_genres=80$tvQuality&page=1", "Crime & Mystery TV", ContentType.SERIES),
            Triple("$tvBase&sort_by=popularity.desc&with_genres=35$tvQuality&page=1", "Comedy Series", ContentType.SERIES),
            Triple("$tvBase&sort_by=popularity.desc&with_genres=16$tvQuality&page=1", "Anime & Animation", ContentType.SERIES),
            // Major OTT platforms & global streaming hubs
            Triple("$tvBase&sort_by=popularity.desc&with_watch_providers=8&watch_region=US&with_watch_monetization_types=flatrate$tvQuality&page=1", "On Netflix", ContentType.SERIES),
            Triple("$movieBase&sort_by=popularity.desc&with_watch_providers=8&watch_region=US&with_watch_monetization_types=flatrate$movieQuality&page=1", "On Netflix", ContentType.MOVIE),
            Triple("$tvBase&sort_by=popularity.desc&with_watch_providers=9&watch_region=US&with_watch_monetization_types=flatrate$tvQuality&page=1", "On Prime Video", ContentType.SERIES),
            Triple("$movieBase&sort_by=popularity.desc&with_watch_providers=9&watch_region=US&with_watch_monetization_types=flatrate$movieQuality&page=1", "On Prime Video", ContentType.MOVIE),
            Triple("$tvBase&sort_by=popularity.desc&with_watch_providers=350&watch_region=US&with_watch_monetization_types=flatrate$tvQuality&page=1", "On Apple TV+", ContentType.SERIES),
            Triple("$movieBase&sort_by=popularity.desc&with_watch_providers=337&watch_region=US&with_watch_monetization_types=flatrate$movieQuality&page=1", "On Disney+", ContentType.MOVIE),
            Triple("$tvBase&sort_by=popularity.desc&with_watch_providers=337&watch_region=US&with_watch_monetization_types=flatrate$tvQuality&page=1", "On Disney+", ContentType.SERIES),
            Triple("$tvBase&sort_by=popularity.desc&with_watch_providers=1899&watch_region=US&with_watch_monetization_types=flatrate$tvQuality&page=1", "On Max", ContentType.SERIES),
            Triple("$movieBase&sort_by=popularity.desc&with_watch_providers=1899&watch_region=US&with_watch_monetization_types=flatrate$movieQuality&page=1", "On Max", ContentType.MOVIE),
            Triple("$tvBase&sort_by=popularity.desc&with_watch_providers=15&watch_region=US&with_watch_monetization_types=flatrate$tvQuality&page=1", "On Hulu", ContentType.SERIES),
            Triple("$tvBase&sort_by=popularity.desc&with_watch_providers=283&watch_region=US&with_watch_monetization_types=flatrate&with_genres=16&vote_count.gte=30&vote_average.gte=6.2&page=1", "On Crunchyroll", ContentType.SERIES),
            Triple("$tvBase&sort_by=popularity.desc&with_genres=16&with_original_language=ja&vote_count.gte=40&vote_average.gte=6.2&without_genres=10763,10764,10766,10767&page=1", "Anime Series", ContentType.SERIES),
            Triple("$tvBase&sort_by=popularity.desc&with_original_language=ko&vote_count.gte=40&vote_average.gte=6.2&without_genres=10763,10764,10766,10767&page=1", "Korean Dramas", ContentType.SERIES),
            Triple("$movieBase&sort_by=popularity.desc&with_original_language=hi&vote_count.gte=40&vote_average.gte=5.8&without_genres=10770&with_runtime.gte=70&page=1", "Bollywood & Hindi", ContentType.MOVIE),
        )
    }

    suspend fun fetchDiscoverRows(apiKey: String): TmdbFetchResult = coroutineScope {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) return@coroutineScope TmdbFetchResult(emptyList())

        val endpoints = buildDiscoverEndpoints()

        // Probe the first row first so a 401/DNS failure returns fast without stalling on many timeouts.
        val (firstUrl, firstCat, firstType) = endpoints.first()
        val firstResp = fetchEndpoint(firstUrl, cleanKey, firstCat, firstType, TmdbCuration.HOME)
        if (firstResp.items.isEmpty() && firstResp.errorMessage != null) {
            return@coroutineScope TmdbFetchResult(emptyList(), firstResp.errorMessage)
        }

        // Bounded concurrency keeps 2 GB RAM Android TVs smooth while filling every category.
        val semaphore = Semaphore(6)
        val rest = endpoints.drop(1).map { (endpoint, category, forcedType) ->
            async {
                semaphore.withPermit {
                    fetchEndpoint(endpoint, cleanKey, category, forcedType, TmdbCuration.HOME)
                }
            }
        }.awaitAll()

        val allItems = buildList {
            addAll(firstResp.items)
            rest.forEach { addAll(it.items) }
        }
        val firstError = firstResp.errorMessage ?: rest.firstNotNullOfOrNull { it.errorMessage }
        TmdbFetchResult(
            items = allItems,
            errorMessage = if (allItems.isEmpty()) firstError else null,
        )
    }

    /**
     * Fetches a single paginated page for a canonical Discover category so scrolling down
     * can keep loading page 2, 3, 4, ... continuously from TMDB (up to total_pages).
     */
    suspend fun fetchCategoryPage(
        apiKey: String,
        categoryName: String,
        contentTypeFilter: ContentType? = null,
        page: Int = 1,
    ): TmdbFetchResult = coroutineScope {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return@coroutineScope TmdbFetchResult(
                items = emptyList(),
                errorMessage = "TMDB API key is missing.",
                page = page,
                totalPages = 1,
            )
        }
        val safePage = page.coerceIn(1, 500)
        val includeMovies = contentTypeFilter == null || contentTypeFilter == ContentType.MOVIE
        val includeTv = contentTypeFilter == null ||
            contentTypeFilter == ContentType.SERIES ||
            contentTypeFilter == ContentType.EPISODE
        val movieGenre = if (includeMovies) movieGenreIdByCanonicalName[categoryName] else null
        val tvGenre = if (includeTv) tvGenreIdByCanonicalName[categoryName] else null
        if (movieGenre == null && tvGenre == null) {
            return@coroutineScope TmdbFetchResult(emptyList(), null, page = safePage, totalPages = safePage)
        }
        val extraQuery = if (categoryName.equals("Anime", ignoreCase = true)) {
            "&with_original_language=ja"
        } else {
            ""
        }

        val requests = buildList {
            if (movieGenre != null) {
                add(
                    Triple(
                        "$API_BASE/discover/movie?language=en-US&sort_by=popularity.desc&include_adult=false&vote_count.gte=20&vote_average.gte=5.0&with_genres=$movieGenre$extraQuery&page=$safePage",
                        categoryName,
                        ContentType.MOVIE,
                    ),
                )
            }
            if (tvGenre != null) {
                add(
                    Triple(
                        "$API_BASE/discover/tv?language=en-US&sort_by=popularity.desc&include_adult=false&vote_count.gte=20&vote_average.gte=5.0&with_genres=$tvGenre$extraQuery&page=$safePage",
                        categoryName,
                        ContentType.SERIES,
                    ),
                )
            }
        }

        val results = requests.map { (url, cat, type) ->
            async { fetchEndpointWithPagination(url, cleanKey, cat, type, safePage, TmdbCuration.BROWSE) }
        }.awaitAll()

        val allItems = results.flatMap { it.items }.distinctBy { stableContentKey(it) }
        val maxTotalPages = results.maxOfOrNull { it.totalPages } ?: safePage
        val firstError = results.firstNotNullOfOrNull { it.errorMessage }
        TmdbFetchResult(
            items = allItems,
            errorMessage = if (allItems.isEmpty()) firstError else null,
            page = safePage,
            totalPages = maxTotalPages.coerceAtLeast(safePage),
        )
    }

    /**
     * Fetches multiple pages of movies and/or TV series for a canonical Discover category.
     * Surfaces API/key/network errors separately from legitimate empty results.
     */
    suspend fun fetchCategoryCatalogResult(
        apiKey: String,
        categoryName: String,
        contentTypeFilter: ContentType? = null,
        pagesPerType: Int = 2,
    ): TmdbFetchResult = coroutineScope {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return@coroutineScope TmdbFetchResult(
                items = emptyList(),
                errorMessage = "TMDB API key is missing.",
            )
        }
        val firstPage = fetchCategoryPage(cleanKey, categoryName, contentTypeFilter, page = 1)
        if (firstPage.items.isEmpty() && firstPage.errorMessage != null) {
            return@coroutineScope firstPage
        }
        val safePages = pagesPerType.coerceIn(1, 3)
        if (safePages == 1 || !firstPage.hasMore) {
            return@coroutineScope firstPage
        }
        val extraPages = (2..minOf(safePages, firstPage.totalPages)).map { p ->
            async { fetchCategoryPage(cleanKey, categoryName, contentTypeFilter, page = p) }
        }.awaitAll()
        val allItems = buildList {
            addAll(firstPage.items)
            extraPages.forEach { addAll(it.items) }
        }.distinctBy { stableContentKey(it) }
        val highestPage = extraPages.maxOfOrNull { it.page } ?: firstPage.page
        val totalPages = maxOf(firstPage.totalPages, extraPages.maxOfOrNull { it.totalPages } ?: 1)
        val firstError = firstPage.errorMessage ?: extraPages.firstNotNullOfOrNull { it.errorMessage }
        TmdbFetchResult(
            items = allItems,
            errorMessage = if (allItems.isEmpty()) firstError else null,
            page = highestPage,
            totalPages = totalPages,
        )
    }

    suspend fun fetchCategoryCatalog(
        apiKey: String,
        categoryName: String,
        pagesPerType: Int = 2,
    ): List<StreamContent> = fetchCategoryCatalogResult(
        apiKey = apiKey,
        categoryName = categoryName,
        contentTypeFilter = null,
        pagesPerType = pagesPerType,
    ).items

    suspend fun searchMulti(apiKey: String, query: String): List<StreamContent> =
        searchMultiAt(API_BASE, apiKey, query)

    internal suspend fun searchMultiAt(
        apiBase: String,
        apiKey: String,
        query: String,
    ): List<StreamContent> {
        val cleanKey = apiKey.trim()
        val cleanQuery = query.trim()
        if (cleanKey.isEmpty() || cleanQuery.length < 2) return emptyList()
        val cacheKey = "${apiKeyFingerprint(cleanKey)}|$apiBase|${cleanQuery.lowercase()}"
        searchCache.get(cacheKey)?.let { cached -> return cached }
        val encoded = URLEncoder.encode(cleanQuery, "UTF-8")
        val result = fetchEndpoint(
            baseUrl = "${apiBase.trimEnd('/')}/search/multi?language=en-US&include_adult=false&query=$encoded",
            apiKey = cleanKey,
            category = "TMDB Search Results",
            forcedType = null,
        )
        if (result.errorMessage == null) {
            searchCache.put(cacheKey, result.items)
        }
        return result.items
    }

    /** Popular movies or series for type-keyword searches such as "series" or "movies". */
    suspend fun fetchTypeBrowse(
        apiKey: String,
        contentType: ContentType,
        pages: Int = 2,
    ): List<StreamContent> = coroutineScope {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) return@coroutineScope emptyList()
        val isTv = contentType == ContentType.SERIES || contentType == ContentType.EPISODE
        val segment = if (isTv) "tv" else "movie"
        val forcedType = if (isTv) ContentType.SERIES else ContentType.MOVIE
        val category = if (isTv) "Popular TV Shows" else "Popular Movies"
        val pageList = (1..pages.coerceIn(1, 3)).toList()
        val responses = pageList.map { page ->
            async {
                fetchEndpoint(
                    baseUrl = "$API_BASE/$segment/popular?language=en-US&page=$page",
                    apiKey = cleanKey,
                    category = category,
                    forcedType = forcedType,
                    curation = TmdbCuration.BROWSE,
                )
            }
        }.awaitAll()
        responses.flatMap { it.items }.distinctBy { stableContentKey(it) }
    }

    suspend fun fetchRelated(
        apiKey: String,
        tmdbId: Int,
        contentType: ContentType,
    ): List<StreamContent> {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty() || tmdbId <= 0) return emptyList()
        val isTv = contentType == ContentType.SERIES || contentType == ContentType.EPISODE
        val typeSegment = if (isTv) "tv" else "movie"
        val forcedType = if (isTv) ContentType.SERIES else ContentType.MOVIE

        suspend fun load(path: String): List<StreamContent> {
            val (raw, _) = getJson("$API_BASE/$typeSegment/$tmdbId/$path?language=en-US&page=1", cleanKey)
            val json = raw ?: return emptyList()
            return parseOffMain {
                parseResultsJson(json, "You May Also Like", forcedType, TmdbCuration.BROWSE)
            }
        }

        val recommendations = load("recommendations")
        if (recommendations.size >= 6) return recommendations.take(MAX_ITEMS_PER_ROW)
        val similar = load("similar").filter { item ->
            recommendations.none { it.id == item.id }
        }
        return (recommendations + similar).distinctBy { it.id }.take(MAX_ITEMS_PER_ROW)
    }

    suspend fun fetchYoutubeTrailerUrl(
        apiKey: String,
        tmdbId: Int,
        contentType: ContentType,
    ): String? {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) return null
        val typeSegment = if (contentType == ContentType.SERIES || contentType == ContentType.EPISODE) "tv" else "movie"
        val (json, _) = getJson("$API_BASE/$typeSegment/$tmdbId/videos?language=en-US", cleanKey)
        val raw = json ?: return null
        return parseOffMain { parseYoutubeTrailerUrl(raw) }
    }

    internal fun parseResultsJson(
        rawJson: String,
        category: String,
        forcedType: ContentType?,
        curation: TmdbCuration = TmdbCuration.NONE,
    ): List<StreamContent> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val array = root.optJSONArray("results") ?: return emptyList()

        val items = mutableListOf<StreamContent>()
        for (i in 0 until array.length()) {
            if (items.size >= MAX_ITEMS_PER_ROW) break
            val obj = array.optJSONObject(i) ?: continue
            val mediaType = obj.optString("media_type", "")
            if (forcedType == null && mediaType == "person") continue

            val resolvedType = forcedType ?: when (mediaType) {
                "tv" -> ContentType.SERIES
                else -> ContentType.MOVIE
            }

            val idNum = obj.optInt("id", -1)
            if (idNum <= 0) continue

            val title = obj.optString("title").ifBlank { obj.optString("name") }.trim()
            if (title.isEmpty()) continue

            val posterPath = obj.optString("poster_path").takeIf { it.isNotBlank() && it != "null" }
            val backdropPath = obj.optString("backdrop_path").takeIf { it.isNotBlank() && it != "null" }
            val overview = obj.optString("overview").takeIf { it.isNotBlank() }
            val dateStr = obj.optString("release_date").ifBlank { obj.optString("first_air_date") }
            val year = dateStr.take(4).toIntOrNull()
            val rawVoteAvg = obj.optDouble("vote_average", 0.0).coerceAtLeast(0.0)
            val rawGenreIds = parseRawGenreIds(obj)
            val originalLanguage = obj.optString("original_language")
                .takeIf { it.isNotBlank() && it != "null" }
            if (!passesTmdbCuration(
                    curation = curation,
                    contentType = resolvedType,
                    genreIds = rawGenreIds,
                    voteCount = obj.optInt("vote_count", 0).coerceAtLeast(0),
                    voteAverage = rawVoteAvg,
                    originalLanguage = originalLanguage,
                    hasPoster = posterPath != null,
                    isAdult = obj.optBoolean("adult", false),
                )
            ) {
                continue
            }
            val voteAvg = rawVoteAvg.takeIf { it > 0.0 }
            val genres = parseGenreIds(obj)

            items.add(
                StreamContent(
                    id = "tmdb-${resolvedType.name.lowercase()}-$idNum",
                    title = title,
                    posterUrl = posterPath?.let { "$POSTER_BASE$it" },
                    backdropUrl = backdropPath?.let { "$BACKDROP_BASE$it" },
                    description = overview,
                    contentType = resolvedType,
                    sourceId = "tmdb",
                    sourceName = "TMDB",
                    category = category,
                    releaseYear = year,
                    rating = voteAvg,
                    tmdbId = idNum,
                    genres = genres,
                    streamUrl = null,
                ),
            )
        }
        return items
    }

    internal fun parseYoutubeTrailerUrl(rawJson: String): String? {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
        val array = root.optJSONArray("results") ?: return null
        var officialTrailerKey: String? = null
        var anyTrailerKey: String? = null
        var officialTeaserKey: String? = null
        var anyTeaserKey: String? = null
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            if (!obj.optString("site").equals("YouTube", ignoreCase = true)) continue
            val key = obj.optString("key").takeIf { it.isNotBlank() } ?: continue
            val type = obj.optString("type")
            val isOfficial = obj.optBoolean("official", false)
            when {
                type.equals("Trailer", ignoreCase = true) && isOfficial -> {
                    officialTrailerKey = key
                    break
                }
                type.equals("Trailer", ignoreCase = true) && anyTrailerKey == null -> anyTrailerKey = key
                type.equals("Teaser", ignoreCase = true) && isOfficial && officialTeaserKey == null -> officialTeaserKey = key
                type.equals("Teaser", ignoreCase = true) && anyTeaserKey == null -> anyTeaserKey = key
            }
        }
        val bestKey = officialTrailerKey ?: anyTrailerKey ?: officialTeaserKey ?: anyTeaserKey
        return bestKey?.let { "https://www.youtube.com/watch?v=$it" }
    }

    suspend fun fetchExternalIds(
        apiKey: String,
        tmdbId: Int,
        contentType: ContentType,
    ): TmdbExternalIds? {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty() || tmdbId <= 0) return null
        val typeSegment = if (contentType == ContentType.SERIES || contentType == ContentType.EPISODE) "tv" else "movie"
        val (json, _) = getJson("$API_BASE/$typeSegment/$tmdbId/external_ids", cleanKey)
        val raw = json ?: return null
        return parseOffMain { parseExternalIdsJson(raw) }
    }

    suspend fun findByImdbId(
        apiKey: String,
        imdbId: String,
    ): StreamContent? {
        val cleanKey = apiKey.trim()
        val normalized = ImdbIdParser.normalize(imdbId) ?: return null
        if (cleanKey.isEmpty()) return null
        val (json, _) = getJson("$API_BASE/find/$normalized?external_source=imdb_id&language=en-US", cleanKey)
        val raw = json ?: return null
        return parseOffMain { parseFindByImdbJson(raw, normalized) }
    }

    /**
     * Safe title-based TMDB lookup when both tmdbId and imdbId are unavailable.
     * Validates candidate matches using content type, normalized title equality,
     * and release year (when provided) to avoid attaching metadata from unrelated titles.
     */
    suspend fun findByTitleAndYear(
        apiKey: String,
        title: String,
        contentType: ContentType,
        releaseYear: Int?,
    ): Int? {
        val cleanKey = apiKey.trim()
        val cleanTitle = title.trim()
        if (cleanKey.isEmpty() || cleanTitle.length < 2) return null
        if (contentType == ContentType.LIVE_CHANNEL) return null
        val isTv = contentType == ContentType.SERIES || contentType == ContentType.EPISODE
        val targetType = if (isTv) ContentType.SERIES else ContentType.MOVIE
        val candidates = searchMulti(cleanKey, cleanTitle)
        val normalizedTarget = cleanTitle.lowercase().replace(Regex("[^a-z0-9]"), "")
        return candidates
            .asSequence()
            .filter { it.contentType == targetType && (it.tmdbId ?: 0) > 0 }
            .filter { cand ->
                val normCand = cand.title.lowercase().replace(Regex("[^a-z0-9]"), "")
                normCand == normalizedTarget ||
                    (normalizedTarget.length >= 6 && normCand.contains(normalizedTarget))
            }
            .firstOrNull { cand ->
                releaseYear == null || cand.releaseYear == null || kotlin.math.abs(cand.releaseYear - releaseYear) <= 1
            }
            ?.tmdbId
    }

    suspend fun fetchMovieDetails(
        apiKey: String,
        tmdbId: Int,
    ): TmdbContentDetails? {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty() || tmdbId <= 0) return null
        val (json, _) = getJson(
            "$API_BASE/movie/$tmdbId?language=en-US&append_to_response=external_ids,credits,videos,images&include_image_language=en,null",
            cleanKey,
        )
        val raw = json ?: return null
        return parseOffMain { parseMovieDetailsJson(raw) }
    }

    suspend fun fetchTvDetails(
        apiKey: String,
        tmdbId: Int,
    ): TmdbContentDetails? {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty() || tmdbId <= 0) return null
        val (json, _) = getJson(
            "$API_BASE/tv/$tmdbId?language=en-US&append_to_response=external_ids,credits,videos,images&include_image_language=en,null",
            cleanKey,
        )
        val raw = json ?: return null
        return parseOffMain { parseTvDetailsJson(raw) }
    }

    suspend fun fetchTvSeasonEpisodes(
        apiKey: String,
        tmdbId: Int,
        seasonNumber: Int,
    ): List<TmdbEpisodeDetails> {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty() || tmdbId <= 0 || seasonNumber < 0) return emptyList()
        val (json, _) = getJson("$API_BASE/tv/$tmdbId/season/$seasonNumber?language=en-US", cleanKey)
        val raw = json ?: return emptyList()
        return parseOffMain { parseSeasonEpisodesJson(raw, seasonNumber) }
    }

    internal fun parseExternalIdsJson(rawJson: String): TmdbExternalIds? {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
        val imdb = ImdbIdParser.normalize(root.optString("imdb_id"))
        val tvdb = root.optInt("tvdb_id", -1).takeIf { it > 0 }
        return TmdbExternalIds(imdbId = imdb, tvdbId = tvdb)
    }

    internal fun parseFindByImdbJson(rawJson: String, imdbId: String): StreamContent? {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
        val normalizedImdb = ImdbIdParser.normalize(imdbId) ?: imdbId
        val movieResults = root.optJSONArray("movie_results")
        if (movieResults != null && movieResults.length() > 0) {
            val obj = movieResults.optJSONObject(0)
            if (obj != null) {
                return parseSingleResultObject(obj, "IMDb Lookup", ContentType.MOVIE)?.copy(imdbId = normalizedImdb)
            }
        }
        val tvResults = root.optJSONArray("tv_results")
        if (tvResults != null && tvResults.length() > 0) {
            val obj = tvResults.optJSONObject(0)
            if (obj != null) {
                return parseSingleResultObject(obj, "IMDb Lookup", ContentType.SERIES)?.copy(imdbId = normalizedImdb)
            }
        }
        return null
    }

    internal fun parseMovieDetailsJson(rawJson: String): TmdbContentDetails? {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
        val idNum = root.optInt("id", -1).takeIf { it > 0 } ?: return null
        val title = root.optString("title").ifBlank { root.optString("original_title") }.trim()
        if (title.isEmpty()) return null
        val extObj = root.optJSONObject("external_ids")
        val imdbId = ImdbIdParser.normalize(root.optString("imdb_id"))
            ?: ImdbIdParser.normalize(extObj?.optString("imdb_id"))
        val posterPath = root.optString("poster_path").takeIf { it.isNotBlank() && it != "null" }
        val backdropPath = root.optString("backdrop_path").takeIf { it.isNotBlank() && it != "null" }
        val releaseDate = root.optString("release_date").takeIf { it.isNotBlank() }
        val year = releaseDate?.take(4)?.toIntOrNull()
        val runtime = root.optInt("runtime", -1).takeIf { it > 0 }
        val voteAvg = root.optDouble("vote_average", 0.0).takeIf { it > 0.0 }
        val status = root.optString("status").takeIf { it.isNotBlank() }
        val originalLanguage = root.optString("original_language").takeIf { it.isNotBlank() }
        val genres = parseGenres(root)
        val (cast, directors) = parseCredits(root, isTv = false)
        val trailerUrl = root.optJSONObject("videos")?.let { parseYoutubeTrailerUrl(it.toString()) }
        val artwork = parseDetailsArtwork(root, posterPath, backdropPath, imdbId)
        putArtworkCache(idNum, ContentType.MOVIE, artwork)

        return TmdbContentDetails(
            tmdbId = idNum,
            imdbId = imdbId,
            title = title,
            contentType = ContentType.MOVIE,
            overview = root.optString("overview").takeIf { it.isNotBlank() },
            posterUrl = posterPath?.let { "$POSTER_BASE$it" },
            backdropUrl = backdropPath?.let { "$BACKDROP_BASE$it" },
            releaseYear = year,
            runtimeMinutes = runtime,
            voteAverage = voteAvg,
            genres = genres,
            cast = cast,
            directorsOrCreators = directors,
            trailerUrl = trailerUrl,
            releaseDate = releaseDate,
            status = status,
            originalLanguage = originalLanguage,
            heroPosterUrl = artwork.heroPosterUrl,
            heroBackdropUrl = artwork.heroBackdropUrl,
            logoUrl = artwork.logoUrl,
        )
    }

    internal fun parseTvDetailsJson(rawJson: String): TmdbContentDetails? {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
        val idNum = root.optInt("id", -1).takeIf { it > 0 } ?: return null
        val title = root.optString("name").ifBlank { root.optString("original_name") }.trim()
        if (title.isEmpty()) return null
        val extObj = root.optJSONObject("external_ids")
        val imdbId = ImdbIdParser.normalize(extObj?.optString("imdb_id"))
        val posterPath = root.optString("poster_path").takeIf { it.isNotBlank() && it != "null" }
        val backdropPath = root.optString("backdrop_path").takeIf { it.isNotBlank() && it != "null" }
        val releaseDate = root.optString("first_air_date").takeIf { it.isNotBlank() }
        val year = releaseDate?.take(4)?.toIntOrNull()
        val epRuntimes = root.optJSONArray("episode_run_time")
        val runtime = if (epRuntimes != null && epRuntimes.length() > 0) {
            epRuntimes.optInt(0, -1).takeIf { it > 0 }
        } else {
            null
        }
        val voteAvg = root.optDouble("vote_average", 0.0).takeIf { it > 0.0 }
        val status = root.optString("status").takeIf { it.isNotBlank() }
        val originalLanguage = root.optString("original_language").takeIf { it.isNotBlank() }
        val totalEpisodes = root.optInt("number_of_episodes", -1).takeIf { it > 0 }
        val networks = buildList {
            val netArr = root.optJSONArray("networks")
            if (netArr != null) {
                for (i in 0 until minOf(netArr.length(), 4)) {
                    val name = netArr.optJSONObject(i)?.optString("name")?.trim().orEmpty()
                    if (name.isNotEmpty()) add(name)
                }
            }
        }
        val genres = parseGenres(root)
        val (cast, creators) = parseCredits(root, isTv = true)
        val trailerUrl = root.optJSONObject("videos")?.let { parseYoutubeTrailerUrl(it.toString()) }
        val artwork = parseDetailsArtwork(root, posterPath, backdropPath, imdbId)
        putArtworkCache(idNum, ContentType.SERIES, artwork)

        val seasons = mutableListOf<TmdbSeasonSummary>()
        val seasonsArray = root.optJSONArray("seasons")
        if (seasonsArray != null) {
            for (i in 0 until seasonsArray.length()) {
                val sObj = seasonsArray.optJSONObject(i) ?: continue
                val seasonNum = sObj.optInt("season_number", -1)
                if (seasonNum <= 0) continue
                val epCount = sObj.optInt("episode_count", 0)
                val sPoster = sObj.optString("poster_path").takeIf { it.isNotBlank() && it != "null" }
                seasons.add(
                    TmdbSeasonSummary(
                        seasonNumber = seasonNum,
                        name = sObj.optString("name").ifBlank { "Season $seasonNum" },
                        episodeCount = epCount,
                        airDate = sObj.optString("air_date").takeIf { it.isNotBlank() },
                        posterUrl = sPoster?.let { "$POSTER_BASE$it" },
                    ),
                )
            }
        }

        return TmdbContentDetails(
            tmdbId = idNum,
            imdbId = imdbId,
            title = title,
            contentType = ContentType.SERIES,
            overview = root.optString("overview").takeIf { it.isNotBlank() },
            posterUrl = posterPath?.let { "$POSTER_BASE$it" },
            backdropUrl = backdropPath?.let { "$BACKDROP_BASE$it" },
            releaseYear = year,
            runtimeMinutes = runtime,
            voteAverage = voteAvg,
            genres = genres,
            cast = cast,
            directorsOrCreators = creators,
            seasons = seasons,
            trailerUrl = trailerUrl,
            releaseDate = releaseDate,
            status = status,
            networks = networks,
            originalLanguage = originalLanguage,
            totalEpisodes = totalEpisodes ?: seasons.sumOf { it.episodeCount }.takeIf { it > 0 },
            heroPosterUrl = artwork.heroPosterUrl,
            heroBackdropUrl = artwork.heroBackdropUrl,
            logoUrl = artwork.logoUrl,
        )
    }

    /**
     * Selects crisp, clean Details artwork from TMDB's appended `images` block:
     * - Textless (`iso_639_1 == null`) posters/backdrops first so native title/logo never clashes with baked-in text.
     * - English PNG logo preferred (`null` universal fallback); `.svg` skipped because Coil has no SVG decoder.
     */
    private fun parseDetailsArtwork(
        root: JSONObject,
        fallbackPosterPath: String?,
        fallbackBackdropPath: String?,
        fallbackImdbId: String? = null,
    ): TmdbDetailsArtwork = parseImagesObject(
        images = root.optJSONObject("images"),
        fallbackPosterPath = fallbackPosterPath,
        fallbackBackdropPath = fallbackBackdropPath,
        fallbackImdbId = fallbackImdbId,
    )

    private fun parseImagesObject(
        images: JSONObject?,
        fallbackPosterPath: String?,
        fallbackBackdropPath: String?,
        fallbackImdbId: String? = null,
    ): TmdbDetailsArtwork {
        val bestPosterPath = pickBestImagePath(
            images?.optJSONArray("posters"),
            preferredLanguageOrder = listOf(null, "en"),
            minAspect = 0.55,
            maxAspect = 0.80,
            allowOtherLanguages = true,
        ) ?: fallbackPosterPath
        val bestBackdropPath = pickBestImagePath(
            images?.optJSONArray("backdrops"),
            preferredLanguageOrder = listOf(null, "en"),
            minAspect = 1.50,
            maxAspect = 2.00,
            allowOtherLanguages = true,
        ) ?: fallbackBackdropPath
        val bestLogoPath = pickBestImagePath(
            images?.optJSONArray("logos"),
            preferredLanguageOrder = listOf("en", null),
            minAspect = 0.0,
            maxAspect = Double.MAX_VALUE,
            allowOtherLanguages = false,
        )
        val resolvedLogoUrl = bestLogoPath?.let { "$LOGO_BASE$it" }
            ?: metahubLogoUrl(fallbackImdbId)
        return TmdbDetailsArtwork(
            heroPosterUrl = bestPosterPath?.let { "$HERO_POSTER_BASE$it" },
            heroBackdropUrl = bestBackdropPath?.let { "$BACKDROP_BASE$it" },
            logoUrl = resolvedLogoUrl,
        )
    }

    private fun pickBestImagePath(
        array: org.json.JSONArray?,
        preferredLanguageOrder: List<String?>,
        minAspect: Double,
        maxAspect: Double,
        allowOtherLanguages: Boolean,
    ): String? {
        if (array == null || array.length() == 0) return null
        var bestPath: String? = null
        var bestScore = Long.MIN_VALUE
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val path = item.optString("file_path").trim()
            if (path.isEmpty() || path == "null" || path.endsWith(".svg", ignoreCase = true)) continue
            val rawLang = if (item.isNull("iso_639_1")) null else item.optString("iso_639_1").trim().ifEmpty { null }
            val lang = rawLang?.takeUnless { it.equals("null", ignoreCase = true) }?.lowercase()
            val langIndex = preferredLanguageOrder.indexOf(lang)
            if (langIndex < 0 && !allowOtherLanguages) continue
            val langRank = if (langIndex >= 0) (preferredLanguageOrder.size - langIndex) else 0
            val aspect = item.optDouble("aspect_ratio", 0.0)
            val aspectFit = if (aspect in minAspect..maxAspect || aspect <= 0.0) 1 else 0
            val voteAvg = (item.optDouble("vote_average", 0.0).coerceIn(0.0, 10.0) * 100.0).toLong()
            val voteCount = item.optInt("vote_count", 0).coerceIn(0, 9999).toLong()
            val width = item.optInt("width", 0).coerceIn(0, 9999).toLong()
            val score = (langRank.toLong() * 1_000_000_000_000L) +
                (aspectFit.toLong() * 100_000_000_000L) +
                (voteAvg * 10_000_000L) +
                (voteCount * 10_000L) +
                width
            if (score > bestScore) {
                bestScore = score
                bestPath = path
            }
        }
        return bestPath
    }

    internal fun parseSeasonEpisodesJson(
        rawJson: String,
        fallbackSeasonNumber: Int,
    ): List<TmdbEpisodeDetails> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val array = root.optJSONArray("episodes") ?: return emptyList()
        val list = mutableListOf<TmdbEpisodeDetails>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val epNum = obj.optInt("episode_number", -1)
            if (epNum <= 0) continue
            val seasonNum = obj.optInt("season_number", fallbackSeasonNumber)
            val stillPath = obj.optString("still_path").takeIf { it.isNotBlank() && it != "null" }
            val runtime = obj.optInt("runtime", -1).takeIf { it > 0 }
            val voteAvg = obj.optDouble("vote_average", 0.0).takeIf { it > 0.0 }
            list.add(
                TmdbEpisodeDetails(
                    episodeNumber = epNum,
                    seasonNumber = seasonNum,
                    name = obj.optString("name").ifBlank { "Episode $epNum" },
                    overview = obj.optString("overview").takeIf { it.isNotBlank() },
                    airDate = obj.optString("air_date").takeIf { it.isNotBlank() },
                    stillUrl = stillPath?.let { "$STILL_BASE$it" },
                    runtimeMinutes = runtime,
                    voteAverage = voteAvg,
                ),
            )
        }
        return list
    }

    private fun parseSingleResultObject(
        obj: JSONObject,
        category: String,
        resolvedType: ContentType,
    ): StreamContent? {
        val idNum = obj.optInt("id", -1)
        if (idNum <= 0) return null
        val title = obj.optString("title").ifBlank { obj.optString("name") }.trim()
        if (title.isEmpty()) return null
        val posterPath = obj.optString("poster_path").takeIf { it.isNotBlank() && it != "null" }
        val backdropPath = obj.optString("backdrop_path").takeIf { it.isNotBlank() && it != "null" }
        val overview = obj.optString("overview").takeIf { it.isNotBlank() }
        val dateStr = obj.optString("release_date").ifBlank { obj.optString("first_air_date") }
        val year = dateStr.take(4).toIntOrNull()
        val voteAvg = obj.optDouble("vote_average", 0.0).takeIf { it > 0.0 }
        return StreamContent(
            id = "tmdb-${resolvedType.name.lowercase()}-$idNum",
            title = title,
            posterUrl = posterPath?.let { "$POSTER_BASE$it" },
            backdropUrl = backdropPath?.let { "$BACKDROP_BASE$it" },
            description = overview,
            contentType = resolvedType,
            sourceId = "tmdb",
            sourceName = "TMDB",
            category = category,
            releaseYear = year,
            rating = voteAvg,
            tmdbId = idNum,
            genres = parseGenreIds(obj),
            streamUrl = null,
        )
    }

    private fun parseRawGenreIds(obj: JSONObject): List<Int> {
        val arr = obj.optJSONArray("genre_ids") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val id = arr.optInt(i, -1)
                if (id > 0 && id !in this) add(id)
            }
        }
    }

    private fun parseGenreIds(obj: JSONObject): List<String> =
        parseRawGenreIds(obj).mapNotNull { genreNamesById[it] }.distinct()

    private fun parseGenres(root: JSONObject): List<String> {
        val arr = root.optJSONArray("genres") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val name = arr.optJSONObject(i)?.optString("name")?.trim().orEmpty()
                if (name.isNotEmpty()) add(name)
            }
        }
    }

    private fun parseCredits(root: JSONObject, isTv: Boolean): Pair<List<TmdbCastMember>, List<String>> {
        val credits = root.optJSONObject("credits")
        val castList = mutableListOf<TmdbCastMember>()
        val castArr = credits?.optJSONArray("cast")
        if (castArr != null) {
            val count = minOf(castArr.length(), 10)
            for (i in 0 until count) {
                val c = castArr.optJSONObject(i) ?: continue
                val name = c.optString("name").trim()
                if (name.isNotEmpty()) {
                    castList.add(
                        TmdbCastMember(
                            name = name,
                            character = c.optString("character").takeIf { it.isNotBlank() },
                        ),
                    )
                }
            }
        }

        val directorsOrCreators = mutableListOf<String>()
        if (isTv) {
            val createdBy = root.optJSONArray("created_by")
            if (createdBy != null) {
                for (i in 0 until minOf(createdBy.length(), 5)) {
                    val name = createdBy.optJSONObject(i)?.optString("name")?.trim().orEmpty()
                    if (name.isNotEmpty()) directorsOrCreators.add(name)
                }
            }
        } else {
            val crewArr = credits?.optJSONArray("crew")
            if (crewArr != null) {
                for (i in 0 until crewArr.length()) {
                    val c = crewArr.optJSONObject(i) ?: continue
                    if (c.optString("job").equals("Director", ignoreCase = true)) {
                        val name = c.optString("name").trim()
                        if (name.isNotEmpty()) directorsOrCreators.add(name)
                    }
                }
            }
        }
        return castList to directorsOrCreators.distinct()
    }

    private suspend fun <T> parseOffMain(block: () -> T): T =
        withContext(Dispatchers.Default) { block() }

    private fun apiKeyFingerprint(apiKey: String): String =
        "${apiKey.length}:${apiKey.hashCode().toString(16)}"

    private suspend fun fetchEndpoint(
        baseUrl: String,
        apiKey: String,
        category: String,
        forcedType: ContentType?,
        curation: TmdbCuration = TmdbCuration.NONE,
    ): TmdbFetchResult {
        val (json, error) = getJson(baseUrl, apiKey)
        if (json == null) return TmdbFetchResult(emptyList(), error)
        val items = parseOffMain { parseResultsJson(json, category, forcedType, curation) }
        return TmdbFetchResult(items, null)
    }

    private suspend fun fetchEndpointWithPagination(
        baseUrl: String,
        apiKey: String,
        category: String,
        forcedType: ContentType?,
        requestedPage: Int,
        curation: TmdbCuration = TmdbCuration.NONE,
    ): TmdbFetchResult {
        val (json, error) = getJson(baseUrl, apiKey)
        if (json == null) return TmdbFetchResult(emptyList(), error, page = requestedPage, totalPages = requestedPage)
        val (items, totalPages) = parseOffMain {
            val pages = runCatching { JSONObject(json).optInt("total_pages", requestedPage) }
                .getOrDefault(requestedPage)
                .coerceIn(1, 500)
            parseResultsJson(json, category, forcedType, curation) to pages
        }
        return TmdbFetchResult(
            items = items,
            errorMessage = null,
            page = requestedPage,
            totalPages = totalPages,
        )
    }

    private fun cacheKey(baseUrl: String, apiKey: String): String =
        "${apiKeyFingerprint(apiKey)}|$baseUrl"

    internal suspend fun getJson(baseUrl: String, apiKey: String): Pair<String?, String?> {
        val key = cacheKey(baseUrl, apiKey)
        while (true) {
            jsonCache.get(key)?.let { cached -> return cached to null }

            val deferred = CompletableDeferred<JsonFetchOutcome>()
            val existing = inFlightJson.putIfAbsent(key, deferred)
            if (existing != null) {
                val outcome = existing.await()
                // The request owner was cancelled (e.g. a short lookup timeout); retry as a new owner
                // instead of failing unrelated waiters with a synthetic error.
                if (outcome.cancelled) continue
                return outcome.body to outcome.error
            }

            return try {
                val outcome = fetchJson(baseUrl, apiKey)
                if (outcome.body != null) {
                    jsonCache.put(key, outcome.body)
                }
                deferred.complete(outcome)
                outcome.body to outcome.error
            } catch (e: CancellationException) {
                inFlightJson.remove(key, deferred)
                deferred.complete(JsonFetchOutcome(null, "Request cancelled.", cancelled = true))
                throw e
            } catch (e: Exception) {
                val reason = e.javaClass.simpleName
                val outcome = JsonFetchOutcome(
                    body = null,
                    error = "Could not reach api.themoviedb.org ($reason). Some ISPs block TMDB DNS — try setting Private DNS to dns.google or 1.1.1.1.",
                )
                inFlightJson.remove(key, deferred)
                deferred.complete(outcome)
                outcome.body to outcome.error
            } finally {
                inFlightJson.remove(key, deferred)
            }
        }
    }

    internal suspend fun fetchJson(baseUrl: String, apiKey: String): JsonFetchOutcome {
        val isBearerToken = apiKey.startsWith("eyJ") || apiKey.length > 40
        val finalUrl = if (isBearerToken) {
            baseUrl
        } else {
            val sep = if (baseUrl.contains('?')) "&" else "?"
            "$baseUrl${sep}api_key=${URLEncoder.encode(apiKey, "UTF-8")}"
        }
        val request = Request.Builder()
            .url(finalUrl)
            .header("Accept", "application/json")
            .header("User-Agent", "StreamFlow/1.0")
            .apply { if (isBearerToken) header("Authorization", "Bearer $apiKey") }
            .build()
        val call = jsonClient.newCall(request)
        return try {
            val response = suspendCancellableCoroutine<Response> { cont ->
                cont.invokeOnCancellation { runCatching { call.cancel() } }
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (cont.isActive) cont.resumeWithException(e)
                    }

                    override fun onResponse(call: Call, response: Response) {
                        if (cont.isActive) cont.resume(response) else response.close()
                    }
                })
            }
            @OptIn(InternalCoroutinesApi::class)
            val cancelHandle = coroutineContext[Job]?.invokeOnCompletion(
                onCancelling = true,
                invokeImmediately = true,
            ) { cause ->
                if (cause != null) runCatching { call.cancel() }
            }
            try {
                response.use { r ->
                    if (r.code !in 200..299) {
                        val hint = when (r.code) {
                            401 -> "TMDB rejected the configured API key (HTTP 401)."
                            else -> "TMDB returned HTTP ${r.code}."
                        }
                        return JsonFetchOutcome(null, hint)
                    }
                    val body = runInterruptible(Dispatchers.IO) {
                        InputStreamReader(r.body.byteStream(), Charsets.UTF_8).buffered().use { reader ->
                            val out = StringBuilder()
                            val buffer = CharArray(8192)
                            var total = 0
                            while (total < MAX_JSON_CHARS) {
                                val read = reader.read(buffer, 0, minOf(buffer.size, MAX_JSON_CHARS - total))
                                if (read < 0) break
                                out.append(buffer, 0, read)
                                total += read
                            }
                            out.toString()
                        }
                    }
                    JsonFetchOutcome(body, null)
                }
            } finally {
                cancelHandle?.dispose()
            }
        } catch (e: CancellationException) {
            runCatching { call.cancel() }
            throw e
        } catch (e: Exception) {
            coroutineContext.ensureActive()
            val reason = e.javaClass.simpleName
            JsonFetchOutcome(
                body = null,
                error = "Could not reach api.themoviedb.org ($reason). Some ISPs block TMDB DNS — try setting Private DNS to dns.google or 1.1.1.1.",
            )
        }
    }

    /** Test hook to clear in-memory JSON responses between unit tests. */
    internal fun clearCachesForTests() {
        jsonCache.clear()
        searchCache.clear()
        inFlightJson.clear()
        detailsArtworkCache.clear()
    }
}
