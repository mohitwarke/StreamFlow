package com.streamflow.app.integrations.catalog

import com.streamflow.app.integrations.core.StreamContent

class CatalogProviderRegistry(
    private val providers: List<CatalogFeedProvider>,
) {
    suspend fun fetchAllFeeds(
        feeds: List<CatalogFeedType> = listOf(
            CatalogFeedType.LATEST_MOVIES,
            CatalogFeedType.RECENTLY_ADDED_MOVIES,
            CatalogFeedType.LATEST_TV,
            CatalogFeedType.LATEST_EPISODES,
        ),
        page: Int = 1,
    ): List<StreamContent> {
        val collected = mutableListOf<StreamContent>()
        for (provider in providers) {
            for (feed in feeds) {
                val result = try {
                    provider.fetchFeed(feed, page)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                if (result != null && result.items.isNotEmpty()) {
                    collected.addAll(result.items)
                }
            }
        }
        return collected
    }
}
