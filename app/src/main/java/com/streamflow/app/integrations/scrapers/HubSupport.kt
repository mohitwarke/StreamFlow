// Adapted from upstream GPLv3 native scrapers (see THIRD_PARTY_NOTICES.md). Plain HTTP/JSON/HTML parsing only.
package com.streamflow.app.integrations.scrapers
import android.util.Base64
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.net.URLDecoder

/** One playable candidate produced by the HubCloud-family resolvers. */
class HubLink(
    val url: String,
    val server: String,
    val size: String? = null,
    val file: String? = null,
    val headers: Map<String, String> = emptyMap()
)

internal fun String.stripTags(): String =
    replace(Regex("<[^>]+>"), " ").replace("&nbsp;", " ").replace("&amp;", "&").replace(Regex("\\s+"), " ").trim()

internal fun String.htmlUnescape(): String =
    replace(Regex("&#(\\d+);")) { m -> m.groupValues[1].toIntOrNull()?.let { String(Character.toChars(it)) } ?: m.value }
        .replace("&amp;", "&").replace("&#x26;", "&").replace("&quot;", "\"")

internal fun normTitle(s: String): String =
    s.lowercase().replace("&", " and ").replace(Regex("[^a-z0-9]+"), " ").trim()

internal fun qualityNumber(text: String): Int {
    if (Regex("2160p|\\b4k\\b|\\buhd\\b", RegexOption.IGNORE_CASE).containsMatchIn(text)) return 2160
    return Regex("(\\d{3,4})p", RegexOption.IGNORE_CASE).find(text)?.groupValues?.get(1)?.toIntOrNull() ?: 0
}

internal fun qualityLabel(n: Int): String = when {
    n >= 2160 -> "2160p"
    n > 0 -> "${n}p"
    else -> "HD"
}

/** 1080p first, then 720p, then 2160p, then the rest (480p last): same preference as HdHub. */
internal fun qualityRank(n: Int) = when {
    n == 1080 -> 0
    n == 720 -> 1
    n >= 2160 -> 2
    n == 480 -> 4
    else -> 3
}

internal fun sizeOf(text: String): String? =
    Regex("(\\d+(?:\\.\\d+)?)\\s*(GB|MB)", RegexOption.IGNORE_CASE).find(text)?.let { "${it.groupValues[1]} ${it.groupValues[2].uppercase()}" }

internal fun containerType(url: String): String =
    if (Regex("\\.mp4(\\?|&|$)", RegexOption.IGNORE_CASE).containsMatchIn(url)) "mp4" else "mkv"

/** Site domains: read from the community urls.json (domains rotate), with built-in fallbacks. Cached 6 h. */
internal class SiteDomains(
    private val http: ScraperHttp,
    private val urlsJsonUrl: String = URLS_JSON,
) {
    private suspend fun load() {
        val now = System.currentTimeMillis()
        if (now - at < 6 * 3_600_000L && map.isNotEmpty()) return
        if (now - at < 60_000L) return
        loadMutex.withLock {
            val nowLocked = System.currentTimeMillis()
            if (nowLocked - at < 6 * 3_600_000L && map.isNotEmpty()) return@withLock
            if (nowLocked - at < 60_000L) return@withLock
            val r = http.fetch(urlsJsonUrl, timeoutMs = 4_000, maxBytes = 64 * 1024)
            at = System.currentTimeMillis()
            if (r != null && r.ok) {
                val o = runCatching { JSONObject(r.text) }.getOrNull() ?: return@withLock
                val m = HashMap<String, String>()
                o.keys().forEach { k -> o.optString(k).takeIf { it.startsWith("http") }?.let { m[k] = it.trimEnd('/') } }
                map = m
            }
        }
    }

    /** Candidate base URLs for [key]: the published one first, then the fallbacks. */
    suspend fun candidates(key: String, vararg fallbacks: String): List<String> {
        load()
        val now = System.currentTimeMillis()
        if (ScraperHttp.deadHosts.size > 64) {
            ScraperHttp.deadHosts.entries.removeIf { it.value <= now }
        }
        return (listOfNotNull(map[key]) + fallbacks.toList()).map { it.trimEnd('/') }.distinct()
            .filter { (ScraperHttp.deadHosts[ScraperHttp.hostOf(it)] ?: 0L) < now }
    }

    fun markDead(base: String) {
        val host = ScraperHttp.hostOf(base)
        if (host.isNotBlank()) {
            ScraperHttp.deadHosts[host] = System.currentTimeMillis() + 5 * 60_000L
        }
    }

    internal companion object {
        // Shared by every scraper: single-flight urls.json read per process.
        val loadMutex = Mutex()
        @Volatile var at = 0L
        @Volatile var map: Map<String, String> = emptyMap()
        const val URLS_JSON = "https://raw.githubusercontent.com/SaurabhKaperwan/Utils/refs/heads/main/urls.json"

        fun resetForTests() {
            at = 0L
            map = emptyMap()
        }
    }
}

