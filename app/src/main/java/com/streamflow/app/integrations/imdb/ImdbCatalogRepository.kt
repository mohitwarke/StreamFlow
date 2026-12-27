package com.streamflow.app.integrations.imdb

import com.streamflow.app.integrations.core.StreamContent

class ImdbCatalogRepository(
    private val provider: ImdbCatalogProvider,
) {
    suspend fun getTopRated(page: Int = 1): ImdbCatalogPage = provider.getTopRated(page)

    suspend fun search(query: String, page: Int = 1): ImdbCatalogPage = provider.search(query, page)

    suspend fun lookupByImdbId(imdbId: String): StreamContent? = provider.lookupByImdbId(imdbId)

    suspend fun enrichWithTmdb(item: StreamContent): StreamContent = provider.enrichWithTmdb(item)
}
