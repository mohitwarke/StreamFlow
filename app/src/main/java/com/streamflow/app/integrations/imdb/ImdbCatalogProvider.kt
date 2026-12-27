package com.streamflow.app.integrations.imdb

import com.streamflow.app.integrations.core.StreamContent

/**
 * Provider contract for IMDb catalogue discovery and ID lookup.
 * Supports pagination, bounded caching, and independent error handling so TMDB/VidSrc
 * remain unaffected if IMDb indexing is unconfigured or unreachable.
 */
interface ImdbCatalogProvider {
    suspend fun getTopRated(page: Int = 1): ImdbCatalogPage
    suspend fun search(query: String, page: Int = 1): ImdbCatalogPage
    suspend fun lookupByImdbId(imdbId: String): StreamContent?
    suspend fun enrichWithTmdb(item: StreamContent): StreamContent
}
