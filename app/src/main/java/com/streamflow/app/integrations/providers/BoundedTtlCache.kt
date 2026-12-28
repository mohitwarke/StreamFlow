package com.streamflow.app.integrations.providers

/**
 * Small synchronized LRU cache with a time-to-live, used to keep TMDB JSON responses
 * bounded in memory on 2 GB Android TV devices.
 */
internal class BoundedTtlCache<K : Any, V : Any>(
    private val maxEntries: Int,
    private val ttlMs: Long,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    init {
        require(maxEntries > 0) { "maxEntries must be positive" }
        require(ttlMs > 0L) { "ttlMs must be positive" }
    }

    private data class Entry<V>(val value: V, val expiresAtMs: Long)

    private val entries = object : LinkedHashMap<K, Entry<V>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, Entry<V>>?): Boolean {
            return size > maxEntries
        }
    }

    @Synchronized
    fun get(key: K): V? {
        val entry = entries[key] ?: return null
        if (entry.expiresAtMs <= clock()) {
            entries.remove(key)
            return null
        }
        return entry.value
    }

    @Synchronized
    fun put(key: K, value: V) {
        entries[key] = Entry(value, clock() + ttlMs)
    }

    @Synchronized
    fun clear() {
        entries.clear()
    }

    @Synchronized
    fun size(): Int = entries.size
}