/**
 * Shared link-chain resolvers for the HubCloud family (HubCloud / HubDrive / VCloud / FastDL / GDirect) plus the
 * "greenmotors" redirector. Plain HTTP + regex only (no JS is executed, no gate / captcha is bypassed): when a
 * page does not hand out a link in its HTML, the chain returns nothing.
 */
internal class HubResolver(private val http: ScraperHttp) {
    private val cacheLock = Any()
    private val cache = object : LinkedHashMap<String, Pair<Long, List<HubLink>>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, List<HubLink>>>?): Boolean =
            size > 64
    }

    private suspend fun page(url: String, referer: String? = null, timeoutMs: Long = 8_000): String? {
        val h = HashMap<String, String>()
        h["User-Agent"] = ScraperHttp.SAFARI_UA
        h["Accept"] = "text/html,application/xhtml+xml,*/*;q=0.8"
        if (referer != null) h["Referer"] = referer
        val r = http.fetch(url, h, timeoutMs = timeoutMs, maxBytes = 2 * 1024 * 1024) ?: return null
        return if (r.ok) r.text else null
    }

    private fun rot13(s: String) = s.map {
        when (it) {
            in 'a'..'z' -> 'a' + (it - 'a' + 13) % 26
            in 'A'..'Z' -> 'A' + (it - 'A' + 13) % 26
            else -> it
        }
    }.joinToString("")

    private fun b64(s: String): String? = runCatching {
        String(Base64.decode(s.trim(), Base64.DEFAULT), Charsets.UTF_8)
    }.getOrNull()

    /**
     * greenmotors.* redirector: the page stores `s('o','<payload>')`. payload = base64(base64(rot13(base64(json))))
     * and json.o = base64(target URL). Other hosts pass through untouched.
     */
    suspend fun unwrap(url: String): String? {
        if (!Regex("greenmotors\\.", RegexOption.IGNORE_CASE).containsMatchIn(url)) return url
        val html = page(url, timeoutMs = 7_000) ?: return null
        val payload = Regex("""s\(\s*['"]o['"]\s*,\s*['"]([^'"]+)['"]""").find(html)?.groupValues?.get(1) ?: return null
        val step1 = b64(payload) ?: return null
        val step2 = b64(step1) ?: return null
        val json = b64(rot13(step2)) ?: return null
        val o = runCatching { JSONObject(json).optString("o") }.getOrNull().orEmpty()
        val target = b64(o)?.trim().orEmpty()
        return target.takeIf { it.startsWith("http") }
    }

    /** Resolves any supported release link (greenmotors / hubdrive / hubcloud / hblinks / vcloud / fastdl) to links. */
    suspend fun resolve(rawUrl: String, depth: Int = 0): List<HubLink> {
        if (depth > 3) return emptyList()
        val url = unwrap(rawUrl) ?: return emptyList()
        val now = System.currentTimeMillis()
        synchronized(cacheLock) {
            cache[url]?.let { (ts, links) ->
                val ttl = if (links.isEmpty()) 60_000L else 300_000L
                if (now - ts < ttl) return links
                cache.remove(url)
            }
        }
        val host = ScraperHttp.hostOf(url).lowercase()
        val out: List<HubLink> = when {
            host.contains("hubcloud") -> hubcloud(url)
            host.contains("vcloud") -> vcloud(url)
            host.contains("fastdl") -> listOfNotNull(fastdl(url))
            host.contains("hubdrive") || host.contains("hblinks") -> {
                val html = page(url) ?: return emptyList()
                val next = Regex("""href=["'](https?://[^"']*(?:hubcloud|vcloud)[^"']*)["']""", RegexOption.IGNORE_CASE)
                    .find(html)?.groupValues?.get(1)?.htmlUnescape()
                if (next != null) resolve(next, depth + 1) else emptyList()
            }
            else -> emptyList()
        }
        synchronized(cacheLock) {
            cache[url] = System.currentTimeMillis() to out
        }
        return out
    }

    /** hubcloud.*\/drive|video/<id> -> gamerxyt hubcloud.php page -> server buttons. */
    suspend fun hubcloud(url: String): List<HubLink> {
        val html = page(url) ?: return emptyList()
        val gate = Regex("""var\s+url\s*=\s*['"]([^'"]+)['"]""").find(html)?.groupValues?.get(1)
            ?: Regex("""href=["'](https?://[^"']*hubcloud\.php[^"']*)["']""", RegexOption.IGNORE_CASE).find(html)?.groupValues?.get(1)
            ?: return emptyList()
        return serverPage(gate.htmlUnescape(), ScraperHttp.hostOf(url).let { "https://$it/" })
    }

    /** vcloud.* page: `var url = atob(atob('..'))` -> same server list as HubCloud. */
    suspend fun vcloud(url: String): List<HubLink> {
        val html = page(url) ?: return emptyList()
        val enc = Regex("""atob\(\s*atob\(\s*['"]([^'"]+)['"]""").find(html)?.groupValues?.get(1)
        val next = enc?.let { b64(it)?.let { s -> b64(s) } }?.takeIf { it.startsWith("http") }
        return if (next != null) serverPage(next, url) else parseServers(html)
    }

    private suspend fun serverPage(url: String, referer: String): List<HubLink> {
        val html = page(url, referer) ?: return emptyList()
        return parseServers(html)
    }

    private suspend fun parseServers(html: String): List<HubLink> {
        val size = Regex("""id=["']size["'][^>]*>([^<]+)""").find(html)?.groupValues?.get(1)?.trim()
            ?: sizeOf(Regex("""File Size[^<]*<[^>]*>([^<]+)""").find(html)?.groupValues?.get(1).orEmpty())
        val file = Regex("<title>([^<]+)</title>", RegexOption.IGNORE_CASE).find(html)?.groupValues?.get(1)?.trim()
        val anchors = Regex("""<a\s[^>]*href=["']([^"']+)["'][^>]*class=["'][^"']*btn[^"']*["'][^>]*>(.*?)</a>|<a\s[^>]*class=["'][^"']*btn[^"']*["'][^>]*href=["']([^"']+)["'][^>]*>(.*?)</a>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)).findAll(html).toList()
        val direct = ArrayList<HubLink>()
        val redirects = ArrayList<Pair<String, String>>()
        for (m in anchors) {
            val href = (m.groupValues[1].ifEmpty { m.groupValues[3] }).htmlUnescape()
            val label = (m.groupValues[2].ifEmpty { m.groupValues[4] }).stripTags()
            if (!href.startsWith("http")) continue
            val h = href.lowercase()
            when {
                h.contains("/tg/go") || h.contains("t.me/") || h.contains("/admin") || h.contains("google.com/search") -> {}
                h.contains("r2.cloudflarestorage.com") -> direct += HubLink(href, "FSLv2", size, file)
                h.contains("pixeldrain") -> {
                    val id = Regex("/(?:u|api/file)/([A-Za-z0-9]+)").find(href)?.groupValues?.get(1)
                    val origin = Regex("^https?://[^/]+").find(href)?.value
                    if (id != null && origin != null) direct += HubLink("$origin/api/file/$id?download", "PixelDrain", size, file)
                }
                h.contains("workers.dev") && Regex("\\.(mkv|mp4|m4v|webm)(\\?|$)", RegexOption.IGNORE_CASE).containsMatchIn(href) ->
                    direct += HubLink(href, "Download File", size, file)
                label.contains("FSL", true) && Regex("\\.(mkv|mp4)(\\?|$)", RegexOption.IGNORE_CASE).containsMatchIn(href) ->
                    direct += HubLink(href, "FSL", size, file)
                label.contains("10Gbps", true) || label.contains("Pixel", true) || h.contains("pixel.hubcloud") || Regex("//gpdl\\d*\\.").containsMatchIn(h) ->
                    redirects += href to "10Gbps"
            }
        }
        // 10Gbps / PixelServer hops 302 through workers + cryptonewz to a Google video URL: follow, never execute anything.
        val resolved = redirects.take(2).mapNotNull { (href, label) -> followRedirect(href)?.let { HubLink(it, label, size, file) } }
        return (direct + resolved).distinctBy { it.url }
    }

    private suspend fun followRedirect(href: String): String? {
        val r = http.fetch(
            href,
            mapOf("User-Agent" to ScraperHttp.SAFARI_UA, "Range" to "bytes=0-0"),
            timeoutMs = 8_000, maxBytes = 1
        ) ?: return null
        val final = r.finalUrl
        val link = Regex("[?&]link=(https?[^&]+)").find(final)?.groupValues?.get(1)
        val picked = link?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) } ?: final
        return picked.takeIf { r.ok && Regex("googleusercontent|\\.mkv|\\.mp4|workers\\.dev", RegexOption.IGNORE_CASE).containsMatchIn(it) }
    }

    /** fastdl.beer/embed?download=ID -> `var reurl = ".../dl.php?link=<google url>"`. */
    suspend fun fastdl(url: String): HubLink? {
        val html = page(url) ?: return null
        val re = Regex("""reurl\s*=\s*["']([^"']+)["']""").find(html)?.groupValues?.get(1) ?: return null
        val link = Regex("[?&]link=(https?[^&]+)").find(re)?.groupValues?.get(1)?.let {
            runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it)
        } ?: re
        return link.takeIf { it.startsWith("http", ignoreCase = true) }?.let { HubLink(it, "G-Direct") }
    }

    /** hshare.lol/?id=<file> -> HindShare page -> gdirect.online redirect page -> Google video URL. */
    suspend fun hshare(url: String): HubLink? {
        val r = http.fetch(url, mapOf("User-Agent" to ScraperHttp.SAFARI_UA), timeoutMs = 7_000, maxBytes = 512 * 1024) ?: return null
        if (!r.ok) return null
        val html = r.text
        val size = Regex("Size:\\s*(?:</strong>)?\\s*([\\d.]+\\s*[GM]B)", RegexOption.IGNORE_CASE).find(html)?.groupValues?.get(1)
        val gd = Regex("""href=["'](https?://gdirect\.[^"']+)["']""", RegexOption.IGNORE_CASE).find(html)?.groupValues?.get(1)?.htmlUnescape()
            ?: return null
        val g = page(gd, referer = r.finalUrl.ifEmpty { "https://hshare.lol/" }, timeoutMs = 7_000) ?: return null
        val video = Regex("""https://video-downloads\.googleusercontent\.com/[^"'\s<>]+""").find(g)?.value?.htmlUnescape() ?: return null
        return HubLink(video, "GDirect", size)
    }
}

