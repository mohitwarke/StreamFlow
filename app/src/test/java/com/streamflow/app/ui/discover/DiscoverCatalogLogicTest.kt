package com.streamflow.app.ui.discover

import com.streamflow.app.integrations.core.ContentType
import com.streamflow.app.integrations.core.StreamContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoverCatalogLogicTest {

    private fun item(
        id: String,
        title: String = id,
        category: String = "Popular Movies",
        contentType: ContentType = ContentType.MOVIE,
        tmdbId: Int? = null,
        genres: List<String> = emptyList(),
    ) = StreamContent(
        id = id,
        title = title,
        category = category,
        contentType = contentType,
        sourceId = "tmdb",
        sourceName = "TMDB",
        tmdbId = tmdbId,
        genres = genres,
    )

    @Test
    fun homeGenreTagsMapAliasesAndCategoryKeywords() {
        val tags = discoverHomeGenreTags(
            item(
                id = "1",
                category = "Latest Thriller Movies",
                genres = listOf("Science Fiction", "Action & Adventure", "Documentary"),
            ),
        )
        assertTrue(tags.containsAll(setOf("Sci-Fi", "Action", "Adventure", "Thriller", "Documentary")))
    }

    @Test
    fun filterHidesBuiltInShelvesUnlessSearched() {
        val catalog = listOf(
            item("cinema", title = "Open Cinema", category = "Open Cinema"),
            item("adaptive", title = "Adaptive", category = "Adaptive Test Streams"),
            item("movie", title = "Interstellar", category = "Popular Movies"),
        )

        val home = filterDiscoverItems(
            catalog = catalog,
            watchlist = emptyList(),
            tmdbSearchResults = emptyList(),
            remoteCategoryItems = emptyList(),
            searchQuery = "",
            selectedFilter = DiscoverFilter.ALL,
            selectedCategoryName = null,
            genreTagsById = emptyMap(),
            isLoadingCategory = false,
        )
        assertEquals(listOf("movie"), home.map { it.id })

        val testSearch = filterDiscoverItems(
            catalog = catalog,
            watchlist = emptyList(),
            tmdbSearchResults = emptyList(),
            remoteCategoryItems = emptyList(),
            searchQuery = "test",
            selectedFilter = DiscoverFilter.ALL,
            selectedCategoryName = null,
            genreTagsById = emptyMap(),
            isLoadingCategory = false,
        )
        assertEquals(listOf("adaptive"), testSearch.map { it.id })

        val cinemaSearch = filterDiscoverItems(
            catalog = catalog,
            watchlist = emptyList(),
            tmdbSearchResults = emptyList(),
            remoteCategoryItems = emptyList(),
            searchQuery = "open cinema",
            selectedFilter = DiscoverFilter.ALL,
            selectedCategoryName = null,
            genreTagsById = emptyMap(),
            isLoadingCategory = false,
        )
        assertEquals(listOf("cinema"), cinemaSearch.map { it.id })
    }

    @Test
    fun filterAppliesContentTypeAndWatchlistFilters() {
        val movie = item("movie", contentType = ContentType.MOVIE)
        val series = item("series", contentType = ContentType.SERIES)
        val episode = item("episode", contentType = ContentType.EPISODE)
        val live = item("live", contentType = ContentType.LIVE_CHANNEL)
        val catalog = listOf(movie, series, episode, live)

        fun ids(filter: DiscoverFilter) = filterDiscoverItems(
            catalog = catalog,
            watchlist = listOf(movie),
            tmdbSearchResults = emptyList(),
            remoteCategoryItems = emptyList(),
            searchQuery = "",
            selectedFilter = filter,
            selectedCategoryName = null,
            genreTagsById = emptyMap(),
            isLoadingCategory = false,
        ).map { it.id }

        assertEquals(listOf("movie"), ids(DiscoverFilter.MOVIES))
        assertEquals(listOf("series", "episode"), ids(DiscoverFilter.SERIES))
        assertEquals(listOf("live"), ids(DiscoverFilter.LIVE))
        assertEquals(listOf("movie"), ids(DiscoverFilter.WATCHLIST))
    }

    @Test
    fun categoryFilterCombinesRemoteAndLocalAndDeduplicates() {
        val remote = item("remote", title = "Remote Action", tmdbId = 10)
        val local = item("local", title = "Local Action", tmdbId = 20, genres = listOf("Action"))
        val duplicate = local.copy(id = "local-dup")
        val tags = mapOf(
            local.id to setOf("Action"),
            duplicate.id to setOf("Action"),
        )

        val merged = filterDiscoverItems(
            catalog = listOf(local, duplicate),
            watchlist = emptyList(),
            tmdbSearchResults = emptyList(),
            remoteCategoryItems = listOf(remote),
            searchQuery = "",
            selectedFilter = DiscoverFilter.ALL,
            selectedCategoryName = "Action",
            genreTagsById = tags,
            isLoadingCategory = false,
        )
        assertEquals(listOf("remote", "local"), merged.map { it.id })

        val loading = filterDiscoverItems(
            catalog = listOf(local),
            watchlist = emptyList(),
            tmdbSearchResults = emptyList(),
            remoteCategoryItems = listOf(remote),
            searchQuery = "",
            selectedFilter = DiscoverFilter.ALL,
            selectedCategoryName = "Action",
            genreTagsById = tags,
            isLoadingCategory = true,
        )
        assertEquals(listOf("remote"), loading.map { it.id })
    }

    @Test
    fun searchMergesTmdbResultsAndLocalMatchesWithDistinctKeys() {
        val local = item("local", title = "Dune", tmdbId = 438631)
        val remote = item("remote", title = "Dune Part Two", tmdbId = 693134)
        val duplicateRemote = item("remote-dup", title = "Dune Duplicate", tmdbId = 693134)

        val results = filterDiscoverItems(
            catalog = listOf(local),
            watchlist = emptyList(),
            tmdbSearchResults = listOf(remote, duplicateRemote),
            remoteCategoryItems = emptyList(),
            searchQuery = "dune",
            selectedFilter = DiscoverFilter.ALL,
            selectedCategoryName = null,
            genreTagsById = emptyMap(),
            isLoadingCategory = false,
        )
        assertEquals(listOf("remote", "local"), results.map { it.id })
    }

    @Test
    fun searchSuggestionsCapAndDeduplicate() {
        val tmdb = (1..7).map { index -> item("tmdb-$index", tmdbId = index) }
        val local = listOf(item("local-1", tmdbId = 1), item("local-2"))
        val suggestions = buildDiscoverSearchSuggestions(
            searchQuery = "a",
            tmdbSearchResults = tmdb,
            filteredItems = local,
        )
        assertTrue(suggestions.isEmpty())

        val capped = buildDiscoverSearchSuggestions(
            searchQuery = "ab",
            tmdbSearchResults = tmdb,
            filteredItems = local,
        )
        assertEquals(6, capped.size)
        assertEquals(listOf(1, 2, 3, 4, 5, 6), capped.map { it.tmdbId })
    }

    @Test
    fun groupedCategoriesUseSelectedCategoryOrShelfOrder() {
        val comedy = item("comedy", category = "Comedy")
        val trending = item("trending", category = "Trending Today")
        val custom = item("custom", category = "")

        val grouped = buildDiscoverGroupedCategories(
            filteredItems = listOf(comedy, trending, custom),
            selectedCategoryName = null,
            searchQuery = "",
        )
        assertEquals(listOf("Trending Today", "Comedy", "Featured"), grouped.map { it.first })

        val selected = buildDiscoverGroupedCategories(
            filteredItems = listOf(comedy),
            selectedCategoryName = "Comedy",
            searchQuery = "",
        )
        assertEquals(1, selected.size)
        assertEquals("Comedy", selected.first().first)
        assertTrue(
            buildDiscoverGroupedCategories(
                filteredItems = emptyList(),
                selectedCategoryName = "Comedy",
                searchQuery = "",
            ).isEmpty(),
        )
    }

    @Test
    fun genresAreComputedFromCatalogTagsAndFilteredByType() {
        val movie = item(
            id = "movie",
            contentType = ContentType.MOVIE,
            genres = listOf("Action", "Horror"),
        )
        val series = item(
            id = "series",
            contentType = ContentType.SERIES,
            genres = listOf("Comedy"),
        )
        val catalog = listOf(movie, series)
        val tags = catalog.associate { it.id to discoverHomeGenreTags(it) }

        val allWithoutKey = computeDiscoverGenres(catalog, DiscoverFilter.ALL, false, tags)
        assertTrue("Action" in allWithoutKey)
        assertTrue("Horror" in allWithoutKey)
        assertTrue("Comedy" in allWithoutKey)
        assertFalse("Romance" in allWithoutKey)

        val moviesOnly = computeDiscoverGenres(catalog, DiscoverFilter.MOVIES, false, tags)
        assertTrue("Action" in moviesOnly)
        assertFalse("Comedy" in moviesOnly)

        val withKey = computeDiscoverGenres(catalog, DiscoverFilter.MOVIES, true, tags)
        assertEquals(17, withKey.size) // all 18 canonical genres minus combined "Action & Adventure"
        assertTrue(computeDiscoverGenres(catalog, DiscoverFilter.WATCHLIST, true, tags).isEmpty())
        assertTrue(computeDiscoverGenres(catalog, DiscoverFilter.LIVE, true, tags).isEmpty())
    }

    @Test
    fun formatsDurationsForCards() {
        assertEquals("0m", formatMinutesSeconds(-5_000L))
        assertEquals("5m", formatMinutesSeconds(5 * 60_000L + 59_000L))
        assertEquals("1h 5m", formatMinutesSeconds(65 * 60_000L))
        assertEquals("2h 0m", formatMinutesSeconds(120 * 60_000L))
    }

    @Test
    fun heroVirtualPagesLoopSeamlesslyFromFirstToLastSlide() {
        val initial = heroInitialVirtualPage(4)
        assertEquals(0, initial % 4)
        assertEquals(0, heroLogicalIndex(initial, 4))
        assertEquals(3, heroLogicalIndex(initial - 1, 4))
        assertEquals(1, heroLogicalIndex(initial + 1, 4))
        assertEquals(0, heroInitialVirtualPage(1))
        assertEquals(3, heroLogicalIndex(-1, 4))
        assertEquals(0, heroLogicalIndex(5, 0))

        val lastPage = 1_999
        val wrapped = nextHeroVirtualPage(lastPage, 2_000, initial)
        assertEquals(initial, wrapped)
        assertEquals(0, heroLogicalIndex(wrapped, 4))
        assertEquals(initial + 1, nextHeroVirtualPage(initial, 2_000, initial))
    }
}
