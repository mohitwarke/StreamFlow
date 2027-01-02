package com.streamflow.app.integrations.trakt

import com.streamflow.app.core.datastore.PreferencesDataStore
import com.streamflow.app.data.repository.PreferencesRepository
import com.streamflow.app.integrations.core.StreamContent
import java.util.concurrent.ConcurrentHashMap

/**
 * Coordinates Trakt device-code authorization and best-effort scrobbling. Tokens and
 * credentials stay in DataStore only and are intentionally excluded from JSON backups.
 */
class TraktManager(
    private val preferencesRepository: PreferencesRepository,
    private val client: TraktClient = TraktClient(),
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    private val lastScrobbleByKey = ConcurrentHashMap<String, Long>()

    suspend fun requestDeviceCode(clientId: String, clientSecret: String): Result<TraktDeviceCode> {
        val saved = preferencesRepository.traktCredentials()
        val id = clientId.trim().ifEmpty { saved?.first.orEmpty() }
        val secret = clientSecret.trim().ifEmpty { saved?.second.orEmpty() }
        if (id.isEmpty() || secret.isEmpty()) {
            return Result.failure(IllegalArgumentException("Enter your Trakt Client ID and Client Secret"))
        }
        preferencesRepository.setTraktCredentials(id, secret)
        return client.requestDeviceCode(id)
    }

    suspend fun pollForToken(deviceCode: String): TraktPollResult {
        val creds = preferencesRepository.traktCredentials()
            ?: return TraktPollResult.Failure("Trakt app credentials are missing")
        return client.pollDeviceToken(creds.first, creds.second, deviceCode)
    }

    /** Stores the authorized session and returns the connected Trakt username (if available). */
    suspend fun completeAuthorization(token: TraktToken): String? {
        val creds = preferencesRepository.traktCredentials() ?: return null
        val username = client.fetchUsername(token.accessToken, creds.first)
        preferencesRepository.saveTraktSession(
            accessToken = token.accessToken,
            refreshToken = token.refreshToken,
            expiresAtMillis = token.expiresAtMillis,
            username = username,
        )
        return username
    }

    suspend fun disconnect() {
        preferencesRepository.clearTraktSession()
        lastScrobbleByKey.clear()
    }

    suspend fun scrobble(
        content: StreamContent,
        seasonNumber: Int?,
        episodeNumber: Int?,
        positionMs: Long,
        durationMs: Long,
        completed: Boolean,
    ) {
        val request = TraktPayloads.buildScrobbleRequest(
            content = content,
            seasonNumber = seasonNumber,
            episodeNumber = episodeNumber,
            positionMs = positionMs,
            durationMs = durationMs,
            completed = completed,
        ) ?: return
        val session = freshSession() ?: return
        val now = clock()
        val key = "${content.id}:${seasonNumber ?: 0}:${episodeNumber ?: 0}"
        if (!completed) {
            val last = lastScrobbleByKey[key] ?: 0L
            if (now - last < SCROBBLE_THROTTLE_MS) return
        }
        lastScrobbleByKey[key] = now
        try {
            client.scrobble(request, session.accessToken, session.clientId)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    private val refreshMutex = kotlinx.coroutines.sync.Mutex()

    private suspend fun freshSession(): PreferencesDataStore.TraktStoredSession? {
        val initial = preferencesRepository.readTraktSession() ?: return null
        if (initial.expiresAtMillis > clock() + TOKEN_REFRESH_WINDOW_MS) return initial
        return refreshMutex.lock().let {
            try {
                val session = preferencesRepository.readTraktSession() ?: return@let null
                if (session.expiresAtMillis > clock() + TOKEN_REFRESH_WINDOW_MS) return@let session
                val refreshed = client.refreshAccessToken(
                    refreshToken = session.refreshToken,
                    clientId = session.clientId,
                    clientSecret = session.clientSecret,
                ) ?: return@let session
                preferencesRepository.saveTraktSession(
                    accessToken = refreshed.accessToken,
                    refreshToken = refreshed.refreshToken,
                    expiresAtMillis = refreshed.expiresAtMillis,
                    username = session.username,
                )
                session.copy(
                    accessToken = refreshed.accessToken,
                    refreshToken = refreshed.refreshToken,
                    expiresAtMillis = refreshed.expiresAtMillis,
                )
            } finally {
                refreshMutex.unlock()
            }
        }
    }

    private companion object {
        const val SCROBBLE_THROTTLE_MS = 45_000L
        const val TOKEN_REFRESH_WINDOW_MS = 5 * 60_000L
    }
}
