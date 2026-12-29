package com.streamflow.app.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateIntegrityTest {

    private val sampleHash = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"

    @Test
    fun parsesSha256SumFormatAndBareDigest() {
        assertEquals(
            sampleHash,
            UpdateIntegrity.parseSha256Checksum("$sampleHash  StreamFlow-v0.17.0.apk"),
        )
        assertEquals(sampleHash, UpdateIntegrity.parseSha256Checksum("  ${sampleHash.uppercase()}\n"))
        assertNull(UpdateIntegrity.parseSha256Checksum("not a hash"))
    }

    @Test
    fun validatesNormalizedHashAndConstantTimeCompare() {
        assertEquals(sampleHash, UpdateIntegrity.normalizeSha256(sampleHash.uppercase()))
        assertNull(UpdateIntegrity.normalizeSha256("abc"))
        assertNull(UpdateIntegrity.normalizeSha256("z".repeat(64)))
        assertTrue(UpdateIntegrity.constantTimeEquals(sampleHash, sampleHash))
        assertFalse(UpdateIntegrity.constantTimeEquals(sampleHash, sampleHash.dropLast(1) + "0"))
    }

    @Test
    fun hashesKnownVectors() {
        assertEquals(sampleHash, UpdateIntegrity.sha256Hex(""))
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            UpdateIntegrity.sha256Hex("abc"),
        )
        assertTrue(UpdateIntegrity.checksumMatches(sampleHash, UpdateIntegrity.sha256Hex(ByteArray(0))))
        assertFalse(UpdateIntegrity.checksumMatches("", sampleHash))
    }
}
