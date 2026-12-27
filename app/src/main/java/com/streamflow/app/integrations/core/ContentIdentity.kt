package com.streamflow.app.integrations.core

enum class IdentityContentType {
    MOVIE,
    TV,
    EPISODE,
}

fun ContentType.toIdentityType(): IdentityContentType = when (this) {
    ContentType.MOVIE, ContentType.LIVE_CHANNEL -> IdentityContentType.MOVIE
    ContentType.SERIES -> IdentityContentType.TV
    ContentType.EPISODE -> IdentityContentType.EPISODE
}

fun IdentityContentType.toContentType(): ContentType = when (this) {
    IdentityContentType.MOVIE -> ContentType.MOVIE
    IdentityContentType.TV -> ContentType.SERIES
    IdentityContentType.EPISODE -> ContentType.EPISODE
}

data class ContentIdentity(
    val imdbId: String? = null,
    val tmdbId: Int? = null,
    val contentType: IdentityContentType,
    val imdbEpisodeId: String? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val alternativeTitles: List<String> = emptyList(),
)

object ImdbIdParser {
    private val IMDB_REGEX = Regex("""^(?:tt)?(\d{5,10})$""", RegexOption.IGNORE_CASE)

    /**
     * Normalizes IMDb IDs such as "tt17048514", "TT17048514", or "17048514" into "tt17048514".
     * Returns null for blank or invalid inputs.
     */
    fun normalize(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val match = IMDB_REGEX.matchEntire(trimmed) ?: return null
        val digits = match.groupValues[1]
        return "tt$digits"
    }

    fun isValid(raw: String?): Boolean = normalize(raw) != null

    fun numericPart(raw: String?): String? {
        val normalized = normalize(raw) ?: return null
        return normalized.removePrefix("tt")
    }
}

/**
 * Deterministic content identity matching and merging:
 * 1. Match by TMDB ID (+ compatible contentType, and season/episode for EPISODE)
 * 2. Match by IMDb ID (+ compatible contentType)
 * 3. Fallback: exact normalized title + releaseYear + contentType
 * Never merges records solely because titles are similar without a matching year & type.
 */
object ContentIdentityMatcher {

    fun matches(a: StreamContent, b: StreamContent): Boolean {
        if (a.contentType != b.contentType) return false

        if (a.contentType == ContentType.EPISODE) {
            val sameEpisodeNumbers = a.seasonNumber != null &&
                b.seasonNumber != null &&
                a.seasonNumber == b.seasonNumber &&
                a.episodeNumber != null &&
                b.episodeNumber != null &&
                a.episodeNumber == b.episodeNumber
            val aEpImdb = ImdbIdParser.normalize(a.imdbEpisodeId)
            val bEpImdb = ImdbIdParser.normalize(b.imdbEpisodeId)
            if (aEpImdb != null && bEpImdb != null) return aEpImdb == bEpImdb
            if (!sameEpisodeNumbers) return false
        }

        val aTmdb = a.tmdbId?.takeIf { it > 0 }
        val bTmdb = b.tmdbId?.takeIf { it > 0 }
        if (aTmdb != null && bTmdb != null) {
            return aTmdb == bTmdb
        }

        val aImdb = ImdbIdParser.normalize(a.imdbId)
        val bImdb = ImdbIdParser.normalize(b.imdbId)
        if (aImdb != null && bImdb != null) {
            return aImdb == bImdb
        }

        val aYear = a.releaseYear?.takeIf { it > 1800 }
        val bYear = b.releaseYear?.takeIf { it > 1800 }
        if (aYear != null && bYear != null && aYear == bYear) {
            val normA = normalizeTitle(a.title)
            val normB = normalizeTitle(b.title)
            if (normA.isNotEmpty() && normA == normB) return true
            val altA = a.alternativeTitles.map(::normalizeTitle).toSet()
            val altB = b.alternativeTitles.map(::normalizeTitle).toSet()
            if (normA in altB || normB in altA) return true
        }

        return false
    }

    fun merge(primary: StreamContent, secondary: StreamContent): StreamContent {
        val mergedAlts = (primary.alternativeTitles + secondary.alternativeTitles + listOf(secondary.title))
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.equals(primary.title, ignoreCase = true) }
            .distinct()

        return primary.copy(
            posterUrl = primary.posterUrl ?: secondary.posterUrl,
            backdropUrl = primary.backdropUrl ?: secondary.backdropUrl,
            description = primary.description?.takeIf { it.isNotBlank() } ?: secondary.description,
            releaseYear = primary.releaseYear ?: secondary.releaseYear,
            rating = primary.rating ?: secondary.rating,
            imdbRating = primary.imdbRating ?: secondary.imdbRating,
            tmdbId = primary.tmdbId ?: secondary.tmdbId,
            imdbId = ImdbIdParser.normalize(primary.imdbId) ?: ImdbIdParser.normalize(secondary.imdbId),
            imdbEpisodeId = ImdbIdParser.normalize(primary.imdbEpisodeId)
                ?: ImdbIdParser.normalize(secondary.imdbEpisodeId),
            seasonNumber = primary.seasonNumber ?: secondary.seasonNumber,
            episodeNumber = primary.episodeNumber ?: secondary.episodeNumber,
            runtimeMinutes = primary.runtimeMinutes ?: secondary.runtimeMinutes,
            genres = primary.genres.ifEmpty { secondary.genres },
            alternativeTitles = mergedAlts,
            streamUrl = primary.streamUrl ?: secondary.streamUrl,
        )
    }

    fun deduplicate(items: List<StreamContent>): List<StreamContent> {
        if (items.size <= 1) return items
        val result = mutableListOf<StreamContent>()
        for (item in items) {
            val idx = result.indexOfFirst { existing -> matches(existing, item) }
            if (idx >= 0) {
                result[idx] = merge(result[idx], item)
            } else {
                result.add(item)
            }
        }
        return result
    }

    internal fun normalizeTitle(raw: String): String {
        return raw.lowercase()
            .replace(Regex("""[^a-z0-9\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }
}
