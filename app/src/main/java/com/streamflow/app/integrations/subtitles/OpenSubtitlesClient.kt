package com.streamflow.app.integrations.subtitles

import androidx.compose.runtime.Immutable
import com.streamflow.app.integrations.core.ContentType
import com.streamflow.app.integrations.core.ImdbIdParser
import com.streamflow.app.integrations.scrapers.ScraperHttp
import com.streamflow.app.player.SubtitleMimeType
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject

@Immutable
data class OnlineSubtitle(
    val id: String,
    val url: String,
    val languageCode: String,
    val languageLabel: String,
    val releaseLabel: String? = null,
    val fileName: String? = null,
    val mimeType: String = SubtitleMimeType.APPLICATION_SUBRIP,
    val downloadsScore: Int = 0,
    val releaseFormat: String? = null,
    val releaseGroup: String? = null,
    val fpsMilli: Int? = null,
    val isSplitPart: Boolean = false,
) {
    val fpsLabel: String?
        get() = fpsMilli?.takeIf { it in 10_000..120_000 }?.let { milli ->
            val fps = milli / 1000.0
            when {
                kotlin.math.abs(fps - 23.976) < 0.05 -> "23.976 fps"
                kotlin.math.abs(fps - 24.0) < 0.05 -> "24 fps"
                kotlin.math.abs(fps - 25.0) < 0.05 -> "25 fps"
                kotlin.math.abs(fps - 29.97) < 0.05 -> "29.97 fps"
                kotlin.math.abs(fps - 30.0) < 0.05 -> "30 fps"
                else -> String.format(Locale.US, "%.2f fps", fps)
            }
        }

    val displayLabel: String
        get() = listOfNotNull(
            languageLabel,
            releaseLabel?.takeIf { it.isNotBlank() }?.take(36),
        ).joinToString(" · ")

    val detailLine: String?
        get() = listOfNotNull(
            releaseFormat?.takeIf { it.isNotBlank() },
            fpsLabel,
            if (isSplitPart) "Split CD1/CD2" else null,
            releaseLabel?.takeIf { it.isNotBlank() } ?: fileName,
        ).distinct().joinToString(" · ").takeIf { it.isNotBlank() }
}

/**
 * Lightweight, zero-key OpenSubtitles v3 Stremio addon client.
 * Queries `https://opensubtitles-v3.strem.io/subtitles/{movie|series}/{imdbId}[:s:e].json`.
 *
 * Ranks results to avoid common out-of-sync mismatches:
 *  - Deprioritizes split multi-disc releases (CD1/CD2/Part 1) and double-rate/non-standard FPS.
 *  - Prefers standard cinema/streaming FPS (23.976/24 fps) and WEB-DL/BluRay over DVD/CAM/TS.
 *  - Boosts entries matching the playing stream's release/format/group hint when available.
 */
