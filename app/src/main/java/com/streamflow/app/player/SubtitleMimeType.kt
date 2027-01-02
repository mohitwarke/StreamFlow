package com.streamflow.app.player

import java.net.URI

/**
 * Shared subtitle MIME type inference and normalization for Media3 ExoPlayer.
 * Handles direct extensions, query-param format hints (e.g. `?format=srt`),
 * and legacy aliases that would otherwise fail Media3's strict parser selection.
 */
object SubtitleMimeType {
    const val TEXT_VTT = "text/vtt"
    const val APPLICATION_SUBRIP = "application/x-subrip"
    const val TEXT_SSA = "text/x-ssa"
    const val APPLICATION_TTML = "application/ttml+xml"

    fun infer(url: String?, declaredMimeType: String? = null): String {
        val fromDeclared = normalizeDeclared(declaredMimeType)
        val raw = url?.trim().orEmpty()
        val path = raw.substringBefore('?').substringBefore('#').lowercase()
        val query = raw.substringAfter('?', "").substringBefore('#').lowercase()

        val fromUrl = when {
            path.endsWith(".vtt") || path.endsWith(".webvtt") -> TEXT_VTT
            path.endsWith(".srt") -> APPLICATION_SUBRIP
            path.endsWith(".ass") || path.endsWith(".ssa") -> TEXT_SSA
            path.endsWith(".ttml") || path.endsWith(".dfxp") || path.endsWith(".xml") -> APPLICATION_TTML
            query.contains("format=vtt") || query.contains("type=vtt") || query.contains(".vtt") || query.contains("webvtt") -> TEXT_VTT
            query.contains("format=srt") || query.contains("type=srt") || query.contains(".srt") || query.contains("subrip") -> APPLICATION_SUBRIP
            query.contains("format=ass") || query.contains("format=ssa") || query.contains(".ass") || query.contains(".ssa") -> TEXT_SSA
            query.contains("format=ttml") || query.contains(".ttml") || query.contains(".dfxp") -> APPLICATION_TTML
            else -> null
        }

        // Prefer an explicit URL extension/format hint over a guessed default; otherwise honor
        // normalized declared MIME, and fall back to SRT (most common for Stremio/addon proxies).
        return fromUrl ?: fromDeclared ?: APPLICATION_SUBRIP
    }

    private fun normalizeDeclared(declared: String?): String? {
        val clean = declared?.trim()?.substringBefore(';')?.lowercase().orEmpty()
        return when (clean) {
            "", "text/plain", "application/octet-stream" -> null
            "text/vtt", "text/x-vtt", "application/vtt" -> TEXT_VTT
            "application/x-subrip", "application/srt", "text/srt", "text/x-subrip", "text/subrip" -> APPLICATION_SUBRIP
            "text/x-ssa", "text/x-ass", "text/ssa", "text/ass", "application/x-ssa" -> TEXT_SSA
            "application/ttml+xml", "application/xml", "text/xml", "application/dfxp+xml" -> APPLICATION_TTML
            else -> clean
        }
    }

    /** Returns true when two URLs share the same host (or parent domain) so video headers stay scoped. */
    fun isSameOriginFamily(firstUrl: String?, secondUrl: String?): Boolean {
        val hostA = extractHost(firstUrl) ?: return false
        val hostB = extractHost(secondUrl) ?: return false
        if (hostA == hostB) return true
        val parentA = rootDomain(hostA)
        val parentB = rootDomain(hostB)
        return parentA == parentB
    }

    private fun extractHost(rawUrl: String?): String? {
        val trimmed = rawUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return runCatching { URI(trimmed).host?.lowercase()?.trimEnd('.') }.getOrNull()
    }

    private val TWO_LABEL_PUBLIC_SUFFIXES = setOf(
        "co.uk", "org.uk", "ac.uk", "gov.uk",
        "com.au", "net.au", "org.au",
        "co.nz", "co.jp", "ne.jp", "or.jp",
        "co.in", "net.in", "org.in",
        "com.br", "com.mx", "co.za", "com.tr",
    )

    private fun rootDomain(host: String): String {
        val parts = host.split('.')
        if (parts.size < 2) return host
        val lastTwo = parts.takeLast(2).joinToString(".")
        return if (lastTwo in TWO_LABEL_PUBLIC_SUFFIXES && parts.size >= 3) {
            parts.takeLast(3).joinToString(".")
        } else {
            lastTwo
        }
    }
}
