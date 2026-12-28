package com.streamflow.app.integrations.embeds

import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class ProviderAvailabilityStatus(val label: String) {
    AVAILABLE("Available"),
    UNAVAILABLE("Unavailable"),
    UNKNOWN("Unknown"),
    NETWORK_ERROR("Network Error"),
}

/**
 * Checks SuperEmbed VIP player availability using `&check=1`.
 * Note: An [ProviderAvailabilityStatus.AVAILABLE] result confirms the VIP embed player
 * is available — it does NOT mean a raw direct Media3 stream URL is exposed.
 */
class SuperEmbedAvailabilityClient {

    private val cache = object : LinkedHashMap<String, ProviderAvailabilityStatus>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ProviderAvailabilityStatus>?): Boolean {
            return size > MAX_CACHE_ENTRIES
        }
    }

    suspend fun checkAvailability(
        provider: EmbedProvider,
        request: EmbedRequest,
    ): ProviderAvailabilityStatus {
        val checkUrl = EmbedUrlResolver.resolveAvailabilityCheckUrl(provider, request)
            ?: return ProviderAvailabilityStatus.UNKNOWN

        synchronized(cache) {
            cache[checkUrl]?.let { return it }
        }

        val status = fetchStatus(checkUrl)
        if (status != ProviderAvailabilityStatus.NETWORK_ERROR) {
            synchronized(cache) {
                cache[checkUrl] = status
            }
        }
        return status
    }

    internal fun parseAvailabilityBody(body: String?): ProviderAvailabilityStatus {
        return when (body?.trim()) {
            "1" -> ProviderAvailabilityStatus.AVAILABLE
            "0" -> ProviderAvailabilityStatus.UNAVAILABLE
            else -> ProviderAvailabilityStatus.UNKNOWN
        }
    }

    private suspend fun fetchStatus(urlString: String): ProviderAvailabilityStatus = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5_000
                readTimeout = 6_000
                setRequestProperty("User-Agent", "StreamFlow/1.0")
            }
            val code = connection.responseCode
            if (code !in 200..299) {
                return@withContext ProviderAvailabilityStatus.NETWORK_ERROR
            }
            val body = BufferedReader(InputStreamReader(connection.inputStream)).use { it.readText() }
            parseAvailabilityBody(body)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            ProviderAvailabilityStatus.NETWORK_ERROR
        } finally {
            connection?.disconnect()
        }
    }

    companion object {
        private const val MAX_CACHE_ENTRIES = 64
    }
}
