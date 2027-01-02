// Adapted from upstream GPLv3 MegaPlay plugin (see THIRD_PARTY_NOTICES.md). Plain HTTP/JSON only.
package com.streamflow.app.integrations.scrapers

import java.util.Base64
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

/**
 * MegaPlay (megaplay.buzz): anime TMDB/ARM ids -> /stream/{mal|ani}/{id}/{ep}/{sub|dub}
 * -> /stream/getSources?id=FILE -> AES-256-CBC decrypted HLS master + subtitle tracks.
 * Local decrypt is required because enc-dec.app can be Cloudflare-blocked; enc-dec is fallback only.
 */
class MegaPlayScraper(
    private val http: ScraperHttp,
    baseUrl: String = BASE_URL,
    armBaseUrl: String = ARM_BASE_URL,
) : NativeScraper {
    override val id = "streamflow-megaplay"
    override val name = "StreamFlow · MegaPlay"
    override val description = "MegaPlay anime HLS (sub/dub, TMDB/ARM mapped)"
    override val budgetMs = 24_000L

    private val base = baseUrl.trimEnd('/')
    private val armBase = armBaseUrl.trimEnd('/')

    override suspend fun getStreams(req: ScrapeRequest): List<ScraperResult> = try {
        val result = withTimeoutOrNull(budgetMs - 1_000L) { run(req) }
        if (result == null) {
            markScrapeFailure("MegaPlay timed out", timeout = true)
            emptyList()
        } else {
            result
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        emptyList()
    }

    private suspend fun run(req: ScrapeRequest): List<ScraperResult> {
        val targets = resolveTargets(req)
        if (targets.isEmpty()) return emptyList()

        for (target in targets) {
            val results = coroutineScope {
                listOf("sub", "dub").map { category ->
                    async {
                        try {
                            fetchOne(target, category, req)
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            null
                        }
                    }
                }.mapNotNull { it.await() }
            }
            if (results.isNotEmpty()) {
                clearScrapeFailureMarks()
                return results
            }
        }
        return emptyList()
    }

    internal suspend fun resolveTargets(req: ScrapeRequest): List<MegaPlayTarget> {
        val id = req.tmdbId.trim()
        val ep = req.episode.coerceAtLeast(1)
        val prefixed = PREFIXED_ID_RX.matchEntire(id)
        if (prefixed != null) {
            val src = when (prefixed.groupValues[1].lowercase(Locale.US)) {
                "mal", "myanimelist" -> "myanimelist"
                "anilist" -> "anilist"
                "kitsu" -> "kitsu"
                else -> return emptyList()
            }
            val arm = armIds(source = src, sourceId = prefixed.groupValues[2]) ?: return emptyList()
            val mal = arm.optIntOrNull("myanimelist")
            val anilist = arm.optIntOrNull("anilist")
            return if (mal != null || anilist != null) listOf(MegaPlayTarget(mal, anilist, ep)) else emptyList()
        }
        if (!TMDB_ID_RX.matches(id)) return emptyList()

        val list = armTmdbList(id) ?: return emptyList()
        if (req.isMovie) {
            return list.mapNotNull { entry ->
                if (entry.str("media") != "MOVIE") return@mapNotNull null
                val mal = entry.optIntOrNull("myanimelist")
                val anilist = entry.optIntOrNull("anilist")
                if (mal == null && anilist == null) null else MegaPlayTarget(mal, anilist, 1)
            }
        }

        val tvEntries = list.filter {
            val media = it.str("media")
            (media == "TV" || media == "ONA") && (it.optIntOrNull("myanimelist") != null || it.optIntOrNull("anilist") != null)
        }
        if (tvEntries.isEmpty()) return emptyList()
        val season = req.season.coerceAtLeast(1)
        val hasSeasonMatch = tvEntries.any { it.optIntOrNull("themoviedb-season") == season }
        val selected = if (hasSeasonMatch) {
            tvEntries.filter { it.optIntOrNull("themoviedb-season") == season }
        } else if (season > 1 && tvEntries.size >= season) {
            val pick = tvEntries.sortedBy { (it.optIntOrNull("anilist") ?: it.optIntOrNull("myanimelist") ?: it.optIntOrNull("kitsu") ?: Int.MAX_VALUE) }[season - 1]
            listOf(JSONObject(pick.toString()).put("themoviedb-season", season))
        } else {
            tvEntries.filter { it.optIntOrNull("themoviedb-season") == null || it.optIntOrNull("themoviedb-season") == 1 }
        }
        return selected.mapNotNull { entry ->
            val mal = entry.optIntOrNull("myanimelist")
            val anilist = entry.optIntOrNull("anilist")
            if (mal == null && anilist == null) null else MegaPlayTarget(mal, anilist, ep)
        }
    }

    private suspend fun armIds(source: String, sourceId: String): JSONObject? {
        val result = http.fetch("$armBase/ids?source=$source&id=$sourceId", JSON_HEADERS, timeoutMs = 6_000L, maxBytes = 256 * 1024)
            ?: run {
                markStageNetworkFailure("arm")
                return null
            }
        if (!result.ok) {
            markScrapeFailure("MegaPlay ARM lookup failed (${result.code})", httpCode = result.code)
            return null
        }
        return runCatching { JSONObject(result.text) }.getOrNull()
    }

    private suspend fun armTmdbList(tmdbId: String): List<JSONObject>? {
        val result = http.fetch("$armBase/themoviedb?id=$tmdbId", JSON_HEADERS, timeoutMs = 6_000L, maxBytes = 512 * 1024)
            ?: run {
                markStageNetworkFailure("arm")
                return null
            }
        if (!result.ok) {
            markScrapeFailure("MegaPlay ARM lookup failed (${result.code})", httpCode = result.code)
            return null
        }
        val arr = runCatching { JSONArray(result.text) }.getOrNull() ?: return null
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
    }

    private suspend fun fetchOne(target: MegaPlayTarget, category: String, req: ScrapeRequest): ScraperResult? {
        val path = when {
            target.mal != null -> "mal/${target.mal}"
            target.anilist != null -> "ani/${target.anilist}"
            else -> return null
        }
        val page = http.fetch("$base/stream/$path/${target.episode}/$category", MP_HEADERS, timeoutMs = 8_000L, maxBytes = 512 * 1024)
            ?: return null
        if (!page.ok) return null
        val fileId = FILE_RX.find(page.text)?.groupValues?.getOrNull(1) ?: return null
        val payload = http.fetch("$base/stream/getSources?id=$fileId&platform=OTHER", MP_HEADERS, timeoutMs = 8_000L, maxBytes = 1024 * 1024)
            ?: return null
        if (!payload.ok) return null
        val json = runCatching { JSONObject(payload.text) }.getOrNull() ?: return null

        val merged = JSONObject()
        json.keys().forEach { key -> if (key != "enc") merged.put(key, json.opt(key)) }
        val enc = json.str("enc")
        val decrypted = if (!enc.isNullOrBlank()) decryptEnc(enc) else null
        val resultObj = decrypted ?: if (!enc.isNullOrBlank()) decryptViaFallback(enc) else null
        if (resultObj != null) {
            resultObj.keys().forEach { key -> merged.put(key, resultObj.opt(key)) }
        }

        val file = extractFileUrl(merged) ?: return null
        val subtitles = extractSubtitles(merged)
        val tag = if (category == "sub") "SUB" else "DUB"
        val displayTitle = req.title.trim().ifBlank { http.tmdbBrief(if (req.isMovie) "movie" else "tv", req.tmdbId).title }.ifBlank { "MegaPlay" }
        val epTag = if (req.isMovie) "" else String.format(Locale.US, " S%02dE%02d", req.season.coerceAtLeast(1), req.episode.coerceAtLeast(1))
        return ScraperResult(
            title = displayTitle + epTag,
            name = "MegaPlay · $tag · HLS",
            url = file,
            quality = "Auto",
            language = if (category == "sub") "Japanese" else "English",
            provider = "MegaPlay",
            type = "hls",
            headers = STREAM_HEADERS,
            subtitles = subtitles,
        )
    }

    private suspend fun decryptViaFallback(enc: String): JSONObject? {
        val body = JSONObject().put("text", enc).toString()
        val res = http.fetch(
            url = DECRYPT_URL,
            headers = mapOf("Content-Type" to "application/json", "Accept" to "application/json", "User-Agent" to UA),
            method = "POST",
            body = body,
            timeoutMs = 8_000L,
            maxBytes = 256 * 1024,
        ) ?: return null
        if (!res.ok) return null
        val json = runCatching { JSONObject(res.text) }.getOrNull() ?: return null
        if (json.optInt("status") != 200) return null
        return json.optJSONObject("result")
    }

    private fun extractFileUrl(merged: JSONObject): String? {
        val directFile = merged.str("file")?.takeIf { it.startsWith("http") }
        if (directFile != null) return directFile
        val sources = merged.opt("sources")
        when (sources) {
            is String -> if (sources.startsWith("http")) return sources
            is JSONObject -> {
                val u = sources.str("file") ?: sources.str("url")
                if (u != null && u.startsWith("http")) return u
            }
            is JSONArray -> {
                val first = sources.optJSONObject(0)
                val u = first?.str("file") ?: first?.str("url")
                if (u != null && u.startsWith("http")) return u
            }
        }
        return null
    }

    private fun extractSubtitles(merged: JSONObject): List<ScraperSubtitle> {
        val raw = (merged.opt("tracks") as? JSONArray) ?: (merged.opt("subtitles") as? JSONArray) ?: return emptyList()
        val out = ArrayList<ScraperSubtitle>(raw.length())
        for (i in 0 until raw.length()) {
            val tr = raw.optJSONObject(i) ?: continue
            val kind = tr.str("kind") ?: "captions"
            if (kind.equals("thumbnails", ignoreCase = true)) continue
            val url = tr.str("file") ?: tr.str("url") ?: continue
            if (!url.startsWith("http")) continue
            val label = tr.str("label") ?: tr.str("lang") ?: "Subtitle"
            val code = ScraperLanguage.subtitleLanguageCode(label) ?: "und"
            out += ScraperSubtitle(
                id = "megaplay-$code-${out.size}",
                url = url,
                lang = code,
                addonName = "MegaPlay",
                isStreamProvided = true,
                label = label,
            )
        }
        return out
    }

    internal data class MegaPlayTarget(val mal: Int?, val anilist: Int?, val episode: Int)

    internal companion object {
        const val BASE_URL = "https://megaplay.buzz"
        const val ARM_BASE_URL = "https://arm.haglund.dev/api/v2"
        private const val DECRYPT_URL = "https://enc-dec.app/api/dec-megaplay"
        private const val AES_KEY = "i?LMTAx0Q6,:}50U" // 16 chars, zero-padded to 32 bytes
        private const val AES_IV = "W0;27ToaUpl_P%'c"
        private const val UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/137.0.0.0 Safari/537.36"
        val MP_HEADERS = mapOf(
            "User-Agent" to UA,
            "Origin" to BASE_URL,
            "Referer" to "$BASE_URL/",
            "X-Requested-With" to "XMLHttpRequest",
            "Accept" to "application/json,*/*",
        )
        val STREAM_HEADERS = mapOf(
            "User-Agent" to UA,
            "Origin" to BASE_URL,
            "Referer" to "$BASE_URL/",
        )
        private val JSON_HEADERS = mapOf("Accept" to "application/json")
        private val TMDB_ID_RX = Regex("^\\d+$")
        private val PREFIXED_ID_RX = Regex("^(kitsu|anilist|mal|myanimelist):(\\d+)$", RegexOption.IGNORE_CASE)
        private val FILE_RX = Regex("""<title>\s*File\s+(\d+)\s*-\s*MegaPlay\s*</title>""")

        internal fun decryptEnc(enc: String): JSONObject? = runCatching {
            val b64 = enc.replace('-', '+').replace('_', '/').let {
                val mod = it.length % 4
                if (mod == 0) it else it + "=".repeat(4 - mod)
            }
            val cipherBytes = Base64.getDecoder().decode(b64)
            val keyHex = buildString(64) {
                for (i in 0 until 32) {
                    val code = if (i < AES_KEY.length) AES_KEY[i].code else 0
                    append(code.toString(16).padStart(2, '0'))
                }
            }
            val key = hexToBytes(keyHex)
            // Upstream tries AES_IV + "'c" then AES_IV. Use 16-byte UTF-8 IVs; also try first 16 bytes.
            val ivCandidates = listOf(AES_IV + "'c", AES_IV)
            for (ivText in ivCandidates) {
                val raw = ivText.toByteArray(Charsets.UTF_8)
                val ivBytes = when {
                    raw.size == 16 -> raw
                    raw.size > 16 -> raw.copyOfRange(0, 16)
                    else -> continue
                }
                val txt = decryptAesCbc(cipherBytes, key, ivBytes) ?: continue
                val obj = runCatching { JSONObject(txt) }.getOrNull()
                if (obj != null) return@runCatching obj
            }
            null
        }.getOrNull()

        private fun decryptAesCbc(cipherBytes: ByteArray, key: ByteArray, iv: ByteArray): String? = runCatching {
            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
            val plain = cipher.doFinal(cipherBytes)
            String(plain, Charsets.UTF_8)
        }.getOrNull()

        private fun hexToBytes(hex: String): ByteArray {
            val clean = hex.trim()
            val out = ByteArray(clean.length / 2)
            var i = 0
            while (i < out.size) {
                val j = i * 2
                out[i] = clean.substring(j, j + 2).toInt(16).toByte()
                i++
            }
            return out
        }
    }
}

private fun JSONObject.optIntOrNull(key: String): Int? {
    if (!has(key) || isNull(key)) return null
    val n = optInt(key, Int.MIN_VALUE)
    return if (n == Int.MIN_VALUE && opt(key)?.toString()?.toIntOrNull() == null) null else opt(key)?.toString()?.toIntOrNull()
}