/** A release link plus the page context it was found under. */
internal class HubCand(
    val link: HubLink,
    val title: String,
    val quality: Int,
    val size: String?,
    val langText: String
)

/**
 * Range-probes every candidate (head + tail checks in [ScraperHttp.isVideo]) concurrently and keeps only the
 * playable ones, best quality first. Dead / HTML / Cloudflare-challenge answers never reach the list.
 */
internal suspend fun ScraperHttp.verifyAndMap(
    cands: List<HubCand>,
    provider: String,
    timeoutMs: Long = 9_000
): List<ScraperResult> {
    val ok = parallelUntil<HubCand, HubCand>(
        items = cands.distinctBy { it.link.url }.sortedBy { qualityRank(it.quality) }.take(12),
        timeoutMs = timeoutMs,
        maxConcurrency = 4,
        overallTimeoutMs = timeoutMs,
    ) { c ->
        if (probeVideoStatus(c.link.url, c.link.headers, timeoutMs = (timeoutMs - 1_500).coerceAtLeast(2_000L)) == ScraperHttp.VideoProbeOutcome.ALIVE) {
            c
        } else {
            null
        }
    }
    return ok.sortedWith(compareBy<HubCand>({ qualityRank(it.quality) }, { it.link.server })).map { c ->
        val clean = c.title.replace(Regex("\\.(mkv|mp4|avi|webm|m4v)$", RegexOption.IGNORE_CASE), "")
            .replace('.', ' ').replace('_', ' ').trim()
        ScraperResult(
            name = "$provider · ${c.link.server} · ${qualityLabel(c.quality)}",
            title = clean.ifBlank { provider },
            language = ScraperLanguage.normalisedLabel("${c.langText} ${c.title}"),
            url = c.link.url,
            quality = qualityLabel(c.quality),
            size = (c.link.size ?: c.size)?.takeIf { it.isNotBlank() },
            provider = provider,
            type = containerType(c.link.url),
            headers = c.link.headers
        )
    }
}

/** True when the release title is for the requested title (+ year for movies, within one year). */
internal fun titleMatches(candidate: String, title: String, year: String, isMovie: Boolean): Boolean {
    if (title.isBlank()) return false
    val normalizedCandidate = normTitle(candidate)
    val c = " $normalizedCandidate "
    val t = normTitle(title)
    val variants = linkedSetOf(t, t.removePrefix("the ")).filter { it.isNotEmpty() }
    if (variants.none { c.contains(" $it ") }) return false
    if (isMovie && year.length == 4) {
        val expectedYear = year.toIntOrNull() ?: return true
        val titleYearNumbers = variants.flatMap { it.split(' ') }
            .mapNotNull { it.toIntOrNull() }
            .filter { it in 1900..2099 }
            .toSet()
        val candidateYears = Regex("(?<!\\d)(19|20)\\d{2}(?!\\d)").findAll(normalizedCandidate)
            .mapNotNull { it.value.toIntOrNull() }
            .filterNot { it in titleYearNumbers }
            .toList()
        if (candidateYears.isNotEmpty() && candidateYears.none { Math.abs(it - expectedYear) <= 1 }) return false
    }
    return true
}
