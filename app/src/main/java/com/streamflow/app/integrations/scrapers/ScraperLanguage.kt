package com.streamflow.app.integrations.scrapers

import java.util.concurrent.ConcurrentHashMap

enum class AudioKind { ORIGINAL, DUB, SUB, DUAL, MULTI, UNKNOWN }

data class AudioInfo(val languages: List<String>, val kind: AudioKind) {
    fun label(): String? = languages.takeIf { it.isNotEmpty() }?.joinToString(" + ")
}

/** Normalizes language/audio markers found in scraper metadata ("Hindi Dub", "Dual Audio", ...). */
object ScraperLanguage {
    private class Lang(val name: String, val rx: Regex)

    private fun l(name: String, rx: String) = Lang(name, Regex(rx, RegexOption.IGNORE_CASE))

    private val LANGS = listOf(
        l("Portuguese (BR)", "\\bpt[-_ ]?br\\b|\\bptbr\\b|brazilian|\\bbrazil\\b"),
        l("Portuguese", "\\bportuguese\\b|\\bpor\\b"),
        l("Spanish (LatAm)", "\\bes[-_ ]?la\\b|\\besla\\b|latino|latam|latin american"),
        l("Spanish", "\\bspanish\\b|castellano|\\bspa\\b|\\besp\\b"),
        l("Hindi", "\\bhindi\\b|\\bhin\\b"),
        l("Tamil", "\\btamil\\b"),
        l("Telugu", "\\btelugu\\b"),
        l("Malayalam", "\\bmalayalam\\b"),
        l("Kannada", "\\bkannada\\b"),
        l("Bengali", "\\bbengali\\b"),
        l("Japanese", "\\bjapanese\\b|\\bjpn\\b|\\bjap\\b"),
        l("Korean", "\\bkorean\\b|\\bkor\\b"),
        l("French", "\\bfrench\\b|\\bfre\\b|\\bfra\\b|\\bvf\\b|\\bvostfr\\b"),
        l("German", "\\bgerman\\b|\\bdeutsch\\b"),
        l("Italian", "\\bitalian\\b"),
        l("Russian", "\\brussian\\b"),
        l("Arabic", "\\barabic\\b"),
        l("Chinese", "\\bchinese\\b|\\bmandarin\\b|\\bcantonese\\b"),
        l("Turkish", "\\bturkish\\b"),
        l("English", "\\benglish\\b|\\beng\\b|\\ben\\b"),
    )

    private val RX_ORIGINAL = Regex("\\boriginal(\\s+audio)?\\b", RegexOption.IGNORE_CASE)
    private val RX_DUB = Regex("\\bdub(bed|s)?\\b", RegexOption.IGNORE_CASE)
    private val RX_SUB = Regex("\\bsub(?:bed|s|titles?|titled)?\\b|softsub|hardsub|\\bvostfr\\b", RegexOption.IGNORE_CASE)
    // Require an explicit audio marker. Bare "dual"/"multi" also appears in source names,
    // quality labels and titles, which previously produced false Multi-Audio badges.
    private val RX_DUAL = Regex("\\bdual[-_ ]?audio\\b", RegexOption.IGNORE_CASE)
    private val RX_MULTI = Regex("\\bmulti[-_ ]?(?:audio|lang\\w*|dub)\\b", RegexOption.IGNORE_CASE)
    private val RX_SUB_BEFORE = Regex("\\b(?:sub(?:title)?s?|subbed|captions?)\\s*[:\\-]?\\s*$", RegexOption.IGNORE_CASE)
    private val RX_SUB_AFTER = Regex(
        "^\\s*[:\\-]?\\s*(?:sub(?:title)?s?|subbed|captions?|e-?subs?|hardsubs?|softsubs?)\\b",
        RegexOption.IGNORE_CASE,
    )

    private val detectCache = ConcurrentHashMap<String, AudioInfo>()

    fun detect(text: String): AudioInfo {
        detectCache[text]?.let { return it }
        val info = detectUncached(text)
        if (detectCache.size >= 4096) detectCache.clear()
        detectCache[text] = info
        return info
    }

    private fun detectUncached(text: String): AudioInfo {
        val t = text.replace('_', ' ').replace('.', ' ')
        val found = ArrayList<String>()
        for (lang in LANGS) {
            val isAudioMention = lang.rx.findAll(t).any { match ->
                !isSubtitleQualified(t, match.range.first, match.range.last + 1)
            }
            if (isAudioMention) {
                val generic = lang.name.substringBefore(" (")
                if (lang.name.contains("(") || found.none { it.substringBefore(" (") == generic }) found += lang.name
            }
        }
        val languages = found.distinct()
        val isOriginal = RX_ORIGINAL.containsMatchIn(t)
        val kind = when {
            RX_MULTI.containsMatchIn(t) || languages.size >= 3 -> AudioKind.MULTI
            RX_DUAL.containsMatchIn(t) || languages.size == 2 -> AudioKind.DUAL
            RX_DUB.containsMatchIn(t) -> AudioKind.DUB
            RX_SUB.containsMatchIn(t) && !isOriginal -> AudioKind.SUB
            isOriginal -> AudioKind.ORIGINAL
            else -> AudioKind.UNKNOWN
        }
        // Never invent a language when the label only mentions subtitles or a generic marker.
        return AudioInfo(languages, kind)
    }

    /**
     * "English subtitles" / "Sub: English" / "English ESub" describe captions, not an audio track.
     * Excluding them prevents a single-language release from being tagged as Dual Audio.
     */
    private fun isSubtitleQualified(t: String, start: Int, end: Int): Boolean {
        val before = t.substring((start - 28).coerceAtLeast(0), start)
        val after = t.substring(end, (end + 28).coerceAtMost(t.length))
        return RX_SUB_BEFORE.containsMatchIn(before) || RX_SUB_AFTER.containsMatchIn(after)
    }

    fun normalisedLabel(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val info = detect(raw)
        val lang = info.label() ?: return null
        val suffix = when (info.kind) {
            AudioKind.DUB -> "Dub"
            AudioKind.SUB -> "Sub"
            AudioKind.ORIGINAL -> "Original"
            else -> null
        }
        return if (suffix != null) "$lang · $suffix" else lang
    }
}
