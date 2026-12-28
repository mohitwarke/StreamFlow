package com.streamflow.app.integrations.providers

import androidx.compose.runtime.Immutable
import com.streamflow.app.integrations.core.ContentType
import com.streamflow.app.integrations.core.ImdbIdParser
import com.streamflow.app.integrations.core.StreamContent
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class TmdbFetchResult(
    val items: List<StreamContent>,
    val errorMessage: String? = null,
)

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
)

/**
 * Lightweight, zero-extra-dependency TMDB v3 metadata client using HttpURLConnection + org.json.
 * Supports both TMDB v3 API keys and v4 Bearer Read Access Tokens.
 * Uses bounded w342 poster & w780 backdrop sizes so 2 GB RAM Android TVs stay smooth at 60 FPS.
 * API keys are supplied at runtime from local DataStore and never hardcoded in source control.
 */
object TmdbCatalogClient {

    private const val API_BASE = "https://api.themoviedb.org/3"
    private const val POSTER_BASE = "https://image.tmdb.org/t/p/w342"
    private const val BACKDROP_BASE = "https://image.tmdb.org/t/p/w780"
    private const val MAX_ITEMS_PER_ROW = 20

    private val movieGenreIdByCanonicalName: Map<String, Int> = mapOf(
        "Action" to 28,
        "Adventure" to 12,
        "Animation" to 16,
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

    private val tvGenreIdByCanonicalName: Map<String, Int> = mapOf(
        "Action" to 10759,
        "Adventure" to 10759,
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

    suspend fun fetchDiscoverRows(apiKey: String): TmdbFetchResult = coroutineScope {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) return@coroutineScope TmdbFetchResult(emptyList())

        val endpoints = listOf(
            // Core trending & multi-page Movies
            Triple("$API_BASE/trending/all/day?language=en-US&page=1", "Trending Today", null),
            Triple("$API_BASE/trending/tv/day?language=en-US&page=1", "Trending TV Shows", ContentType.SERIES),
            Triple("$API_BASE/movie/now_playing?language=en-US&page=1", "Now Playing", ContentType.MOVIE),
            Triple("$API_BASE/movie/popular?language=en-US&page=1", "Popular Movies", ContentType.MOVIE),
            Triple("$API_BASE/movie/popular?language=en-US&page=2", "Popular Movies", ContentType.MOVIE),
            Triple("$API_BASE/movie/top_rated?language=en-US&page=1", "Top Rated Movies", ContentType.MOVIE),
            Triple("$API_BASE/movie/top_rated?language=en-US&page=2", "Top Rated Movies", ContentType.MOVIE),
            // Core multi-page TV Series
            Triple("$API_BASE/tv/popular?language=en-US&page=1", "Popular TV Shows", ContentType.SERIES),
            Triple("$API_BASE/tv/popular?language=en-US&page=2", "Popular TV Shows", ContentType.SERIES),
            Triple("$API_BASE/tv/top_rated?language=en-US&page=1", "Top Rated TV Shows", ContentType.SERIES),
            Triple("$API_BASE/tv/top_rated?language=en-US&page=2", "Top Rated TV Shows", ContentType.SERIES),
            // Movie genres
            Triple("$API_BASE/discover/movie?language=en-US&sort_by=popularity.desc&with_genres=28&page=1", "Action & Adventure", ContentType.MOVIE),
            Triple("$API_BASE/discover/movie?language=en-US&sort_by=popularity.desc&with_genres=878&page=1", "Sci-Fi & Fantasy", ContentType.MOVIE),
            Triple("$API_BASE/discover/movie?language=en-US&sort_by=popularity.desc&with_genres=53&page=1", "Thriller & Mystery", ContentType.MOVIE),
            Triple("$API_BASE/discover/movie?language=en-US&sort_by=popularity.desc&with_genres=80&page=1", "Crime Movies", ContentType.MOVIE),
            Triple("$API_BASE/discover/movie?language=en-US&sort_by=popularity.desc&with_genres=18&page=1", "Drama Movies", ContentType.MOVIE),
            Triple("$API_BASE/discover/movie?language=en-US&sort_by=popularity.desc&with_genres=35&page=1", "Comedy", ContentType.MOVIE),
            Triple("$API_BASE/discover/movie?language=en-US&sort_by=popularity.desc&with_genres=27&page=1", "Horror Movies", ContentType.MOVIE),
            Triple("$API_BASE/discover/movie?language=en-US&sort_by=popularity.desc&with_genres=10749&page=1", "Romance", ContentType.MOVIE),
            Triple("$API_BASE/discover/movie?language=en-US&sort_by=popularity.desc&with_genres=10751&page=1", "Family Movies", ContentType.MOVIE),
            Triple("$API_BASE/discover/movie?language=en-US&sort_by=popularity.desc&with_genres=99&page=1", "Documentaries", ContentType.MOVIE),
            // TV Series genres
            Triple("$API_BASE/discover/tv?language=en-US&sort_by=popularity.desc&with_genres=10759&page=1", "Action & Adventure TV", ContentType.SERIES),
            Triple("$API_BASE/discover/tv?language=en-US&sort_by=popularity.desc&with_genres=10765&page=1", "Sci-Fi & Fantasy TV", ContentType.SERIES),
            Triple("$API_BASE/discover/tv?language=en-US&sort_by=popularity.desc&with_genres=18&page=1", "Drama Series", ContentType.SERIES),
            Triple("$API_BASE/discover/tv?language=en-US&sort_by=popularity.desc&with_genres=80&page=1", "Crime & Mystery TV", ContentType.SERIES),
            Triple("$API_BASE/discover/tv?language=en-US&sort_by=popularity.desc&with_genres=35&page=1", "Comedy Series", ContentType.SERIES),
            Triple("$API_BASE/discover/tv?language=en-US&sort_by=popularity.desc&with_genres=16&page=1", "Anime & Animation", ContentType.SERIES),
        )

        // Probe the first row first so a 401/DNS failure returns fast without stalling on many timeouts.
        val (firstUrl, firstCat, firstType) = endpoints.first()
        val firstResp = fetchEndpoint(firstUrl, cleanKey, firstCat, firstType)
        if (firstResp.items.isEmpty() && firstResp.errorMessage != null) {
            return@coroutineScope TmdbFetchResult(emptyList(), firstResp.errorMessage)
        }

        // Bounded concurrency keeps 2 GB RAM Android TVs smooth while filling every category.
        val semaphore = Semaphore(6)
        val rest = endpoints.drop(1).map { (endpoint, category, forcedType) ->
            async {
                semaphore.withPermit {
                    fetchEndpoint(endpoint, cleanKey, category, forcedType)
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
     * Fetches multiple pages of BOTH movies and TV series for a canonical Discover category
     * so clicking any genre tile populates a rich, deep catalog instead of only the home subset.
     */
    suspend fun fetchCategoryCatalog(
        apiKey: String,
        categoryName: String,
        pagesPerType: Int = 2,
    ): List<StreamContent> = coroutineScope {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) return@coroutineScope emptyList()
        val movieGenre = movieGenreIdByCanonicalName[categoryName]
        val tvGenre = tvGenreIdByCanonicalName[categoryName]
        if (movieGenre == null && tvGenre == null) return@coroutineScope emptyList()

        val requests = buildList {
            val safePages = pagesPerType.coerceIn(1, 3)
            if (movieGenre != null) {
                for (page in 1..safePages) {
                    add(Triple("$API_BASE/discover/movie?language=en-US&sort_by=popularity.desc&with_genres=$movieGenre&page=$page", categoryName, ContentType.MOVIE))
                }
            }
            if (tvGenre != null) {
                for (page in 1..safePages) {
                    add(Triple("$API_BASE/discover/tv?language=en-US&sort_by=popularity.desc&with_genres=$tvGenre&page=$page", categoryName, ContentType.SERIES))
                }
            }
        }

        val semaphore = Semaphore(4)
        requests.map { (url, cat, type) ->
            async {
                semaphore.withPermit {
                    fetchEndpoint(url, cleanKey, cat, type).items
                }
            }
        }.awaitAll().flatten().distinctBy { it.id }
    }

    suspend fun searchMulti(apiKey: String, query: String): List<StreamContent> {
        val cleanKey = apiKey.trim()
        val cleanQuery = query.trim()
        if (cleanKey.isEmpty() || cleanQuery.length < 2) return emptyList()
        val encoded = URLEncoder.encode(cleanQuery, "UTF-8")
        return fetchEndpoint(
            baseUrl = "$API_BASE/search/multi?language=en-US&include_adult=false&query=$encoded",
            apiKey = cleanKey,
            category = "TMDB Search Results",
            forcedType = null,
        ).items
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
            return parseResultsJson(json, "More Like This", forcedType)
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
        val typeSegment = if (contentType == ContentType.SERIES) "tv" else "movie"
        val (json, _) = getJson("$API_BASE/$typeSegment/$tmdbId/videos?language=en-US", cleanKey)
        return json?.let { parseYoutubeTrailerUrl(it) }
    }

    internal fun parseResultsJson(
        rawJson: String,
        category: String,
        forcedType: ContentType?,
    ): List<StreamContent> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val array = root.optJSONArray("results") ?: return emptyList()

        val items = mutableListOf<StreamContent>()
        val count = minOf(array.length(), MAX_ITEMS_PER_ROW)
        for (i in 0 until count) {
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
            val voteAvg = obj.optDouble("vote_average", 0.0).takeIf { it > 0.0 }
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
        var fallbackKey: String? = null
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            if (!obj.optString("site").equals("YouTube", ignoreCase = true)) continue
            val key = obj.optString("key").takeIf { it.isNotBlank() } ?: continue
            val type = obj.optString("type")
            if (type.equals("Trailer", ignoreCase = true)) {
                return "https://www.youtube.com/watch?v=$key"
            }
            if (fallbackKey == null && type.equals("Teaser", ignoreCase = true)) {
                fallbackKey = key
            }
        }
        return fallbackKey?.let { "https://www.youtube.com/watch?v=$it" }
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
        return json?.let { parseExternalIdsJson(it) }
    }

    suspend fun findByImdbId(
        apiKey: String,
        imdbId: String,
    ): StreamContent? {
        val cleanKey = apiKey.trim()
        val normalized = ImdbIdParser.normalize(imdbId) ?: return null
        if (cleanKey.isEmpty()) return null
        val (json, _) = getJson("$API_BASE/find/$normalized?external_source=imdb_id&language=en-US", cleanKey)
        return json?.let { parseFindByImdbJson(it, normalized) }
    }

    suspend fun fetchMovieDetails(
        apiKey: String,
        tmdbId: Int,
    ): TmdbContentDetails? {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty() || tmdbId <= 0) return null
        val (json, _) = getJson(
            "$API_BASE/movie/$tmdbId?language=en-US&append_to_response=external_ids,credits,videos",
            cleanKey,
        )
        return json?.let { parseMovieDetailsJson(it) }
    }

    suspend fun fetchTvDetails(
        apiKey: String,
        tmdbId: Int,
    ): TmdbContentDetails? {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty() || tmdbId <= 0) return null
        val (json, _) = getJson(
            "$API_BASE/tv/$tmdbId?language=en-US&append_to_response=external_ids,credits,videos",
            cleanKey,
        )
        return json?.let { parseTvDetailsJson(it) }
    }

    suspend fun fetchTvSeasonEpisodes(
        apiKey: String,
        tmdbId: Int,
        seasonNumber: Int,
    ): List<TmdbEpisodeDetails> {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty() || tmdbId <= 0 || seasonNumber < 0) return emptyList()
        val (json, _) = getJson("$API_BASE/tv/$tmdbId/season/$seasonNumber?language=en-US", cleanKey)
        return json?.let { parseSeasonEpisodesJson(it, seasonNumber) } ?: emptyList()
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
        val year = root.optString("release_date").take(4).toIntOrNull()
        val runtime = root.optInt("runtime", -1).takeIf { it > 0 }
        val voteAvg = root.optDouble("vote_average", 0.0).takeIf { it > 0.0 }
        val genres = parseGenres(root)
        val (cast, directors) = parseCredits(root, isTv = false)
        val trailerUrl = root.optJSONObject("videos")?.let { parseYoutubeTrailerUrl(it.toString()) }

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
        val year = root.optString("first_air_date").take(4).toIntOrNull()
        val epRuntimes = root.optJSONArray("episode_run_time")
        val runtime = if (epRuntimes != null && epRuntimes.length() > 0) {
            epRuntimes.optInt(0, -1).takeIf { it > 0 }
        } else {
            null
        }
        val voteAvg = root.optDouble("vote_average", 0.0).takeIf { it > 0.0 }
        val genres = parseGenres(root)
        val (cast, creators) = parseCredits(root, isTv = true)
        val trailerUrl = root.optJSONObject("videos")?.let { parseYoutubeTrailerUrl(it.toString()) }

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
        )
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
                    stillUrl = stillPath?.let { "$POSTER_BASE$it" },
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

