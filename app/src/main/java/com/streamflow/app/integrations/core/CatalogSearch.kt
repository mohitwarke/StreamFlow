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

    /**
     * Returns typo-tolerant related matches ranked best-first when exact/substring search
     * returns nothing (e.g. "avngers" -> "Avengers", "interstelar" -> "Interstellar").
     */
    fun fuzzyMatches(
        rawQuery: String,
        items: List<StreamContent>,
        limit: Int = 18,
    ): List<StreamContent> {
        val normQuery = normalize(rawQuery)
        if (normQuery.length < 3 || items.isEmpty()) return emptyList()
        val compactQuery = compact(normQuery)
        val queryTokens = normQuery.split(' ').filter { it.length >= 2 }

        return items.mapNotNull { item ->
            val score = fuzzyScore(normQuery, compactQuery, queryTokens, item)
            if (score >= MIN_FUZZY_SCORE) item to score else null
        }
            .sortedByDescending { it.second }
            .take(limit)
            .map { it.first }
    }

    private fun fuzzyScore(
        normQuery: String,
        compactQuery: String,
        queryTokens: List<String>,
        item: StreamContent,
    ): Float {
        var best = textSimilarity(normQuery, compactQuery, queryTokens, normalize(item.title))
        for (alt in item.alternativeTitles) {
            val s = textSimilarity(normQuery, compactQuery, queryTokens, normalize(alt))
            if (s > best) best = s
        }
        return best
    }

    private fun textSimilarity(
        normQuery: String,
        compactQuery: String,
        queryTokens: List<String>,
        normTitle: String,
    ): Float {
        if (normTitle.isEmpty()) return 0f
        if (normTitle.contains(normQuery)) return 1f
        val compactTitle = compact(normTitle)
        if (compactTitle.contains(compactQuery)) return 0.96f

        val titleTokens = normTitle.split(' ').filter { it.length >= 2 }
        var score = 0f

        // Compare full compact strings when lengths are roughly comparable (handles single-word typos).
        val maxLen = maxOf(compactQuery.length, compactTitle.length)
        if (kotlin.math.abs(compactQuery.length - compactTitle.length) <= 4 && maxLen >= 4) {
            val dist = levenshtein(compactQuery, compactTitle)
            score = maxOf(score, 1f - dist.toFloat() / maxLen.toFloat())
        }

        // Compare each query token against single title tokens AND adjacent merged pairs
        // (so hyphenated/spaced names like "Spider-Man" match "spderman").
        if (queryTokens.isNotEmpty() && titleTokens.isNotEmpty()) {
            val candidates = ArrayList<String>(titleTokens.size * 2)
            candidates.addAll(titleTokens)
            for (i in 0 until titleTokens.lastIndex) {
                candidates.add(titleTokens[i] + titleTokens[i + 1])
            }
            var tokenSum = 0f
            for (qt in queryTokens) {
                var tokenBest = 0f
                for (tt in candidates) {
                    if (tt.startsWith(qt) || qt.startsWith(tt)) {
                        tokenBest = maxOf(tokenBest, 0.88f)
                    } else {
                        val len = maxOf(qt.length, tt.length)
                        val dist = levenshtein(qt, tt)
                        val maxAllowed = when {
                            len <= 4 -> 1
                            len <= 7 -> 2
                            else -> 3
                        }
                        if (dist <= maxAllowed) {
                            tokenBest = maxOf(tokenBest, 1f - dist.toFloat() / len.toFloat())
                        }
                    }
                }
                tokenSum += tokenBest
            }
            score = maxOf(score, tokenSum / queryTokens.size)
        }

        return score
    }

    /** Space-efficient Levenshtein distance (two rolling IntArrays, zero matrix allocation). */
    internal fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var prev = IntArray(b.length + 1) { it }
        var curr = IntArray(b.length + 1)
        for (i in a.indices) {
            curr[0] = i + 1
            val ca = a[i]
            for (j in b.indices) {
                val cost = if (ca == b[j]) 0 else 1
                curr[j + 1] = minOf(
                    curr[j] + 1,
                    prev[j + 1] + 1,
                    prev[j] + cost,
                )
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[b.length]
    }

    private const val MIN_FUZZY_SCORE = 0.58f
}
