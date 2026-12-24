package com.streamflow.app.data.local

import com.streamflow.app.data.model.WebsiteCategory
import com.streamflow.app.data.model.WebsiteItem

object PreloadedWebsites {

    fun defaults(): List<WebsiteItem> = listOf(
        WebsiteItem(
            id = "site-cinejoy",
            name = "CineJoy",
            url = "https://cinejoy.pk/",
            category = WebsiteCategory.STREAMING,
            isFavorite = true,
            accentColorHex = 0xFF1D4ED8,
            isPreloaded = true,
        ),
        WebsiteItem(
            id = "site-youtube",
            name = "YouTube",
            url = "https://www.youtube.com/",
            category = WebsiteCategory.STREAMING,
            isFavorite = true,
            accentColorHex = 0xFF7F1D1D,
            isPreloaded = true,
        ),
        WebsiteItem(
            id = "site-tubi",
            name = "Tubi",
            url = "https://tubitv.com/",
            category = WebsiteCategory.STREAMING,
            isFavorite = true,
            accentColorHex = 0xFF581C87,
            isPreloaded = true,
        ),
        WebsiteItem(
            id = "site-pluto",
            name = "Pluto TV",
            url = "https://pluto.tv/",
            category = WebsiteCategory.LIVE_TV,
            isFavorite = false,
            accentColorHex = 0xFF1E3A5F,
            isPreloaded = true,
        ),
        WebsiteItem(
            id = "site-plex",
            name = "Plex Watch Free",
            url = "https://watch.plex.tv/",
            category = WebsiteCategory.STREAMING,
            isFavorite = false,
            accentColorHex = 0xFF713F12,
            isPreloaded = true,
        ),
        WebsiteItem(
            id = "site-twitch",
            name = "Twitch",
            url = "https://www.twitch.tv/",
            category = WebsiteCategory.LIVE_TV,
            isFavorite = false,
            accentColorHex = 0xFF4C1D95,
            isPreloaded = true,
        ),
        WebsiteItem(
            id = "site-crunchyroll",
            name = "Crunchyroll",
            url = "https://www.crunchyroll.com/",
            category = WebsiteCategory.ANIME,
            isFavorite = false,
            accentColorHex = 0xFF7C2D12,
            isPreloaded = true,
        ),
        WebsiteItem(
            id = "site-vimeo",
            name = "Vimeo",
            url = "https://vimeo.com/",
            category = WebsiteCategory.STREAMING,
            isFavorite = false,
            accentColorHex = 0xFF0C4A6E,
            isPreloaded = true,
        ),
    )
}
