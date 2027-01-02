// Adapted from upstream GPLv3 native scrapers (see THIRD_PARTY_NOTICES.md). Plain HTTP/JSON/HTML parsing only.
package com.streamflow.app.integrations.scrapers
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Punkflix via the Cinezo player: `punkflix.net/movie/<tmdb>.json` or `/tv/<tmdb>/<s>/<e>.json` (403 without
 * Referer / Origin https://player.cinezo.live) -> `stream.hls` master on media.punkflix.net. Every media request
 * needs the same Referer / Origin, so they are returned as stream headers.
 */
class PunkflixScraper(private val http: ScraperHttp) : NativeScraper {
    override val id = "streamflow-punkflix"
    override val name = "StreamFlow · Punkflix"
    override val description = "Punkflix HLS via Cinezo (multi audio)"
    override val budgetMs = 13_000L

    override suspend fun getStreams(req: ScrapeRequest): List<ScraperResult> =
        try {
            val result = withTimeoutOrNull(12_000L) { run(req) }
            if (result == null) {
                markScrapeFailure("Punkflix timed out", timeout = true)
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
        val path = if (req.isMovie) "movie/${req.tmdbId}.json" else "tv/${req.tmdbId}/${req.season}/${req.episode}.json"
        val data = http.json("https://punkflix.net/$path", HEADERS, timeoutMs = 7_000) ?: return emptyList()
        val hls = data.optJSONObject("stream")?.str("hls") ?: return emptyList()
        if (!hls.startsWith("http", true)) return emptyList()
        val height = data.optJSONObject("quality")?.str("resolution")
            ?.substringAfter('x', "")?.toIntOrNull() ?: 0
        val width = data.optJSONObject("quality")?.str("resolution")
            ?.substringBefore('x', "")?.toIntOrNull() ?: 0
        val quality = when {
            width >= 3000 || height >= 2000 -> "2160p"
            width >= 1800 || height >= 1000 -> "1080p"
            width >= 1200 || height >= 700 -> "720p"
            height > 0 -> "${height}p"
            else -> "1080p"
        }
        val audio = data.optJSONArray("audio")
        val langs = LinkedHashSet<String>()
        if (audio != null) {
            for (i in 0 until audio.length()) {
                val l = audio.optJSONObject(i)?.str("language") ?: continue
                if (l.isNotBlank() && !l.equals("und", true)) langs += l
            }
        }
        val orderedSubtitles = parsePunkflixSubtitles(data.optJSONArray("subtitles"))
        return listOf(
            ScraperResult(
                name = "Punkflix · HLS · $quality",
                title = "Punkflix · " + (data.str("title") ?: "HLS") + " · $quality",
                url = hls,
                quality = quality,
                language = if (langs.isEmpty()) "English" else langs.joinToString(", "),
                provider = "Punkflix",
                type = "hls",
                headers = HEADERS,
                subtitles = orderedSubtitles,
                subtitleCount = orderedSubtitles.size,
            )
        )
    }

    companion object {
        val HEADERS = mapOf(
            "Referer" to "https://player.cinezo.live/",
            "Origin" to "https://player.cinezo.live",
            "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/137.0.0.0 Safari/537.36"
        )

        internal fun parsePunkflixSubtitles(subsArray: org.json.JSONArray?): List<ScraperSubtitle> {
            if (subsArray == null) return emptyList()
            val subtitles = ArrayList<ScraperSubtitle>()
            val seenSubUrls = HashSet<String>()
            for (i in 0 until subsArray.length()) {
                val sub = subsArray.optJSONObject(i) ?: continue
                val subUrl = sub.str("url")?.trim()?.takeIf { it.startsWith("http", ignoreCase = true) } ?: continue
                if (!seenSubUrls.add(subUrl)) continue
                val rawLang = sub.str("language")?.trim().orEmpty()
                val rawTitle = sub.str("title")?.trim().orEmpty()
                val langCode = ScraperLanguage.subtitleLanguageCode(rawLang)
                    ?: ScraperLanguage.subtitleLanguageCode(rawTitle)
                    ?: rawLang.ifBlank { "und" }
                val isForced = rawTitle.contains("forced", ignoreCase = true)
                val isSdh = rawTitle.contains("sdh", ignoreCase = true) || rawTitle.contains("cc", ignoreCase = true)
                val baseLangName = when (langCode.lowercase()) {
                    "en", "eng" -> "English"
                    "hi", "hin" -> "Hindi"
                    "es", "spa" -> "Spanish"
                    "fr", "fra", "fre" -> "French"
                    "de", "deu", "ger" -> "German"
                    "ar", "ara" -> "Arabic"
                    else -> rawLang.ifBlank { rawTitle }.ifBlank { "Subtitle" }
                }
                val label = when {
                    isForced -> "$baseLangName (Forced)"
                    isSdh -> "$baseLangName (SDH)"
                    else -> baseLangName
                }
                val mime = com.streamflow.app.player.SubtitleMimeType.infer(subUrl, null)
                subtitles += ScraperSubtitle(
                    id = "punkflix-sub-$i-${subUrl.hashCode()}",
                    url = subUrl,
                    lang = langCode,
                    addonName = "Punkflix",
                    isStreamProvided = true,
                    headers = HEADERS,
                    label = label,
                    mimeType = mime,
                )
            }
            // Order full tracks before SDH and Forced so auto-selection never picks a 1-line forced track.
            return subtitles.sortedWith(
                compareBy<ScraperSubtitle> {
                    val l = it.label.orEmpty()
                    when {
                        l.contains("Forced", ignoreCase = true) -> 2
                        l.contains("SDH", ignoreCase = true) -> 1
                        else -> 0
                    }
                },
            )
        }
    }
}
