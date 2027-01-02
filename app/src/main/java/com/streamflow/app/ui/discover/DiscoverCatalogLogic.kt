package com.streamflow.app.ui.discover

import com.streamflow.app.integrations.core.CatalogSearch
import com.streamflow.app.integrations.core.ContentType
import com.streamflow.app.integrations.core.StreamContent
import com.streamflow.app.integrations.providers.TmdbCatalogClient

internal enum class DiscoverFilter(val label: String) {
    ALL("All"),
    WATCHLIST("Watchlist"),
    MOVIES("Movies"),
    SERIES("TV Shows"),
    LIVE("Live TV"),
}

private val MobileDiscoverTopBarOrder = listOf(
    DiscoverFilter.ALL,
    DiscoverFilter.MOVIES,
    DiscoverFilter.SERIES,
    DiscoverFilter.WATCHLIST,
    DiscoverFilter.LIVE,
)

/** Mobile puts the primary catalog pills first so they stay visible before horizontal scrolling kicks in. */
internal fun discoverTopBarFilters(isTv: Boolean): List<DiscoverFilter> =
    if (isTv) DiscoverFilter.entries else MobileDiscoverTopBarOrder

internal val DiscoverShelfOrder: List<String> = listOf(
    "Trending Today",
    "Trending Movies This Week",
    "Trending TV Shows",
    "Now Playing",
    "New Releases",
    "Latest Movies",
    "Popular Movies",
    "Box Office Hits",
    "Top Rated Movies",
    "IMDb Top Rated",
    "Critically Acclaimed",
    "Hidden Gems",
    "Recently Added",
    "Popular TV Shows",
    "On Netflix",
    "On Prime Video",
    "On Apple TV+",
    "On Disney+",
    "On Max",
    "On Hulu",
    "On Crunchyroll",
    "Anime Series",
    "Korean Dramas",
    "Bollywood & Hindi",
    "Top Rated TV Shows",
    "Latest TV Shows",
    "New TV Shows",
    "Action & Adventure",
    "Sci-Fi & Fantasy",
    "Thriller & Mystery",
    "Crime Movies",
    "Drama Movies",
    "Comedy",
    "Horror Movies",
    "Romance",
    "Family Movies",
    "Documentaries",
    "Animated Movies",
    "Anime Movies",
    "Classic Movies",
    "Action & Adventure TV",
    "Sci-Fi & Fantasy TV",
    "Drama Series",
    "Crime & Mystery TV",
    "Comedy Series",
    "Anime & Animation",
)

// Shelves preferred for the full-bleed Hero so it showcases current/popular titles instead of
// whatever happens to have the highest rating in an obscure genre row.
private val HeroPreferredShelves = listOf(
    "Trending Today",
    "Trending Movies This Week",
    "Trending TV Shows",
    "Now Playing",
    "New Releases",
    "Popular Movies",
    "Box Office Hits",
    "Popular TV Shows",
    "Top Rated Movies",
    "Top Rated TV Shows",
)

private val HomeHiddenShelfNames = setOf("Adaptive Test Streams", "Open Cinema", "Latest Episodes")
// Dedicated OTT platform shelves deduplicate only within themselves so flagship hits stay visible
// on their platform row even when they also appear in Trending Today or Popular.
private val OttPlatformShelfNames = setOf(
    "On Netflix",
    "On Prime Video",
    "On Apple TV+",
    "On Disney+",
    "On Max",
    "On Hulu",
    "On Crunchyroll",
)
private const val MIN_HOME_SHELF_ITEMS = 4

// Canonical genres shown as home category chips, ordered by popularity/discovery priority.
private val CanonicalHomeGenres = listOf(
    "Action", "Thriller", "Sci-Fi", "Comedy", "Drama", "Crime", "Mystery",
    "Adventure", "Animation", "Anime", "Romance", "Horror", "Fantasy",
    "Family", "Documentary", "War", "Western",
)

// Maps TMDB genre names and curated row labels to canonical home genre tags.
private val GenreAliasMap: Map<String, List<String>> = mapOf(
    "science fiction" to listOf("Sci-Fi"),
    "sci-fi" to listOf("Sci-Fi"),
    "sci fi" to listOf("Sci-Fi"),
    "sci-fi & fantasy" to listOf("Sci-Fi", "Fantasy"),
    "action & adventure" to listOf("Action", "Adventure"),
    "thriller & mystery" to listOf("Thriller", "Mystery"),
    "anime & animation" to listOf("Anime", "Animation"),
    "documentaries" to listOf("Documentary"),
    "documentary" to listOf("Documentary"),
    "kids" to listOf("Family"),
    "war & politics" to listOf("War"),
)

