package com.streamflow.app.player

/**
 * Turns Media3 audio-track metadata into readable labels. HLS/DASH manifests commonly expose
 * ISO 639-1/2 language codes without a display label; showing raw codes such as "HIN" made
 * alternate tracks hard to recognize.
 */
object AudioTrackLabels {
    private val languageNames = mapOf(
        "ar" to "Arabic", "ara" to "Arabic",
        "bn" to "Bengali", "ben" to "Bengali",
        "cs" to "Czech", "ces" to "Czech", "cze" to "Czech",
        "da" to "Danish", "dan" to "Danish",
        "de" to "German", "deu" to "German", "ger" to "German",
        "el" to "Greek", "ell" to "Greek", "gre" to "Greek",
        "en" to "English", "eng" to "English",
        "es" to "Spanish", "spa" to "Spanish",
        "fa" to "Persian", "fas" to "Persian", "per" to "Persian",
        "fi" to "Finnish", "fin" to "Finnish",
        "fil" to "Filipino", "tl" to "Filipino",
        "fr" to "French", "fra" to "French", "fre" to "French",
        "gu" to "Gujarati", "guj" to "Gujarati",
        "he" to "Hebrew", "heb" to "Hebrew",
        "hi" to "Hindi", "hin" to "Hindi",
        "hu" to "Hungarian", "hun" to "Hungarian",
        "id" to "Indonesian", "ind" to "Indonesian",
        "it" to "Italian", "ita" to "Italian",
        "ja" to "Japanese", "jpn" to "Japanese",
        "kn" to "Kannada", "kan" to "Kannada",
        "ko" to "Korean", "kor" to "Korean",
        "ml" to "Malayalam", "mal" to "Malayalam",
        "mr" to "Marathi", "mar" to "Marathi",
        "ms" to "Malay", "msa" to "Malay", "may" to "Malay",
        "nl" to "Dutch", "nld" to "Dutch", "dut" to "Dutch",
        "no" to "Norwegian", "nor" to "Norwegian",
        "pa" to "Punjabi", "pan" to "Punjabi",
        "pl" to "Polish", "pol" to "Polish",
        "pt" to "Portuguese", "por" to "Portuguese",
        "ro" to "Romanian", "ron" to "Romanian", "rum" to "Romanian",
        "ru" to "Russian", "rus" to "Russian",
        "sv" to "Swedish", "swe" to "Swedish",
        "ta" to "Tamil", "tam" to "Tamil",
        "te" to "Telugu", "tel" to "Telugu",
        "th" to "Thai", "tha" to "Thai",
        "tr" to "Turkish", "tur" to "Turkish",
        "uk" to "Ukrainian", "ukr" to "Ukrainian",
        "ur" to "Urdu", "urd" to "Urdu",
        "vi" to "Vietnamese", "vie" to "Vietnamese",
        "zh" to "Chinese", "zho" to "Chinese", "chi" to "Chinese",
    )

    fun display(label: String?, language: String?, index: Int): String {
        val trimmedLabel = label?.trim().orEmpty()
        if (trimmedLabel.isNotEmpty()) return trimmedLabel
        val code = language
            ?.trim()
            ?.lowercase()
            ?.substringBefore('-')
            ?.substringBefore('_')
            .orEmpty()
        if (code.isEmpty() || code == "und" || code == "unknown" || code == "unk") {
            return "Audio $index"
        }
        return languageNames[code] ?: code.uppercase()
    }

    /**
     * Matches a stored per-series preference against a newly discovered option label.
     * Older builds saved raw ISO codes such as "HIN"; those still resolve to "Hindi".
     */
    fun matchesPreference(savedLabel: String, optionLabel: String): Boolean {
        if (optionLabel.equals(savedLabel, ignoreCase = true)) return true
        val mapped = display(label = null, language = savedLabel, index = 1)
        return optionLabel.equals(mapped, ignoreCase = true)
    }
}
