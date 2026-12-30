// Adapted from upstream GPLv3 native scrapers (see THIRD_PARTY_NOTICES.md). Plain HTTP/JSON/HTML parsing only.
package com.streamflow.app.integrations.scrapers
import com.streamflow.app.integrations.debrid.videoMimeTypeForFileName
import org.json.JSONObject

/**
 * Torrentio (torrentio.strem.fun): the public Stremio addon API, queried by IMDb id. It only returns torrents, so every
 * result carries an `infoHash` plus a `torrent://<hash>/<fileIdx>` url. StreamFlow resolves those hashes through the
 * configured debrid provider and forwards the unrestricted link + MIME hint to Media3; no direct url exists without a
 * debrid key. Zero-seeder and CAM / TS releases are dropped; the best ~15 are kept.
 */
class TorrentioScraper(private val http: ScraperHttp) : NativeScraper {
    override val id = "streamflow-torrentio"
    override val name = "StreamFlow · Torrentio"
    override val description = "Torrentio torrents (Debrid)"
    override val budgetMs = 18_000L

    private val domains = SiteDomains(http)

    private class Row(
        val hash: String,
        val fileIdx: Int?,
        val release: String,
        val q: Int,
        val seeders: Int,
        val size: String?,
        val site: String?,
        val fileName: String?,
    )

    override suspend fun getStreams(req: ScrapeRequest): List<ScraperResult> {
        if (!Regex("^\\d+$").matches(req.tmdbId)) return emptyList()
        val brief = http.tmdbBrief(if (req.isMovie) "movie" else "tv", req.tmdbId)
        if (!Regex("^tt\\d+$").matches(brief.imdbId)) return emptyList()
        val bases = domains.candidates("torrentio", "https://torrentio.strem.fun").take(2)
        val path = if (req.isMovie) "movie/${brief.imdbId}.json" else "series/${brief.imdbId}:${req.season}:${req.episode}.json"
        var streams: org.json.JSONArray? = null
        for (base in bases) {
            val json = http.json(
                "$base/stream/$path",
                mapOf("User-Agent" to ScraperHttp.SAFARI_UA, "Accept" to "application/json"),
                timeoutMs = 10_000
            )
            if (json == null) {
                domains.markDead(base)
                continue
            }
            streams = json.optJSONArray("streams")
            if (streams != null) break
        }
        if (streams == null) return emptyList()

        val rows = ArrayList<Row>()
        for (i in 0 until streams.length()) {
            val s = streams.optJSONObject(i) ?: continue
            runCatching { toRow(s) }.getOrNull()?.let { rows += it }
        }
        return rows
            .distinctBy { it.hash + ":" + (it.fileIdx ?: -1) }
            .sortedWith(compareByDescending<Row> { it.q }.thenByDescending { it.seeders })
            .take(MAX_RESULTS)
            .map { toResult(it) }
    }

    private fun toRow(s: JSONObject): Row? {
        val hash = s.str("infoHash")?.trim()?.lowercase() ?: return null
        if (!Regex("^[0-9a-f]{40}$").matches(hash)) return null
        val label = s.str("name").orEmpty().replace('\n', ' ')
        val title = s.str("title").orEmpty()
        val seeders = Regex("👤\\s*(\\d+)").find(title)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        if (seeders <= 0) return null
        if (CAM.containsMatchIn("$label $title")) return null
        val size = Regex("💾\\s*([\\d.,]+\\s*(?:GB|MB|TB))", RegexOption.IGNORE_CASE).find(title)?.groupValues?.get(1)
            ?.replace(Regex("\\s+"), " ")
        val site = Regex("⚙️?\\s*([^\\n]+)").find(title)?.groupValues?.get(1)?.trim()
        val hintFileName = s.optJSONObject("behaviorHints")?.str("filename")?.trim()?.takeIf { it.isNotEmpty() }
        val release = (title.lines().firstOrNull { it.isNotBlank() && !it.startsWith("👤") }
            ?: hintFileName ?: "").trim()
        val q = qualityNumber("$label $release")
        val idx = if (s.has("fileIdx") && !s.isNull("fileIdx")) s.optInt("fileIdx", -1).takeIf { it >= 0 } else null
        return Row(hash, idx, release, q, seeders, size, site, hintFileName)
    }

    private fun toResult(r: Row): ScraperResult {
        val quality = qualityLabel(r.q)
        return ScraperResult(
            name = "Torrentio · ${r.site ?: "P2P"} · $quality",
            title = r.release.ifBlank { "Torrentio" },
            language = ScraperLanguage.normalisedLabel(r.release),
            // torrent://<hash>/<fileIdx> is the form Stream.getEffectiveFileIdx() parses; infoHash is set as well.
            url = "torrent://${r.hash}" + (r.fileIdx?.let { "/$it" }.orEmpty()),
            quality = quality,
            size = r.size,
            provider = "Torrentio",
            type = "torrent",
            seeders = r.seeders,
            infoHash = r.hash,
            fileIdx = r.fileIdx,
            fileName = r.fileName,
            mimeType = videoMimeTypeForFileName(r.fileName),
            headers = null
        )
    }

    private companion object {
        const val MAX_RESULTS = 15
        val CAM = Regex(
            "(?<![A-Za-z0-9])(?:HD[ ._-]?)?(?:CAM(?:Rip)?|TS|TC|HDTS|HDTC|TELESYNC|TELECINE|SCR|SCREENER)(?![A-Za-z0-9])",
            RegexOption.IGNORE_CASE
        )
    }
}
