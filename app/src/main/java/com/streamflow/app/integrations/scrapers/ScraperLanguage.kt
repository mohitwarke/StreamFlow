package com.streamflow.app.integrations.scrapers

import java.util.Locale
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

    private val SUBTITLE_NAME_TO_CODE = mapOf(
        "english" to "en", "eng" to "en",
        "spanish" to "es", "spa" to "es",
        "french" to "fr", "fra" to "fr", "fre" to "fr",
        "german" to "de", "deu" to "de", "ger" to "de",
        "italian" to "it", "ita" to "it",
        "portuguese" to "pt", "portuguese (br)" to "pt", "por" to "pt", "pob" to "pt",
        "russian" to "ru", "rus" to "ru",
        "japanese" to "ja", "jpn" to "ja",
        "korean" to "ko", "kor" to "ko",
        "chinese" to "zh", "zho" to "zh", "chi" to "zh",
        "hindi" to "hi", "hin" to "hi",
        "arabic" to "ar", "ara" to "ar",
        "vietnamese" to "vi", "vie" to "vi",
        "indonesian" to "id", "ind" to "id",
        "filipino" to "tl", "tagalog" to "tl", "tgl" to "tl",
        "turkish" to "tr", "tur" to "tr",
        "polish" to "pl", "pol" to "pl",
        "dutch" to "nl", "nld" to "nl", "dut" to "nl",
        "swedish" to "sv", "swe" to "sv",
        "thai" to "th", "tha" to "th",
        "greek" to "el", "ell" to "el", "gre" to "el",
        "hebrew" to "he", "heb" to "he",
        "romanian" to "ro", "ron" to "ro", "rum" to "ro",
        "hungarian" to "hu", "hun" to "hu",
        "czech" to "cs", "ces" to "cs", "cze" to "cs",
        "ukrainian" to "uk", "ukr" to "uk",
        "danish" to "da", "dan" to "da",
        "finnish" to "fi", "fin" to "fi",
        "norwegian" to "no", "nor" to "no",
        "bulgarian" to "bg", "bul" to "bg",
        "croatian" to "hr", "hrv" to "hr",
        "serbian" to "sr", "srp" to "sr",
        "slovak" to "sk", "slk" to "sk", "slo" to "sk",
        "slovenian" to "sl", "slv" to "sl",
        "catalan" to "ca", "cat" to "ca",
        "malay" to "ms", "msa" to "ms", "may" to "ms",
        "tamil" to "ta", "tam" to "ta",
        "telugu" to "te", "tel" to "te",
        "bengali" to "bn", "ben" to "bn",
        "malayalam" to "ml", "mal" to "ml",
        "kannada" to "kn", "kan" to "kn",
        "marathi" to "mr", "mar" to "mr",
        "gujarati" to "gu", "guj" to "gu",
        "punjabi" to "pa", "pan" to "pa",
        "urdu" to "ur", "urd" to "ur",
        "persian" to "fa", "farsi" to "fa", "fas" to "fa", "per" to "fa",
        "swahili" to "sw", "swa" to "sw",
        "afrikaans" to "af", "afr" to "af",
        "lithuanian" to "lt", "lit" to "lt",
        "latvian" to "lv", "lav" to "lv",
        "estonian" to "et", "est" to "et",
    )
    private val SUBTITLE_CODE_RX = Regex("^[a-z]{2,3}(?:[-_][a-z]{2,4})?$")

    /** Maps a caption label (full language name or ISO-639-1/2 code) to a short ISO-639-1 code. */
    fun subtitleLanguageCode(raw: String?): String? {
        val key = raw?.trim()?.lowercase(Locale.US)?.replace('_', '-') ?: return null
        if (key.isEmpty() || key == "und" || key == "unk" || key == "unknown") return null
        SUBTITLE_NAME_TO_CODE[key]?.let { return it }
        val base = key.substringBefore('(').substringBefore('[').substringBefore('-').trim()
        SUBTITLE_NAME_TO_CODE[base]?.let { return it }
        val firstWord = base.substringBefore(' ').substringBefore(':').trim()
        SUBTITLE_NAME_TO_CODE[firstWord]?.let { return it }
        if (SUBTITLE_CODE_RX.matches(key)) {
            val prefix = key.substringBefore('-')
            if (prefix == "und" || prefix == "unk") return null
            return SUBTITLE_NAME_TO_CODE[prefix] ?: prefix
        }
        return null
    }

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
