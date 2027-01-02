package com.streamflow.app.core.common

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

sealed class AppUpdateDownloadState {
    data object Idle : AppUpdateDownloadState()
    data class Downloading(
        val downloadedBytes: Long,
        val totalBytes: Long,
    ) : AppUpdateDownloadState() {
        val progress: Float?
            get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else null
    }
    data class ReadyToInstall(val apkFile: File) : AppUpdateDownloadState()
    data class Error(val message: String) : AppUpdateDownloadState()
}

/**
 * Downloads a release APK directly into cache/updates and launches Android's package installer
 * via FileProvider so users never have to leave StreamFlow to update.
 */
object AppUpdateInstaller {
    private const val UPDATES_DIR = "updates"
    private const val UPDATE_APK_NAME = "streamflow-update.apk"
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000
    private const val MAX_REDIRECTS = 5
    private const val MAX_CHECKSUM_BYTES = 2048

    fun downloadApk(
        context: Context,
        apkUrl: String,
        expectedSha256Url: String? = null,
    ): Flow<AppUpdateDownloadState> = flow {
        if (!apkUrl.startsWith("https://", ignoreCase = true)) {
            emit(AppUpdateDownloadState.Error("Update URL must use HTTPS."))
            return@flow
        }
        val expectedSha256 = if (!expectedSha256Url.isNullOrBlank()) {
            val fetched = fetchExpectedSha256(expectedSha256Url)
            if (fetched == null) {
                emit(AppUpdateDownloadState.Error("Could not verify update checksum. Try again later."))
                return@flow
            }
            fetched
        } else {
            null
        }

        val updatesDir = File(context.cacheDir, UPDATES_DIR).apply { mkdirs() }
        val targetFile = File(updatesDir, UPDATE_APK_NAME)
        val tempFile = File(updatesDir, "$UPDATE_APK_NAME.part")
        if (tempFile.exists()) tempFile.delete()

        var connection: HttpURLConnection? = null
        try {
            emit(AppUpdateDownloadState.Downloading(0L, -1L))
            connection = openFollowingRedirects(apkUrl)
            val code = connection.responseCode
            if (code !in 200..299) {
                emit(AppUpdateDownloadState.Error("Download failed (HTTP $code)."))
                return@flow
            }

            val totalBytes = connection.contentLengthLong
            var downloaded = 0L
            var lastEmitAt = 0L
            val buffer = ByteArray(16 * 1024)
            val digest = MessageDigest.getInstance("SHA-256")

            connection.inputStream.use { input ->
                FileOutputStream(tempFile).use { output ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastEmitAt >= 120L || (totalBytes > 0L && downloaded >= totalBytes)) {
                            lastEmitAt = now
                            emit(AppUpdateDownloadState.Downloading(downloaded, totalBytes))
                        }
                    }
                    output.flush()
                }
            }

            if (downloaded <= 0L || !tempFile.exists()) {
                tempFile.delete()
                emit(AppUpdateDownloadState.Error("Downloaded APK was empty."))
                return@flow
            }
            val actualSha256 = digest.digest().joinToString("") { "%02x".format(it) }
            if (expectedSha256 != null && !UpdateIntegrity.checksumMatches(expectedSha256, actualSha256)) {
                tempFile.delete()
                emit(AppUpdateDownloadState.Error("Update checksum did not match. Download discarded for safety."))
                return@flow
            }
            if (!verifyApkSignatureMatchesInstalledApp(context, tempFile)) {
                tempFile.delete()
                emit(AppUpdateDownloadState.Error("Update APK signature could not be verified. Install cancelled."))
                return@flow
            }
            if (targetFile.exists()) targetFile.delete()
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }
            emit(AppUpdateDownloadState.ReadyToInstall(targetFile))
        } catch (e: CancellationException) {
            tempFile.delete()
            throw e
        } catch (_: Exception) {
            tempFile.delete()
            emit(AppUpdateDownloadState.Error("Couldn't download update. Check your connection and retry."))
        } finally {
            connection?.disconnect()
        }
    }.flowOn(Dispatchers.IO)

    private fun fetchExpectedSha256(checksumUrl: String): String? {
        if (!checksumUrl.startsWith("https://", ignoreCase = true)) return null
        var conn: HttpURLConnection? = null
        return try {
            conn = openFollowingRedirects(checksumUrl)
            if (conn.responseCode !in 200..299) return null
            val buffer = ByteArrayOutputStream()
            conn.inputStream.use { input ->
                val chunk = ByteArray(512)
                while (buffer.size() < MAX_CHECKSUM_BYTES) {
                    val read = input.read(chunk, 0, minOf(chunk.size, MAX_CHECKSUM_BYTES - buffer.size()))
                    if (read <= 0) break
                    buffer.write(chunk, 0, read)
                }
            }
            UpdateIntegrity.parseSha256Checksum(buffer.toString(Charsets.UTF_8.name()))
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * Confirms the downloaded APK targets this package and is signed with the same certificate
     * as the currently installed app, preventing tampered or repackaged updates.
     */
    private fun verifyApkSignatureMatchesInstalledApp(context: Context, apkFile: File): Boolean {
        return try {
            val pm = context.packageManager
            @Suppress("DEPRECATION")
            val archive = pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
                ?: return false
            if (archive.packageName != context.packageName) return false
            @Suppress("DEPRECATION")
            val installed = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            val newSigs = archive.signingInfo?.apkContentsSigners
            val oldSigs = installed.signingInfo?.apkContentsSigners
            if (newSigs.isNullOrEmpty() || oldSigs.isNullOrEmpty()) {
                false
            } else {
                newSigs.toSet() == oldSigs.toSet()
            }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Launches Android's installer for the downloaded APK.
     * Returns false if the user first needs to grant "Install unknown apps" permission
     * (in which case the system permission screen is opened automatically).
     */
    fun launchInstaller(context: Context, apkFile: File): Boolean {
        if (!context.packageManager.canRequestPackageInstalls()) {
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                "package:${context.packageName}".toUri(),
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(permIntent) }
            return false
        }

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(installIntent)
        return true
    }

    private fun openFollowingRedirects(startUrl: String): HttpURLConnection {
        var currentUrl = startUrl
        repeat(MAX_REDIRECTS) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = false
                setRequestProperty("Accept", "application/octet-stream")
                setRequestProperty("User-Agent", "StreamFlow-Updater")
            }
            val code = conn.responseCode
            if (code in 301..308) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    throw IllegalStateException("Invalid redirect URL")
                }
                val resolved = runCatching { URL(URL(currentUrl), location).toString() }.getOrNull()
                if (resolved == null || !resolved.startsWith("https://", ignoreCase = true)) {
                    throw IllegalStateException("Invalid redirect URL")
                }
                currentUrl = resolved
            } else {
                return conn
            }
        }
        throw IllegalStateException("Too many redirects")
    }
}
