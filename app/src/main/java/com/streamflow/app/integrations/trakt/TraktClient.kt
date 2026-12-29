package com.streamflow.app.integrations.trakt

import com.streamflow.app.integrations.core.ContentType
import com.streamflow.app.integrations.core.StreamContent
import com.streamflow.app.integrations.scrapers.ScraperHttp
import org.json.JSONObject

data class TraktDeviceCode(
    val deviceCode: String,
    val userCode: String,
    val verificationUrl: String,
    val expiresInSeconds: Int,
    val intervalSeconds: Int,
)

data class TraktToken(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtMillis: Long,
)

data class TraktScrobbleRequest(
    val path: String,
    val body: String,
)

sealed interface TraktPollResult {
    data class Success(val token: TraktToken) : TraktPollResult
    data object Pending : TraktPollResult
    data object SlowDown : TraktPollResult
    data class Failure(val message: String) : TraktPollResult
}

/** Pure payload/response helpers so Trakt mapping can be unit-tested without network access. */
object TraktPayloads {
    const val API_BASE = "https://api.trakt.tv"
    const val DEFAULT_CLIENT_ID = ""

    fun parseDeviceCode(responseText: String): Result<TraktDeviceCode> = runCatching {
        val json = JSONObject(responseText)
        val deviceCode = json.optString("device_code")
        val userCode = json.optString("user_code")
        val verificationUrl = json.optString("verification_url", "https://trakt.tv/activate")
        require(deviceCode.isNotBlank() && userCode.isNotBlank()) { "Trakt did not return a device code" }
        TraktDeviceCode(
            deviceCode = deviceCode,
            userCode = userCode,
            verificationUrl = verificationUrl,
            expiresInSeconds = json.optInt("expires_in", 600).coerceAtLeast(60),
            intervalSeconds = json.optInt("interval", 5).coerceAtLeast(1),
        )
    }

    fun parseToken(responseText: String, nowMillis: Long): TraktToken {
        val json = JSONObject(responseText)
        val access = json.optString("access_token")
        val refresh = json.optString("refresh_token")
        require(access.isNotBlank()) { "Trakt token response was missing access_token" }
        val expiresIn = json.optLong("expires_in", 86_400L).coerceAtLeast(60L)
        val createdAt = json.optLong("created_at", 0L).takeIf { it > 0L }?.times(1000L)
        return TraktToken(
            accessToken = access,
            refreshToken = refresh,
            expiresAtMillis = (createdAt ?: nowMillis) + expiresIn * 1000L,
        )
    }

    /**
     * Builds a best-effort scrobble payload keyed by TMDB id. Movies use the TMDB movie id
     * directly; episodes send the show's TMDB id with season/episode numbers. If Trakt rejects
     * the episode mapping the call fails silently and playback is unaffected.
     */
    fun buildScrobbleRequest(
        content: StreamContent,
        seasonNumber: Int?,
        episodeNumber: Int?,
        positionMs: Long,
        durationMs: Long,
        completed: Boolean,
    ): TraktScrobbleRequest? {
        val tmdbId = content.tmdbId?.takeIf { it > 0 } ?: return null
        val progress = progressPercent(positionMs, durationMs, completed) ?: return null
        val item = JSONObject().apply {
            if ((content.contentType == ContentType.SERIES || content.contentType == ContentType.EPISODE) &&
                seasonNumber != null && episodeNumber != null
            ) {
                put(
                    "episode",
                    JSONObject().apply {
                        put("season", seasonNumber)
                        put("number", episodeNumber)
                        put("ids", JSONObject().put("tmdb", tmdbId))
                    },
                )
            } else if (content.contentType == ContentType.MOVIE || content.contentType == ContentType.SERIES) {
                put("movie", JSONObject().put("ids", JSONObject().put("tmdb", tmdbId)))
            } else {
                return null
            }
            put("progress", progress)
        }
        val path = if (completed) "/scrobble/stop" else "/scrobble/start"
        return TraktScrobbleRequest(path, item.toString())
    }

    fun progressPercent(positionMs: Long, durationMs: Long, completed: Boolean): Double? {
        if (completed) return 100.0
        if (durationMs <= 0L || positionMs <= 0L) return null
        return ((positionMs.toDouble() / durationMs.toDouble()) * 100.0).coerceIn(1.0, 99.0)
    }
}

