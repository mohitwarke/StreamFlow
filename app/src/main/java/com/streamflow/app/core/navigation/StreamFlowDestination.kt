package com.streamflow.app.core.navigation

enum class StreamFlowDestination(
    val route: String,
    val label: String,
) {
    DISCOVER("discover", "Discover"),
    LIBRARY("library", "Websites"),
    SOURCES("sources", "Sources"),
    FAVORITES("favorites", "Favorites"),
    HISTORY("history", "History"),
    SETTINGS("settings", "Settings"),
}
