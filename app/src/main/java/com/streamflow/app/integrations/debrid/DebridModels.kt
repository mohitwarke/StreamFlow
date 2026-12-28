package com.streamflow.app.integrations.debrid

const val DEBRID_REAL_DEBRID_ID = "realdebrid"
const val DEBRID_PREMIUMIZE_ID = "premiumize"
const val DEBRID_TORBOX_ID = "torbox"

data class DebridProvider(
    val id: String,
    val displayName: String,
    val shortName: String,
    val description: String,
    val apiKeyHint: String,
)

object DebridProviders {
    val RealDebrid = DebridProvider(
        id = DEBRID_REAL_DEBRID_ID,
        displayName = "Real-Debrid",
        shortName = "RD",
        description = "Unrestricted cached torrents via Real-Debrid",
        apiKeyHint = "Real-Debrid private API token",
    )

    val Premiumize = DebridProvider(
        id = DEBRID_PREMIUMIZE_ID,
        displayName = "Premiumize",
        shortName = "PM",
        description = "Cached torrent downloads via Premiumize",
        apiKeyHint = "Premiumize API key",
    )

    val Torbox = DebridProvider(
        id = DEBRID_TORBOX_ID,
        displayName = "Torbox",
        shortName = "TB",
        description = "Cached torrent links via Torbox",
        apiKeyHint = "Torbox API key",
    )

    val all: List<DebridProvider> = listOf(RealDebrid, Premiumize, Torbox)

    fun byId(id: String?): DebridProvider? {
        val normalized = id?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        return all.firstOrNull { it.id == normalized }
    }

    fun displayName(id: String?): String = byId(id)?.displayName ?: "Debrid"

    fun shortName(id: String?): String = byId(id)?.shortName ?: "Debrid"

    fun activeProviderId(apiKeys: Map<String, String>, preferredProviderId: String = ""): String? {
        val configured = configured(apiKeys)
        if (configured.isEmpty()) return null
        val preferred = byId(preferredProviderId)?.id
        return configured.firstOrNull { it.first.id == preferred }?.first?.id ?: configured.first().first.id
    }

    fun activeCredential(apiKeys: Map<String, String>, preferredProviderId: String = ""): DebridCredential? {
        val activeId = activeProviderId(apiKeys, preferredProviderId) ?: return null
        val provider = byId(activeId) ?: return null
        val key = apiKeys.entries
            .firstOrNull { it.key.equals(provider.id, ignoreCase = true) }
            ?.value
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: return null
        return DebridCredential(provider, key)
    }

    private fun configured(apiKeys: Map<String, String>): List<Pair<DebridProvider, String>> =
        all.mapNotNull { provider ->
            val key = apiKeys.entries
                .firstOrNull { it.key.equals(provider.id, ignoreCase = true) }
                ?.value
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: return@mapNotNull null
            provider to key
        }
}

data class DebridCredential(
    val provider: DebridProvider,
    val apiKey: String,
)

data class DebridConfig(
    val apiKeys: Map<String, String> = emptyMap(),
    val preferredProviderId: String = "",
) {
    val hasAnyKey: Boolean
        get() = DebridProviders.activeProviderId(apiKeys, preferredProviderId) != null

    val activeCredential: DebridCredential?
        get() = DebridProviders.activeCredential(apiKeys, preferredProviderId)

    val activeProviderName: String?
        get() = activeCredential?.provider?.displayName

    fun apiKeyFor(providerId: String): String = apiKeys.entries
        .firstOrNull { it.key.equals(providerId, ignoreCase = true) }
        ?.value
        ?.trim()
        .orEmpty()

    companion object {
        val NONE = DebridConfig()
    }
}

data class DebridTorrent(
    val hash: String,
    val fileIdx: Int? = null,
    val fileName: String? = null,
    val title: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
)

data class DebridLink(
    val url: String,
    val fileName: String? = null,
    val sizeBytes: Long? = null,
    val providerId: String,
)

data class DebridResolvedTorrent(
    val torrent: DebridTorrent,
    val link: DebridLink,
)

fun videoMimeTypeForFileName(fileName: String?): String? {
    val lower = fileName?.trim()?.substringAfterLast('.')?.lowercase() ?: return null
    return when (lower) {
        "mp4", "m4v", "mov" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        else -> null
    }
}
