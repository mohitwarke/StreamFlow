package com.streamflow.app.integrations.catalog

import com.streamflow.app.integrations.core.ContentIdentityMatcher
import com.streamflow.app.integrations.core.StreamContent

/**
 * Merges and deduplicates catalogue items across independent providers (TMDB, IMDb, VidSrc,
 * Open Cinema, M3U) using [ContentIdentityMatcher] while preserving category grouping.
 */
object CatalogMerger {

    fun mergeByCategory(vararg lists: List<StreamContent>): List<StreamContent> {
        val all = lists.flatMap { it }
        if (all.isEmpty()) return emptyList()

        // Deduplicate within each category first, and also enrich metadata across categories
        // using a global identity index without collapsing distinct Discover rows.
        val enrichedByIdentity = ContentIdentityMatcher.deduplicate(all)
        val result = mutableListOf<StreamContent>()
        for (item in all) {
            val match = enrichedByIdentity.firstOrNull { ContentIdentityMatcher.matches(it, item) }
            val enriched = if (match != null) {
                ContentIdentityMatcher.merge(item, match).copy(
                    id = item.id,
                    category = item.category,
                    sourceId = item.sourceId,
                    sourceName = item.sourceName,
                )
            } else {
                item
            }
            val dupInSameCategory = result.indexOfFirst { existing ->
                existing.category == enriched.category && ContentIdentityMatcher.matches(existing, enriched)
            }
            if (dupInSameCategory >= 0) {
                result[dupInSameCategory] = ContentIdentityMatcher.merge(result[dupInSameCategory], enriched)
            } else {
                result.add(enriched)
            }
        }
        return result
    }
}