internal fun discoverHomeGenreTags(item: StreamContent): Set<String> {
    val tags = linkedSetOf<String>()
    fun addTag(raw: String) {
        val clean = raw.trim()
        if (clean.isEmpty()) return
        val lower = clean.lowercase()
        GenreAliasMap[lower]?.let { mapped ->
            tags.addAll(mapped)
            return
        }
        CanonicalHomeGenres.firstOrNull { it.equals(clean, ignoreCase = true) }?.let { tags.add(it) }
    }
    item.genres.forEach(::addTag)
    addTag(item.category)
    // Keyword fallback for curated/scraper row labels like "Latest Action Movies".
    val categoryLower = item.category.lowercase()
    if (categoryLower.isNotBlank()) {
        CanonicalHomeGenres.forEach { genre ->
            if (categoryLower.contains(genre.lowercase())) tags.add(genre)
        }
        if (categoryLower.contains("science fiction")) tags.add("Sci-Fi")
        if (categoryLower.contains("anime")) tags.add("Anime")
        if (categoryLower.contains("documentar")) tags.add("Documentary")
    }
    return tags
}

internal fun computeDiscoverGenres(
    catalog: List<StreamContent>,
    selectedFilter: DiscoverFilter,
    hasTmdbKey: Boolean,
    genreTagsById: Map<String, Set<String>>,
): List<String> {
    if (selectedFilter == DiscoverFilter.WATCHLIST || selectedFilter == DiscoverFilter.LIVE) {
        return emptyList()
    }
    val activeContentTypeFilter: ContentType? = when (selectedFilter) {
        DiscoverFilter.MOVIES -> ContentType.MOVIE
        DiscoverFilter.SERIES -> ContentType.SERIES
        DiscoverFilter.LIVE -> ContentType.LIVE_CHANNEL
        DiscoverFilter.ALL, DiscoverFilter.WATCHLIST -> null
    }
    val hidden = setOf("Adaptive Test Streams", "Open Cinema")
    val counts = mutableMapOf<String, Int>()
    catalog.forEach { item ->
        if (item.category in hidden) return@forEach
        val matchesFilter = when (selectedFilter) {
            DiscoverFilter.MOVIES -> item.contentType == ContentType.MOVIE
            DiscoverFilter.SERIES -> item.contentType == ContentType.SERIES || item.contentType == ContentType.EPISODE
            else -> true
        }
        if (!matchesFilter) return@forEach
        (genreTagsById[item.id] ?: emptySet()).forEach { tag ->
            counts[tag] = (counts[tag] ?: 0) + 1
        }
    }
    return TmdbCatalogClient.supportedGenres(activeContentTypeFilter)
        .filter { genre -> hasTmdbKey || (counts[genre] ?: 0) > 0 }
}

