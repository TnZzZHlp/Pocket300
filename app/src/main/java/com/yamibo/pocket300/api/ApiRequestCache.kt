package com.yamibo.pocket300.api

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Bounded in-memory LRU cache with per-entry TTL and striped per-key locking to coalesce
 * concurrent requests for the same key without cancelling unrelated callers.
 */
internal class ApiTtlLruCache<K : Any, V>(
    private val maxEntries: Int,
    private val ttlMillis: Long,
    private val clockMillis: () -> Long = { System.currentTimeMillis() },
    stripeCount: Int = 32,
) {
    private data class Entry<V>(
        val value: V,
        val recordedAtMillis: Long,
    )

    private val entries = LinkedHashMap<K, Entry<V>>(16, 0.75f, true)
    private val locks = Array(stripeCount) { Mutex() }

    init {
        require(maxEntries > 0) { "maxEntries must be positive" }
        require(ttlMillis >= 0) { "ttlMillis must not be negative" }
        require(stripeCount > 0) { "stripeCount must be positive" }
    }

    fun peek(key: K): V? {
        val now = clockMillis()
        synchronized(entries) {
            val entry = entries[key] ?: return null
            if (isExpired(entry, now)) {
                entries.remove(key)
                return null
            }
            return entry.value
        }
    }

    fun put(key: K, value: V) {
        val now = clockMillis()
        synchronized(entries) {
            entries[key] = Entry(value, now)
            while (entries.size > maxEntries) {
                entries.remove(entries.keys.first())
            }
        }
    }

    suspend fun getOrFetch(
        key: K,
        forceRefresh: Boolean = false,
        loader: suspend () -> V,
    ): V = getOrFetch(
        lockKey = key,
        keyProvider = { key },
        forceRefresh = forceRefresh,
        loader = loader,
    )

    suspend fun getOrFetch(
        lockKey: Any,
        keyProvider: () -> K,
        forceRefresh: Boolean = false,
        loader: suspend () -> V,
    ): V {
        if (!forceRefresh) {
            peek(keyProvider())?.let { return it }
        }
        return lockFor(lockKey).withLock {
            if (!forceRefresh) {
                peek(keyProvider())?.let { return@withLock it }
            }
            val loaded = loader()
            put(keyProvider(), loaded)
            loaded
        }
    }

    fun invalidate(key: K) {
        synchronized(entries) {
            entries.remove(key)
        }
    }

    fun invalidateWhere(predicate: (K) -> Boolean) {
        synchronized(entries) {
            val iterator = entries.keys.iterator()
            while (iterator.hasNext()) {
                if (predicate(iterator.next())) {
                    iterator.remove()
                }
            }
        }
    }

    fun clear() {
        synchronized(entries) {
            entries.clear()
        }
    }

    private fun isExpired(entry: Entry<V>, nowMillis: Long): Boolean =
        nowMillis - entry.recordedAtMillis >= ttlMillis

    private fun lockFor(key: Any): Mutex =
        locks[Math.floorMod(key.hashCode(), locks.size)]
}
