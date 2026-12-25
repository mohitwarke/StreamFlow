package com.streamflow.app.core.navigation

enum class StreamFlowDestination(
    val route: String,
    val label: String,
) {
    HOME("home", "Home"),
    DISCOVER("discover", "Discover"),
    LIBRARY("library", "Websites"),
    FAVORITES("favorites", "Favorites"),
    HISTORY("history", "History"),
    SETTINGS("settings", "Settings"),
}