internal fun filterDiscoverItems(
    catalog: List<StreamContent>,
    watchlist: List<StreamContent>,
    tmdbSearchResults: List<StreamContent>,
    remoteCategoryItems: List<StreamContent>,
    searchQuery: String,
    selectedFilter: DiscoverFilter,
    selectedCategoryName: String?,
    genreTagsById: Map<String, Set<String>>,
    isLoadingCategory: Boolean,
): List<StreamContent> {
    val q = searchQuery.trim()
    val showAdaptiveTestStreams = q.contains("test", ignoreCase = true) ||
        q.contains("adaptive", ignoreCase = true) ||
        q.contains("bipbop", ignoreCase = true)
    val showOpenCinema = q.contains("open cinema", ignoreCase = true) ||
        (q.contains("open", ignoreCase = true) && q.contains("cinema", ignoreCase = true))
    val isVisibleBuiltIn: (StreamContent) -> Boolean = { item ->
        when {
            item.category.equals("Adaptive Test Streams", ignoreCase = true) -> showAdaptiveTestStreams
            item.category.equals("Open Cinema", ignoreCase = true) -> showOpenCinema
            else -> true
        }
    }

    val base = when (selectedFilter) {
        DiscoverFilter.ALL -> catalog.filter(isVisibleBuiltIn)
        DiscoverFilter.WATCHLIST -> watchlist
        DiscoverFilter.MOVIES -> catalog.filter {
            isVisibleBuiltIn(it) && it.contentType == ContentType.MOVIE
        }
        DiscoverFilter.SERIES -> catalog.filter {
            isVisibleBuiltIn(it) &&
                (it.contentType == ContentType.SERIES || it.contentType == ContentType.EPISODE)
        }
        DiscoverFilter.LIVE -> catalog.filter {
            isVisibleBuiltIn(it) && it.contentType == ContentType.LIVE_CHANNEL
        }
    }
    val localMatches = if (q.isEmpty()) {
        base
    } else {
        base.filter { CatalogSearch.matches(q, it) }
    }
    val remoteForQuery = if (q.length >= 2) {
        val intentFiltered = if (CatalogSearch.queryIntent(q) == CatalogSearch.QueryIntent.GENERIC) {
            tmdbSearchResults
        } else {
            tmdbSearchResults.filter { CatalogSearch.matches(q, it) }
        }
        when (selectedFilter) {
            DiscoverFilter.ALL -> intentFiltered
            DiscoverFilter.MOVIES -> intentFiltered.filter { it.contentType == ContentType.MOVIE }
            DiscoverFilter.SERIES -> intentFiltered.filter {
                it.contentType == ContentType.SERIES || it.contentType == ContentType.EPISODE
            }
            DiscoverFilter.LIVE -> intentFiltered.filter { it.contentType == ContentType.LIVE_CHANNEL }
            DiscoverFilter.WATCHLIST -> emptyList()
        }
    } else {
        emptyList()
    }
    val combined = if (remoteForQuery.isNotEmpty()) {
        remoteForQuery + localMatches
    } else {
        localMatches
    }
    return if (selectedCategoryName != null && q.isEmpty()) {
        val remoteFiltered = when (selectedFilter) {
            DiscoverFilter.MOVIES -> remoteCategoryItems.filter { it.contentType == ContentType.MOVIE }
            DiscoverFilter.SERIES -> remoteCategoryItems.filter {
                it.contentType == ContentType.SERIES || it.contentType == ContentType.EPISODE
            }
            DiscoverFilter.WATCHLIST -> emptyList()
            DiscoverFilter.LIVE -> emptyList()
            DiscoverFilter.ALL -> remoteCategoryItems
        }
        val localInCategory = if (isLoadingCategory) {
            emptyList()
        } else {
            combined.filter { item ->
                val tags = genreTagsById[item.id] ?: discoverHomeGenreTags(item)
                selectedCategoryName in tags
            }
        }
        (remoteFiltered + localInCategory).distinctBy { TmdbCatalogClient.stableContentKey(it) }
    } else if (q.isNotEmpty()) {
        combined.distinctBy { TmdbCatalogClient.stableContentKey(it) }
    } else {
        // Keep full multi-row Movies & TV Shows shelves rich; NativePosterCarousel deduplicates per shelf.
        combined
    }
}

internal fun buildDiscoverSearchSuggestions(
    searchQuery: String,
    tmdbSearchResults: List<StreamContent>,
    filteredItems: List<StreamContent>,
): List<StreamContent> {
    val q = searchQuery.trim()
    if (q.length < 2) return emptyList()
    return (tmdbSearchResults + filteredItems)
        .distinctBy { it.tmdbId?.takeIf { id -> id > 0 }?.let { id -> "${it.contentType.name}-$id" } ?: it.id }
        .take(6)
}

internal fun buildDiscoverGroupedCategories(
    filteredItems: List<StreamContent>,
    selectedCategoryName: String?,
    searchQuery: String,
): List<Pair<String, List<StreamContent>>> {
    return if (selectedCategoryName != null && searchQuery.isBlank()) {
        if (filteredItems.isEmpty()) emptyList() else listOf(selectedCategoryName to filteredItems)
    } else {
        filteredItems
            .groupBy { it.category.ifBlank { "Featured" } }
            .map { it.key to it.value }
            .sortedWith(
                compareBy<Pair<String, List<StreamContent>>> { (name, _) ->
                    val idx = DiscoverShelfOrder.indexOf(name)
                    if (idx >= 0) idx else DiscoverShelfOrder.size
                }.thenBy { it.first },
            )
    }
}

/**
 * Homepage-only shelf curation: drops episode/special rows, posterless cards, titles already
 * shown in a higher-priority shelf, and shelves left with too few titles to feel intentional.
 * Falls back to the raw shelves when nothing survives (e.g. no TMDB key / posterless sources).
 */
