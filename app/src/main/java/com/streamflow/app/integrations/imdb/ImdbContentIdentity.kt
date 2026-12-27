package com.streamflow.app.integrations.imdb

import com.streamflow.app.integrations.core.ContentType
import com.streamflow.app.integrations.core.ImdbIdParser
import com.streamflow.app.integrations.core.StreamContent

/**
 * Documents the external IMDb public dataset tables supported by an optional external
 * indexing service. StreamFlow never embeds or parses full TSV datasets on the Android TV device
 * to respect the 2 GB RAM / 8 GB storage budget and IMDb dataset licensing.
 */
enum class ImdbDatasetTable(val filename: String) {
    TITLE_BASICS("title.basics.tsv.gz"),
    TITLE_AKAS("title.akas.tsv.gz"),
    TITLE_RATINGS("title.ratings.tsv.gz"),
    TITLE_EPISODE("title.episode.tsv.gz"),
    TITLE_CREW("title.crew.tsv.gz"),
    TITLE_PRINCIPALS("title.principals.tsv.gz"),
    NAME_BASICS("name.basics.tsv.gz"),
}

data class ImdbTitleRecord(
    val imdbId: String,
    val primaryTitle: String,
    val originalTitle: String? = null,
    val contentType: ContentType = ContentType.MOVIE,
    val releaseYear: Int? = null,
    val runtimeMinutes: Int? = null,
    val genres: List<String> = emptyList(),
    val averageRating: Double? = null,
    val numVotes: Int? = null,
    val alternativeTitles: List<String> = emptyList(),
    val tmdbId: Int? = null,
) {
    fun toStreamContent(category: String = "IMDb Top Rated"): StreamContent {
        val normalizedId = ImdbIdParser.normalize(imdbId) ?: imdbId
        return StreamContent(
            id = "imdb-$normalizedId",
            title = primaryTitle,
            contentType = contentType,
            sourceId = "imdb",
            sourceName = "IMDb",
            category = category,
            releaseYear = releaseYear,
            imdbRating = averageRating,
            tmdbId = tmdbId,
            imdbId = normalizedId,
            runtimeMinutes = runtimeMinutes,
            genres = genres,
            alternativeTitles = alternativeTitles,
        )
    }
}

data class ImdbCatalogPage(
    val items: List<StreamContent>,
    val page: Int,
    val hasNextPage: Boolean = false,
    val fromExternalIndexer: Boolean = false,
    val errorMessage: String? = null,
)
