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
    fun searchAppliesSelectedFilterToRemoteTmdbResults() {
        val localMovie = item("local-movie", title = "DUNE", contentType = ContentType.MOVIE, tmdbId = 3)
        val remoteMovie = item("remote-movie", title = "Dune", contentType = ContentType.MOVIE, tmdbId = 1)
        val remoteSeries = item("remote-series", title = "Dune: Prophecy", contentType = ContentType.SERIES, tmdbId = 2)

        fun searchIds(filter: DiscoverFilter, query: String = "DUNE") = filterDiscoverItems(
            catalog = listOf(localMovie),
            watchlist = listOf(localMovie),
            tmdbSearchResults = listOf(remoteMovie, remoteSeries),
            remoteCategoryItems = emptyList(),
            searchQuery = query,
            selectedFilter = filter,
            selectedCategoryName = null,
            genreTagsById = emptyMap(),
            isLoadingCategory = false,
        ).map { it.id }

        assertEquals(listOf("remote-movie", "local-movie"), searchIds(DiscoverFilter.MOVIES))
        assertEquals(listOf("remote-series"), searchIds(DiscoverFilter.SERIES))
        assertEquals(listOf("local-movie"), searchIds(DiscoverFilter.WATCHLIST))
    }

    @Test
    fun searchUnderstandsAnimeIntentAndMixedCaseQueries() {
        val anime = item(
            id = "anime",
            title = "One Piece",
            category = "Anime & Animation",
            contentType = ContentType.SERIES,
            genres = listOf("Animation"),
        )
        val plainMovie = item(id = "movie", title = "Dune", category = "Popular Movies")
        val catalog = listOf(anime, plainMovie)

        val animeResults = filterDiscoverItems(
            catalog = catalog,
            watchlist = emptyList(),
            tmdbSearchResults = listOf(anime),
            remoteCategoryItems = emptyList(),
            searchQuery = "AnImE",
            selectedFilter = DiscoverFilter.ALL,
            selectedCategoryName = null,
            genreTagsById = emptyMap(),
            isLoadingCategory = false,
        )
        assertEquals(listOf("anime"), animeResults.map { it.id })

        val mixedCaseTitle = filterDiscoverItems(
            catalog = catalog,
            watchlist = emptyList(),
            tmdbSearchResults = emptyList(),
            remoteCategoryItems = emptyList(),
            searchQuery = "oNe PiEcE",
            selectedFilter = DiscoverFilter.ALL,
            selectedCategoryName = null,
            genreTagsById = emptyMap(),
            isLoadingCategory = false,
        )
        assertEquals(listOf("anime"), mixedCaseTitle.map { it.id })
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
    fun mobileTopBarPutsPrimaryFiltersFirst() {
        val mobile = discoverTopBarFilters(isTv = false)
        assertEquals(
            listOf(
                DiscoverFilter.ALL,
                DiscoverFilter.MOVIES,
                DiscoverFilter.SERIES,
                DiscoverFilter.WATCHLIST,
                DiscoverFilter.LIVE,
            ),
            mobile,
        )
        assertEquals(DiscoverFilter.entries.toList(), discoverTopBarFilters(isTv = true))
    }

    @Test
    fun tvDiscoverFocusScrollCentersClippedRowsAndPreservesVisibleRows() {
        // Already comfortably visible row (e.g. Hero controls) must not jump.
        assertEquals(0f, calculateTvDiscoverScrollDistance(offset = 150f, size = 250f, containerSize = 540f), 0.01f)
        // Partially clipped at the bottom moves the focused card center to ~56% of the viewport.
        val clippedBottom = 400f
        val rowSize = 250f
        val scroll = calculateTvDiscoverScrollDistance(offset = clippedBottom, size = rowSize, containerSize = 540f)
        assertTrue(scroll > 0f)
        val newOffset = clippedBottom - scroll
        assertEquals(540f * 0.56f, newOffset + rowSize / 2f, 0.01f)
        // Row above the viewport scrolls back down with a negative distance.
        val above = -150f
        val scrollBack = calculateTvDiscoverScrollDistance(offset = above, size = rowSize, containerSize = 540f)
        assertTrue(scrollBack < 0f)
        assertEquals(540f * 0.56f, above - scrollBack + rowSize / 2f, 0.01f)
        // Short rows clamp to a 42% top bound so they stay in the middle rather than hugging the top.
        val shortSize = 90f
        val shortScroll = calculateTvDiscoverScrollDistance(offset = 500f, size = shortSize, containerSize = 540f)
        assertEquals(540f * 0.42f, 500f - shortScroll, 0.01f)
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

    @Test
    fun tvDetailsScrollKeepsFullHeroVisibleAndStepsCleanlyToLowerRows() {
        // Play button sitting inside the visible 540px hero viewport triggers zero scroll (poster stays full).
        assertEquals(
            0f,
            calculateTvDetailsScrollDistance(offset = 360f, size = 44f, containerSize = 540f),
            0.01f,
        )
        // Pressing Down onto a partially hidden You May Also Like row scrolls it cleanly into view.
        val scrollDown = calculateTvDetailsScrollDistance(offset = 460f, size = 210f, containerSize = 540f)
        assertTrue(scrollDown > 0f)
        assertEquals(540f * 0.94f, (460f - scrollDown) + 210f, 0.01f)
        // Scrolling back up onto an item above the viewport uses a negative scroll distance.
        val scrollUp = calculateTvDetailsScrollDistance(offset = -60f, size = 44f, containerSize = 540f)
        assertTrue(scrollUp < 0f)
        assertEquals(540f * 0.04f, -60f - scrollUp, 0.01f)
        // Zero container size never scrolls.
        assertEquals(0f, calculateTvDetailsScrollDistance(offset = 100f, size = 50f, containerSize = 0f), 0.01f)
    }
}
