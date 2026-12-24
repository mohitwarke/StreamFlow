package com.streamflow.app.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlValidatorTest {

    @Test
    fun autoPrependsHttpsWhenSchemeOmitted() {
        val result = UrlValidator.validateAndNormalize("cinejoy.pk")
        assertTrue(result is UrlValidationResult.Valid)
        val valid = result as UrlValidationResult.Valid
        assertEquals("https://cinejoy.pk", valid.normalizedUrl)
        assertEquals("cinejoy.pk", valid.host)
    }

    @Test
    fun preservesValidHttpAndHttpsUrls() {
        val httpsResult = UrlValidator.validateAndNormalize("https://cinejoy.pk/movies")
        assertTrue(httpsResult is UrlValidationResult.Valid)
        assertEquals("https://cinejoy.pk/movies", (httpsResult as UrlValidationResult.Valid).normalizedUrl)

        val httpResult = UrlValidator.validateAndNormalize("http://example.com")
        assertTrue(httpResult is UrlValidationResult.Valid)
        assertEquals("http://example.com", (httpResult as UrlValidationResult.Valid).normalizedUrl)
    }

    @Test
    fun rejectsUnsafeSchemes() {
        val unsafeUrls = listOf(
            "javascript:alert(1)",
            "intent://scan/#Intent;scheme=zxing;end",
            "file:///etc/passwd",
            "data:text/html,<h1>Hi</h1>",
            "content://com.android.contacts/data",
        )
        unsafeUrls.forEach { url ->
            val result = UrlValidator.validateAndNormalize(url)
            assertTrue("Expected $url to be rejected", result is UrlValidationResult.Invalid)
        }
    }

    @Test
    fun rejectsBlankAndMalformedHosts() {
        val invalidInputs = listOf("", "   ", "not a url", "https://", "singleword", ".example.com")
        invalidInputs.forEach { input ->
            val result = UrlValidator.validateAndNormalize(input)
            assertTrue("Expected '$input' to be invalid", result is UrlValidationResult.Invalid)
        }
    }

    @Test
    fun buildsFaviconUrlAndExtractsDisplayHost() {
        assertEquals("cinejoy.pk", UrlValidator.extractDisplayHost("https://www.cinejoy.pk/watch"))
        assertEquals("https://cinejoy.pk/favicon.ico", UrlValidator.buildFaviconUrl("https://cinejoy.pk/movies"))
    }
}
