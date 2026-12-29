package com.streamflow.app.core.navigation

enum class StreamFlowDestination(
    val route: String,
    val label: String,
) {
    DISCOVER("discover", "Discover"),
    SEARCH("search", "Search"),
    LIBRARY("library", "Websites"),
    SOURCES("sources", "Sources"),
    FAVORITES("favorites", "Favorites"),
    HISTORY("history", "History"),
    SETTINGS("settings", "Settings");

    companion object {
        /** Primary TV sidebar items (Favorites & History live under Websites & Settings). */
        val tvSidebarItems: List<StreamFlowDestination> = listOf(
            DISCOVER,
            SEARCH,
            LIBRARY,
            SOURCES,
            SETTINGS,
        )

        /** Primary mobile floating tab bar items. */
        val mobileTabItems: List<StreamFlowDestination> = listOf(
            DISCOVER,
            SEARCH,
            LIBRARY,
            SOURCES,
            SETTINGS,
        )
    }
}
