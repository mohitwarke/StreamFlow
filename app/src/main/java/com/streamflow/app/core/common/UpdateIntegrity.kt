package com.streamflow.app.core.common

import java.security.MessageDigest

/**
 * Pure, JVM-testable helpers for verifying downloaded update artifacts.
 */
object UpdateIntegrity {
    private val SHA256_REGEX = Regex("""\b[a-fA-F0-9]{64}\b""")

    /**
     * Extracts the first 64-character SHA-256 hex digest from a checksum file.
     * Accepts both `sha256sum` format (`<hash>  filename.apk`) and a bare digest.
     */
    fun parseSha256Checksum(raw: String): String? {
        return SHA256_REGEX.find(raw)?.value?.lowercase()
    }

    fun normalizeSha256(raw: String?): String? {
        val candidate = raw?.trim()?.lowercase() ?: return null
        if (candidate.length != 64) return null
        if (!candidate.all { it in '0'..'9' || it in 'a'..'f' }) return null
        return candidate
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun sha256Hex(text: String): String = sha256Hex(text.toByteArray(Charsets.UTF_8))

    /** Constant-time comparison to avoid leaking how many leading hex characters matched. */
    fun constantTimeEquals(a: String, b: String): Boolean {
        val left = a.toByteArray(Charsets.UTF_8)
        val right = b.toByteArray(Charsets.UTF_8)
        if (left.size != right.size) return false
        var diff = 0
        for (i in left.indices) {
            diff = diff or (left[i].toInt() xor right[i].toInt())
        }
        return diff == 0
    }

    fun checksumMatches(expected: String?, actual: String): Boolean {
        val normalized = normalizeSha256(expected) ?: return false
        val actualNormalized = normalizeSha256(actual) ?: return false
        return constantTimeEquals(normalized, actualNormalized)
    }
}
