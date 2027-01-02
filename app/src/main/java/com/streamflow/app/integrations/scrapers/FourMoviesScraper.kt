// Adapted from upstream GPLv3 native scrapers (see THIRD_PARTY_NOTICES.md). Plain HTTP/JSON/HTML parsing only.
package com.streamflow.app.integrations.scrapers
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 4Movies: `4movie.in/api/hubcloud` answers by TMDB id with one HLS playlist per audio language (`rawUrl`, signed for a
 * few hours).
 */
class FourMoviesScraper(private val http: ScraperHttp) : NativeScraper {
    override val id = "streamflow-4movies"
    override val name = "StreamFlow · 4Movies"
    override val description = "4Movies HLS (one link per audio language)"
    override val budgetMs = 13_000L

    override suspend fun getStreams(req: ScrapeRequest): List<ScraperResult> =
        try {
            val result = withTimeoutOrNull(12_000L) { run(req) }
            if (result == null) {
                markScrapeFailure("4Movies timed out", timeout = true)
                emptyList()
            } else {
                result
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }

    private suspend fun run(req: ScrapeRequest): List<ScraperResult> {
        if (!Regex("^\\d+$").matches(req.tmdbId)) return emptyList()
        val query = if (req.isMovie) "tmdb=${req.tmdbId}&type=movie"
            else "tmdb=${req.tmdbId}&type=tv&season=${req.season}&episode=${req.episode}"
        val data = http.json("https://4movie.in/api/hubcloud?$query", HEADERS, timeoutMs = 10_000) ?: return emptyList()
        val list = data.optJSONArray("streams") ?: return emptyList()
        val out = ArrayList<ScraperResult>()
        val seen = HashSet<String>()
        for (i in 0 until list.length()) {
            val s = list.optJSONObject(i) ?: continue
            val url = s.str("rawUrl") ?: continue
            if (!url.startsWith("http", true) || !seen.add(url)) continue
            val quality = s.str("quality") ?: "Auto"
            val language = s.str("languageName") ?: "English"
            out += ScraperResult(
                name = "4Movies · HLS · $quality",
                title = "4Movies · $language · $quality",
                url = url,
                quality = quality,
                language = language,
                provider = "4Movies",
                type = if (url.substringBefore('?').contains(".m3u8", ignoreCase = true)) "hls" else "mp4",
                headers = HEADERS
            )
        }
        return out
    }

    private companion object {
        val HEADERS = mapOf(
            "Referer" to "https://4movie.in/",
            "Origin" to "https://4movie.in",
            "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/137.0.0.0 Safari/537.36"
        )
    }
}
