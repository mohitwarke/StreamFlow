package com.streamflow.app.integrations.catalog

enum class CatalogFeedType(val displayTitle: String) {
    LATEST_MOVIES("Latest Movies"),
    RECENTLY_ADDED_MOVIES("Recently Added"),
    LATEST_TV("Latest TV Shows"),
    RECENTLY_ADDED_TV("Recently Added TV"),
    LATEST_EPISODES("Latest Episodes"),
}

interface CatalogFeedProvider {
    val providerId: String
    val displayName: String
    suspend fun fetchFeed(feedType: CatalogFeedType, page: Int = 1): CatalogFeedResult
}
