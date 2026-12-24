package com.streamflow.app.core.common

import java.net.URI

sealed class UrlValidationResult {
    data class Valid(
        val normalizedUrl: String,
        val host: String,
    ) : UrlValidationResult()

    data class Invalid(val reason: String) : UrlValidationResult()
}

object UrlValidator {

    private val SCHEME_PREFIX_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:")
    private val IPV4_REGEX = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")

    /**
     * Validates and normalizes a user-entered website URL.
     * Automatically prepends "https://" when no scheme is provided, and strictly
     * restricts URLs to HTTP and HTTPS schemes.
     */
    fun validateAndNormalize(rawInput: String): UrlValidationResult {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return UrlValidationResult.Invalid("Please enter a website URL.")
        }
        if (trimmed.any { it.isWhitespace() }) {
            return UrlValidationResult.Invalid("URL cannot contain spaces.")
        }

        val withScheme = if (SCHEME_PREFIX_REGEX.containsMatchIn(trimmed)) {
            trimmed
        } else {
            "https://$trimmed"
        }

        val uri = try {
            URI(withScheme)
        } catch (_: Exception) {
            return UrlValidationResult.Invalid("Invalid URL format.")
        }

        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") {
            return UrlValidationResult.Invalid("Only http:// and https:// URLs are supported.")
        }

        val host = uri.host?.lowercase()
        if (host.isNullOrBlank()) {
            return UrlValidationResult.Invalid("Please enter a valid domain name.")
        }

        val isValidHost = host == "localhost" ||
            IPV4_REGEX.matches(host) ||
            (host.contains('.') && !host.startsWith('.') && !host.endsWith('.') && !host.contains(".."))

        if (!isValidHost) {
            return UrlValidationResult.Invalid("Please enter a valid domain (e.g. cinejoy.pk).")
        }

        return UrlValidationResult.Valid(
            normalizedUrl = uri.toASCIIString(),
            host = host,
        )
    }

    fun extractDisplayHost(url: String): String {
        return try {
            val host = URI(url).host?.lowercase().orEmpty()
            host.removePrefix("www.")
        } catch (_: Exception) {
            url
        }
    }

    fun buildFaviconUrl(url: String): String? {
        return try {
            val uri = URI(url)
            val scheme = uri.scheme?.lowercase()
            val host = uri.host?.lowercase()
            if ((scheme == "http" || scheme == "https") && !host.isNullOrBlank()) {
                "$scheme://$host/favicon.ico"
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }
}
