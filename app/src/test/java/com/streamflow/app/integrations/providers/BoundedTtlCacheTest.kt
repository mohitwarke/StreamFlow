package com.streamflow.app.integrations.providers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BoundedTtlCacheTest {

    @Test
    fun expiresEntriesAfterTtl() {
        var now = 1_000L
        val cache = BoundedTtlCache<String, String>(maxEntries = 4, ttlMs = 500L) { now }

        cache.put("a", "value-a")
        assertEquals("value-a", cache.get("a"))
        assertEquals(1, cache.size())

        now += 499L
        assertEquals("value-a", cache.get("a"))
        now += 1L
        assertNull(cache.get("a"))
        assertEquals(0, cache.size())
    }

    @Test
    fun evictsLeastRecentlyUsedEntryPastCapacity() {
        var now = 0L
        val cache = BoundedTtlCache<String, String>(maxEntries = 2, ttlMs = 10_000L) { now }

        cache.put("a", "1")
        cache.put("b", "2")
        assertEquals("1", cache.get("a")) // touch "a" so "b" becomes the eldest
        cache.put("c", "3")

        assertEquals(2, cache.size())
        assertEquals("1", cache.get("a"))
        assertNull(cache.get("b"))
        assertEquals("3", cache.get("c"))
    }

    @Test
    fun overwriteRefreshesValueAndExpiryAndClearEmpties() {
        var now = 0L
        val cache = BoundedTtlCache<String, String>(maxEntries = 4, ttlMs = 100L) { now }

        cache.put("key", "old")
        now = 80L
        cache.put("key", "new")
        now = 150L
        assertEquals("new", cache.get("key"))
        now = 181L
        assertNull(cache.get("key"))

        cache.put("x", "y")
        cache.clear()
        assertEquals(0, cache.size())
        assertNull(cache.get("x"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidConfiguration() {
        BoundedTtlCache<String, String>(maxEntries = 0, ttlMs = 100L)
    }
}
