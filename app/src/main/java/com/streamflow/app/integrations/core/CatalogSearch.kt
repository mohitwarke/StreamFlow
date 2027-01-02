package com.streamflow.app.integrations.core

import java.text.Normalizer
import java.util.Locale

/**
 * Shared, locale-independent catalog matching used by Discover and the Search tab.
 * Normalizes case, diacritics, punctuation, and whitespace so queries such as
 * "jujutsu kaisen" and "JUJUTSU KAISEN" always match each other, and understands
 * light type/genre intents such as "anime" or "series".
 */
object CatalogSearch {

    enum class QueryIntent {
        GENERIC,
        ANIME,
        SERIES,
        MOVIE,
        ANIME_SERIES,
        ANIME_MOVIE,
    }

    private val genreAliases: Map<String, String> = mapOf(
        "action" to "Action",
        "action adventure" to "Action & Adventure",
        "action and adventure" to "Action & Adventure",
        "adventure" to "Adventure",
        "adventures" to "Adventure",
        "animation" to "Animation",
        "animations" to "Animation",
        "anime" to "Anime",
        "animes" to "Anime",
        "anime series" to "Anime",
        "anime show" to "Anime",
        "anime shows" to "Anime",
        "anime movie" to "Anime",
        "anime movies" to "Anime",
        "anime film" to "Anime",
        "anime films" to "Anime",
        "comedy" to "Comedy",
        "comedies" to "Comedy",
        "crime" to "Crime",
        "documentary" to "Documentary",
        "documentaries" to "Documentary",
        "drama" to "Drama",
        "dramas" to "Drama",
        "family" to "Family",
        "kids" to "Family",
        "fantasy" to "Fantasy",
        "horror" to "Horror",
        "mystery" to "Mystery",
        "romance" to "Romance",
        "romantic" to "Romance",
        "science fiction" to "Sci-Fi",
        "sci fi" to "Sci-Fi",
        "scifi" to "Sci-Fi",
        "thriller" to "Thriller",
        "thrillers" to "Thriller",
        "war" to "War",
        "western" to "Western",
        "westerns" to "Western",
    )

    fun normalize(raw: String): String {
        if (raw.isBlank()) return ""
        val decomposed = Normalizer.normalize(raw, Normalizer.Form.NFKD)
        val out = StringBuilder(decomposed.length)
        for (ch in decomposed) {
            val type = Character.getType(ch)
            if (type == Character.NON_SPACING_MARK.toInt() ||
                type == Character.COMBINING_SPACING_MARK.toInt()
            ) {
                continue
            }
            if (ch.isLetterOrDigit()) {
                out.append(ch.lowercaseChar())
            } else if (out.isNotEmpty() && out.last() != ' ') {
                out.append(' ')
            }
        }
        return out.toString().trim()
    }

    /** Canonical TMDB category for an exact genre/alias query, or null for title searches. */
    fun canonicalGenre(raw: String): String? = genreAliases[normalize(raw)]

    fun queryIntent(raw: String): QueryIntent = when (normalize(raw)) {
        "anime", "animes" -> QueryIntent.ANIME
        "series", "tv", "tv series", "tv show", "tv shows", "show", "shows" -> QueryIntent.SERIES
        "movie", "movies", "film", "films" -> QueryIntent.MOVIE
        "anime series", "anime show", "anime shows" -> QueryIntent.ANIME_SERIES
        "anime movie", "anime movies", "anime film", "anime films" -> QueryIntent.ANIME_MOVIE
        else -> QueryIntent.GENERIC
    }

    fun matches(rawQuery: String, item: StreamContent): Boolean {
        val normalizedQuery = normalize(rawQuery)
        if (normalizedQuery.isEmpty()) return true
        return when (queryIntent(rawQuery)) {
            QueryIntent.ANIME -> isAnimeItem(item)
            QueryIntent.SERIES -> isSeriesItem(item)
            QueryIntent.MOVIE -> item.contentType == ContentType.MOVIE
            QueryIntent.ANIME_SERIES -> isAnimeItem(item) && isSeriesItem(item)
            QueryIntent.ANIME_MOVIE -> isAnimeItem(item) && item.contentType == ContentType.MOVIE
            QueryIntent.GENERIC -> matchesText(rawQuery, normalizedQuery, item)
        }
    }

    private fun isAnimeItem(item: StreamContent): Boolean =
        item.category.contains("anime", ignoreCase = true) ||
            item.genres.any { it.equals("Anime", ignoreCase = true) }

    private fun isSeriesItem(item: StreamContent): Boolean =
        item.contentType == ContentType.SERIES || item.contentType == ContentType.EPISODE

    private fun matchesText(rawQuery: String, normalizedQuery: String, item: StreamContent): Boolean {
        val cleanRaw = rawQuery.trim()
        if (cleanRaw.contains("test", ignoreCase = true) ||
            cleanRaw.contains("adaptive", ignoreCase = true) ||
            cleanRaw.contains("bipbop", ignoreCase = true)
        ) {
            if (item.category.equals("Adaptive Test Streams", ignoreCase = true)) return true
        }
        if (item.tmdbId?.toString() == cleanRaw) return true
        val imdb = ImdbIdParser.normalize(cleanRaw)
        if (imdb != null &&
            (ImdbIdParser.normalize(item.imdbId) == imdb ||
                ImdbIdParser.normalize(item.imdbEpisodeId) == imdb)
        ) {
            return true
        }

        val compactQuery = compact(normalizedQuery)
        fun fieldMatches(raw: String?): Boolean {
            if (raw.isNullOrBlank()) return false
            val normalizedField = normalize(raw)
            if (normalizedField.contains(normalizedQuery)) return true
            return compactQuery.isNotEmpty() && compact(normalizedField).contains(compactQuery)
        }

        return fieldMatches(item.title) ||
            fieldMatches(item.category) ||
            fieldMatches(item.sourceName) ||
            fieldMatches(item.imdbId) ||
            item.alternativeTitles.any(::fieldMatches) ||
            item.genres.any(::fieldMatches)
    }

    private fun compact(normalized: String): String =
        if (normalized.indexOf(' ') < 0) normalized else normalized.replace(" ", "")
}
