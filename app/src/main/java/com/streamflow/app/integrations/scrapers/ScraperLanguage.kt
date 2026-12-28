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
    private val RX_SUB = Regex("\\bsub(bed|s|titled)?\\b|softsub|hardsub|\\bvostfr\\b", RegexOption.IGNORE_CASE)
    private val RX_DUAL = Regex("\\bdual([-_ ]?audio)?\\b", RegexOption.IGNORE_CASE)
    private val RX_MULTI = Regex("\\bmulti([-_ ]?(audio|lang\\w*))?\\b", RegexOption.IGNORE_CASE)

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
            if (lang.rx.containsMatchIn(t)) {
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
        var langs = languages
        if (langs.isEmpty()) {
            langs = when (kind) {
                AudioKind.ORIGINAL, AudioKind.DUB -> listOf("English")
                AudioKind.SUB -> listOf("Japanese")
                else -> emptyList()
            }
        }
        if (kind == AudioKind.SUB && langs == listOf("English")) langs = listOf("Japanese")
        return AudioInfo(langs, kind)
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