class TraktClient(
    private val http: ScraperHttp = ScraperHttp(),
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    suspend fun requestDeviceCode(clientId: String): Result<TraktDeviceCode> {
        val response = http.fetch(
            url = "${TraktPayloads.API_BASE}/oauth/device/code",
            headers = baseHeaders(clientId),
            method = "POST",
            body = JSONObject().put("client_id", clientId).toString(),
            maxBytes = 256 * 1024,
        ) ?: return Result.failure(IllegalStateException("Could not reach Trakt"))
        if (!response.ok) {
            return Result.failure(IllegalStateException("Trakt returned HTTP ${response.code}"))
        }
        return TraktPayloads.parseDeviceCode(response.text)
    }

    suspend fun pollDeviceToken(
        clientId: String,
        clientSecret: String,
        deviceCode: String,
    ): TraktPollResult {
        val response = http.fetch(
            url = "${TraktPayloads.API_BASE}/oauth/device/token",
            headers = baseHeaders(clientId),
            method = "POST",
            body = JSONObject().apply {
                put("code", deviceCode)
                put("client_id", clientId)
                put("client_secret", clientSecret)
            }.toString(),
            maxBytes = 256 * 1024,
        ) ?: return TraktPollResult.Failure("Could not reach Trakt")
        return when (response.code) {
            200 -> runCatching {
                TraktPollResult.Success(TraktPayloads.parseToken(response.text, clock()))
            }.getOrElse { TraktPollResult.Failure(it.message ?: "Invalid Trakt token response") }
            400 -> TraktPollResult.Pending
            429 -> TraktPollResult.SlowDown
            404 -> TraktPollResult.Failure("Device code is invalid")
            409 -> TraktPollResult.Failure("Device code was already used")
            410 -> TraktPollResult.Failure("Device code expired — start again")
            418 -> TraktPollResult.Failure("Authorization was denied on Trakt")
            else -> TraktPollResult.Failure("Trakt returned HTTP ${response.code}")
        }
    }

    suspend fun fetchUsername(accessToken: String, clientId: String): String? {
        val response = http.fetch(
            url = "${TraktPayloads.API_BASE}/users/settings",
            headers = authHeaders(clientId, accessToken),
            method = "GET",
            maxBytes = 512 * 1024,
        ) ?: return null
        if (!response.ok) return null
        return runCatching {
            JSONObject(response.text).optJSONObject("user")?.optString("username")?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    suspend fun refreshAccessToken(
        refreshToken: String,
        clientId: String,
        clientSecret: String,
    ): TraktToken? {
        if (refreshToken.isBlank()) return null
        val response = http.fetch(
            url = "${TraktPayloads.API_BASE}/oauth/token",
            headers = baseHeaders(clientId),
            method = "POST",
            body = JSONObject().apply {
                put("refresh_token", refreshToken)
                put("client_id", clientId)
                put("client_secret", clientSecret)
                put("redirect_uri", "urn:ietf:wg:oauth:2.0:oob")
                put("grant_type", "refresh_token")
            }.toString(),
            maxBytes = 256 * 1024,
        ) ?: return null
        if (!response.ok) return null
        return runCatching { TraktPayloads.parseToken(response.text, clock()) }.getOrNull()
    }

    suspend fun scrobble(
        request: TraktScrobbleRequest,
        accessToken: String,
        clientId: String,
    ): Boolean {
        val response = http.fetch(
            url = "${TraktPayloads.API_BASE}${request.path}",
            headers = authHeaders(clientId, accessToken),
            method = "POST",
            body = request.body,
            maxBytes = 256 * 1024,
        ) ?: return false
        return response.ok
    }

    private fun baseHeaders(clientId: String): Map<String, String> = mapOf(
        "Content-Type" to "application/json",
        "trakt-api-version" to "2",
        "trakt-api-key" to clientId,
        "User-Agent" to "StreamFlow",
    )

    private fun authHeaders(clientId: String, accessToken: String): Map<String, String> =
        baseHeaders(clientId) + ("Authorization" to "Bearer $accessToken")
}