    private fun parseGenreIds(obj: JSONObject): List<String> {
        val arr = obj.optJSONArray("genre_ids") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val id = arr.optInt(i, -1)
                genreNamesById[id]?.let { name ->
                    if (name !in this) add(name)
                }
            }
        }
    }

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

    private suspend fun fetchEndpoint(
        baseUrl: String,
        apiKey: String,
        category: String,
        forcedType: ContentType?,
    ): TmdbFetchResult {
        val (json, error) = getJson(baseUrl, apiKey)
        if (json == null) return TmdbFetchResult(emptyList(), error)
        return TmdbFetchResult(parseResultsJson(json, category, forcedType), null)
    }

    private suspend fun getJson(baseUrl: String, apiKey: String): Pair<String?, String?> =
        withContext(Dispatchers.IO) {
            val isBearerToken = apiKey.startsWith("eyJ") || apiKey.length > 40
            val finalUrl = if (isBearerToken) {
                baseUrl
            } else {
                val sep = if (baseUrl.contains('?')) "&" else "?"
                "$baseUrl${sep}api_key=${URLEncoder.encode(apiKey, "UTF-8")}"
            }

            var connection: HttpURLConnection? = null
            try {
                connection = (URL(finalUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8_000
                    readTimeout = 10_000
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("User-Agent", "StreamFlow/1.0")
                    if (isBearerToken) {
                        setRequestProperty("Authorization", "Bearer $apiKey")
                    }
                }
                val code = connection.responseCode
                if (code !in 200..299) {
                    val hint = when (code) {
                        401 -> "TMDB rejected the configured API key (HTTP 401)."
                        else -> "TMDB returned HTTP $code."
                    }
                    return@withContext null to hint
                }
                val body = BufferedReader(InputStreamReader(connection.inputStream)).use { reader ->
                    reader.readText()
                }
                body to null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val reason = e.javaClass.simpleName
                null to "Could not reach api.themoviedb.org ($reason). Some ISPs block TMDB DNS — try setting Private DNS to dns.google or 1.1.1.1."
            } finally {
                connection?.disconnect()
            }
        }
}