class OpenSubtitlesClient(
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val httpClient: OkHttpClient = defaultHttpClient,
) {
    suspend fun fetchSubtitles(
        imdbId: String?,
        contentType: ContentType,
        season: Int? = null,
        episode: Int? = null,
        preferredLanguageCode: String? = null,
        streamTitleHint: String? = null,
        maxResults: Int = 30,
    ): List<OnlineSubtitle> {
        val normalizedImdb = ImdbIdParser.normalize(imdbId) ?: return emptyList()
        val isSeries = contentType == ContentType.SERIES || contentType == ContentType.EPISODE
        val url = buildEndpointUrl(
            baseUrl = baseUrl,
            imdbId = normalizedImdb,
            isSeries = isSeries,
            season = season,
            episode = episode,
        )
        val raw = try {
            fetchJson(url)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } ?: return emptyList()
        return parseSubtitlesJson(
            rawJson = raw,
            preferredLanguageCode = preferredLanguageCode,
            streamTitleHint = streamTitleHint,
            maxResults = maxResults,
        )
    }

    private suspend fun fetchJson(url: String): String? = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "StreamFlow/1.0")
            .get()
            .build()
        val call = httpClient.newCall(request)
        suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resume(null)
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use { res ->
                        if (!res.isSuccessful) {
                            if (cont.isActive) cont.resume(null)
                            return
                        }
                        val body = runCatching {
                            val stream = res.body.byteStream()
                            val out = java.io.ByteArrayOutputStream()
                            val buf = ByteArray(8192)
                            val maxBytes = 2 * 1024 * 1024
                            while (out.size() < maxBytes) {
                                val read = stream.read(buf, 0, minOf(buf.size, maxBytes - out.size()))
                                if (read <= 0) break
                                out.write(buf, 0, read)
                            }
                            out.toString(Charsets.UTF_8.name())
                        }.getOrNull()
                        if (cont.isActive) cont.resume(body)
                    }
                }
            })
        }
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://opensubtitles-v3.strem.io"

        private val SPLIT_PART_REGEX = Regex("""\b(cd|disc|disk|part|pt)[\s._-]*[1-4]\b""", RegexOption.IGNORE_CASE)
        private val GOOD_RELEASE_REGEX = Regex("""\b(web[-.\s]?dl|webrip|bluray|blu[-.\s]?ray|bdrip|brrip|remux|nf|amzn|dsnp|atvp|hmax|max)\b""", RegexOption.IGNORE_CASE)
        private val BAD_RELEASE_REGEX = Regex("""\b(cam|camrip|hdcam|ts|hdts|telesync|tc|hdtc|scr|dvdscr|dvdrip|xvid)\b""", RegexOption.IGNORE_CASE)
        private val TOKEN_SPLIT_REGEX = Regex("""[^a-z0-9]+""")

        private val defaultHttpClient: OkHttpClient by lazy {
            ScraperHttp.sharedBaseClient.newBuilder()
                .connectTimeout(5, TimeUnit.SECONDS)
                .readTimeout(8, TimeUnit.SECONDS)
                .callTimeout(10, TimeUnit.SECONDS)
                .build()
        }

        val shared: OpenSubtitlesClient by lazy { OpenSubtitlesClient() }

        private val languageNames = mapOf(
            "en" to "English", "eng" to "English",
            "hi" to "Hindi", "hin" to "Hindi",
            "ur" to "Urdu", "urd" to "Urdu",
            "es" to "Spanish", "spa" to "Spanish",
            "fr" to "French", "fra" to "French", "fre" to "French",
            "de" to "German", "deu" to "German", "ger" to "German",
            "it" to "Italian", "ita" to "Italian",
            "pt" to "Portuguese", "por" to "Portuguese", "pob" to "Portuguese (BR)",
            "ar" to "Arabic", "ara" to "Arabic",
            "ja" to "Japanese", "jpn" to "Japanese",
            "ko" to "Korean", "kor" to "Korean",
            "zh" to "Chinese", "zho" to "Chinese", "chi" to "Chinese",
            "ru" to "Russian", "rus" to "Russian",
            "tr" to "Turkish", "tur" to "Turkish",
            "id" to "Indonesian", "ind" to "Indonesian",
            "nl" to "Dutch", "nld" to "Dutch", "dut" to "Dutch",
            "pl" to "Polish", "pol" to "Polish",
            "ro" to "Romanian", "ron" to "Romanian", "rum" to "Romanian",
            "bn" to "Bengali", "ben" to "Bengali",
            "ta" to "Tamil", "tam" to "Tamil",
            "te" to "Telugu", "tel" to "Telugu",
        )

        private val iso2Aliases = mapOf(
            "en" to setOf("en", "eng"),
            "hi" to setOf("hi", "hin"),
            "ur" to setOf("ur", "urd"),
            "es" to setOf("es", "spa"),
            "ar" to setOf("ar", "ara"),
            "ja" to setOf("ja", "jpn"),
        )

        internal fun buildEndpointUrl(
            baseUrl: String,
            imdbId: String,
            isSeries: Boolean,
            season: Int?,
            episode: Int?,
        ): String {
            val cleanBase = baseUrl.trimEnd('/')
            return if (isSeries && season != null && season > 0 && episode != null && episode > 0) {
                "$cleanBase/subtitles/series/$imdbId:$season:$episode.json"
            } else {
                "$cleanBase/subtitles/movie/$imdbId.json"
            }
        }

        private fun syncQualityScore(sub: OnlineSubtitle, streamTokens: Set<String>): Int {
            val combined = listOfNotNull(sub.releaseFormat, sub.releaseLabel, sub.fileName, sub.releaseGroup)
                .joinToString(" ")
            var score = 0
            // Split multi-disc (CD1/CD2) subs are almost always wrong for a single streaming file.
            if (sub.isSplitPart) score -= 200
            // Standard streaming/BluRay cinema frame rate is 23.976 / 24.000 fps.
            val fps = sub.fpsMilli
            when {
                fps != null && fps in 23_900..24_100 -> score += 35
                fps != null && fps in 24_900..25_100 -> score -= 20
                fps != null && fps in 29_900..30_100 -> score -= 10
                fps != null && fps > 35_000 -> score -= 45 // e.g. 47.952 double-rate rips
            }
            if (GOOD_RELEASE_REGEX.containsMatchIn(combined)) score += 25
            if (BAD_RELEASE_REGEX.containsMatchIn(combined)) score -= 35
            if (streamTokens.isNotEmpty()) {
                val subTokens = TOKEN_SPLIT_REGEX.split(combined.lowercase(Locale.US))
                    .filter { it.length >= 2 }
                    .toSet()
                val overlap = streamTokens.count { it in subTokens }
                score += overlap * 18
                val group = sub.releaseGroup?.trim()?.lowercase(Locale.US)
                if (!group.isNullOrEmpty() && group.length >= 2 && group in streamTokens) {
                    score += 55
                }
            }
            return score
        }

        internal fun parseSubtitlesJson(
            rawJson: String,
            preferredLanguageCode: String? = null,
            streamTitleHint: String? = null,
            maxResults: Int = 30,
        ): List<OnlineSubtitle> {
            val array = runCatching { JSONObject(rawJson).optJSONArray("subtitles") }.getOrNull()
                ?: return emptyList()
            val preferredAliases = preferredLanguageCode
                ?.trim()
                ?.lowercase()
                ?.takeIf { it.isNotEmpty() }
                ?.let { code -> iso2Aliases[code] ?: setOf(code) }
                ?: setOf("en", "eng")
            val streamTokens = streamTitleHint
                ?.lowercase(Locale.US)
                ?.let { TOKEN_SPLIT_REGEX.split(it).filter { t -> t.length >= 2 && t !in GENERIC_STREAM_TOKENS }.toSet() }
                ?: emptySet()

            val seenUrls = mutableSetOf<String>()
            val parsed = mutableListOf<OnlineSubtitle>()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val url = obj.optString("url").trim()
                if (!url.startsWith("http://") && !url.startsWith("https://")) continue
                if (!seenUrls.add(url)) continue
                val fileName = obj.optString("subtitleFileName").trim().takeIf { it.isNotBlank() && it != "null" }
                // Skip non-text VobSub .sub/.idx files that Media3 cannot render directly.
                if (fileName != null && (fileName.endsWith(".sub", true) || fileName.endsWith(".idx", true))) {
                    continue
                }
                val rawLang = obj.optString("lang").trim().lowercase().ifEmpty { "und" }
                val langLabel = languageNames[rawLang] ?: rawLang.uppercase()
                val release = obj.optString("movieReleaseName").trim()
                    .takeIf { it.isNotBlank() && it != "null" }
                    ?: fileName?.substringBeforeLast('.')
                val releaseFormat = obj.optString("releaseFormat").trim().takeIf { it.isNotBlank() && it != "null" }
                val releaseGroup = obj.optString("releaseGroup").trim().takeIf { it.isNotBlank() && it != "null" }
                val fpsMilli = obj.optInt("fpsMilli", 0).takeIf { it > 0 }
                val score = obj.optString("g").toIntOrNull() ?: obj.optInt("g", 0)
                val splitCheckText = listOfNotNull(fileName, release).joinToString(" ")
                val isSplit = SPLIT_PART_REGEX.containsMatchIn(splitCheckText)
                // Infer MIME from subtitleFileName first (handles extensionless Stremio download URLs).
                val mime = SubtitleMimeType.infer(fileName ?: url, null)
                val id = obj.optString("id").ifBlank { "$rawLang-$i" }
                parsed.add(
                    OnlineSubtitle(
                        id = id,
                        url = url,
                        languageCode = rawLang,
                        languageLabel = langLabel,
                        releaseLabel = release,
                        fileName = fileName,
                        mimeType = mime,
                        downloadsScore = score,
                        releaseFormat = releaseFormat,
                        releaseGroup = releaseGroup,
                        fpsMilli = fpsMilli,
                        isSplitPart = isSplit,
                    ),
                )
            }

            return parsed
                .sortedWith(
                    compareByDescending<OnlineSubtitle> { it.languageCode in preferredAliases }
                        .thenByDescending { it.languageCode == "eng" || it.languageCode == "en" }
                        .thenByDescending { syncQualityScore(it, streamTokens) }
                        .thenByDescending { it.downloadsScore },
                )
                .take(maxResults.coerceAtLeast(1))
        }

        private val GENERIC_STREAM_TOKENS = setOf(
            "the", "and", "for", "with", "english", "hindi", "multi", "audio",
            "hls", "mp4", "mkv", "stream", "vidy", "vidrock", "movenerds", "cncverse",
        )
    }
}