internal fun curateDiscoverHomeShelves(
    grouped: List<Pair<String, List<StreamContent>>>,
): List<Pair<String, List<StreamContent>>> {
    val seenKeys = HashSet<String>()
    val curated = ArrayList<Pair<String, List<StreamContent>>>(grouped.size)
    for ((title, items) in grouped) {
        if (title in HomeHiddenShelfNames) continue
        val isOttShelf = title in OttPlatformShelfNames
        val shelfKeys = HashSet<String>()
        val unique = items.filter { item ->
            if (item.contentType == ContentType.EPISODE) return@filter false
            if (item.posterUrl.isNullOrBlank()) return@filter false
            val key = TmdbCatalogClient.stableContentKey(item)
            val alreadySeenGlobally = !isOttShelf && key in seenKeys
            !alreadySeenGlobally && shelfKeys.add(key)
        }
        if (unique.size >= MIN_HOME_SHELF_ITEMS) {
            if (!isOttShelf) seenKeys.addAll(shelfKeys)
            curated.add(title to unique)
        }
    }
    if (curated.isNotEmpty()) return curated
    return grouped.filter { it.first != "Adaptive Test Streams" && it.first != "Open Cinema" }
}

/**
 * Selects Hero slides: personalized picks first, then current/popular shelves (max 2 per shelf),
 * then a rating fallback. Avoids rating-only selection surfacing obscure high-rated titles.
 */
internal fun selectDiscoverHeroItems(
    catalog: List<StreamContent>,
    recommended: List<StreamContent>,
    limit: Int = 6,
    minRating: Double = 6.0,
): List<StreamContent> {
    if (limit <= 0) return emptyList()
    val selected = LinkedHashMap<String, StreamContent>()
    fun consider(item: StreamContent): Boolean {
        if (selected.size >= limit) return false
        if (item.contentType == ContentType.EPISODE || item.contentType == ContentType.LIVE_CHANNEL) return false
        if (item.backdropUrl.isNullOrBlank()) return false
        val rating = item.rating
        if (rating != null && rating < minRating) return false
        val key = TmdbCatalogClient.stableContentKey(item)
        if (key in selected) return false
        selected[key] = item
        return true
    }

    var recommendedAccepted = 0
    for (item in recommended) {
        if (consider(item)) {
            recommendedAccepted++
            if (recommendedAccepted >= 2) break
        }
    }

    if (selected.size < limit) {
        val byCategory = catalog.groupBy { it.category }
        // First pass keeps the Hero varied (max 2 slides per current/popular shelf).
        for (shelf in HeroPreferredShelves) {
            var acceptedFromShelf = 0
            for (item in byCategory[shelf].orEmpty()) {
                if (consider(item)) {
                    acceptedFromShelf++
                    if (acceptedFromShelf >= 2) break
                }
            }
            if (selected.size >= limit) break
        }
        // Second pass backfills from those same shelves before touching rating-only fallbacks.
        if (selected.size < limit) {
            for (shelf in HeroPreferredShelves) {
                for (item in byCategory[shelf].orEmpty()) {
                    consider(item)
                    if (selected.size >= limit) break
                }
                if (selected.size >= limit) break
            }
        }
    }

    if (selected.size < limit) {
        val pool = (recommended + catalog)
            .asSequence()
            .filter { !it.backdropUrl.isNullOrBlank() }
            .sortedByDescending { it.rating ?: 0.0 }
        for (item in pool) {
            consider(item)
            if (selected.size >= limit) break
        }
    }
    return selected.values.toList()
}

internal fun formatMinutesSeconds(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    return if (h > 0L) "${h}h ${m}m" else "${m}m"
}

/** Maps a virtual looping pager page to its logical Hero item index (safe for negative pages). */
internal fun heroLogicalIndex(virtualPage: Int, itemCount: Int): Int =
    if (itemCount <= 0) 0 else ((virtualPage % itemCount) + itemCount) % itemCount

/** Initial virtual page that starts near the middle of the looping range on logical slide 0. */
internal fun heroInitialVirtualPage(itemCount: Int): Int =
    if (itemCount > 1) (1_000 / itemCount) * itemCount else 0

/** Next virtual page for auto-advance, wrapping seamlessly back to [initialPage] at the end. */
internal fun nextHeroVirtualPage(currentPage: Int, pageCount: Int, initialPage: Int): Int =
    if (currentPage + 1 < pageCount) currentPage + 1 else initialPage
