package com.yamibo.pocket300.api

import java.util.function.LongSupplier
import java.util.function.Predicate
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Bounded in-memory LRU cache with per-entry TTL and striped per-key locking to coalesce
 * concurrent requests for the same key without cancelling unrelated callers.
 */
internal class ApiTtlLruCache<K : Any, V>(
    private val maxEntries: Int,
    private val ttlMillis: Long,
    private val clockMillis: LongSupplier = LongSupplier { System.currentTimeMillis() },
    stripeCount: Int = 32,
) {
    init {
        require(maxEntries > 0) { "maxEntries must be positive" }
        require(ttlMillis >= 0) { "ttlMillis must not be negative" }
        require(stripeCount > 0) { "stripeCount must be positive" }
    }

    private class Entry<K, V>(var key: K, var value: V, var recordedAt: Long, var hash: Int) {
        var bucketNext: Entry<K, V>? = null
        var bucketPrevious: Entry<K, V>? = null
        var older: Entry<K, V>? = null
        var newer: Entry<K, V>? = null
    }

    private val monitor = Any()
    private val locks by lazy { Array(stripeCount) { Mutex() } }
    private var buckets = emptyArray<Entry<K, V>?>()
    private var oldest: Entry<K, V>? = null
    private var newest: Entry<K, V>? = null
    private var size = 0
    private var changes = 0

    fun peek(key: K): V? {
        val now = clockMillis.asLong
        synchronized(monitor) {
            val recent = newest ?: return null
            val entry = if (recent.key === key || key == recent.key) recent else find(key, hash(key)) ?: return null
            if (now - entry.recordedAt >= ttlMillis) {
                remove(entry)
                return null
            }
            if (recent !== entry) promote(entry)
            return entry.value
        }
    }

    fun put(key: K, value: V) {
        val now = clockMillis.asLong
        val hash = hash(key)
        synchronized(monitor) {
            val entry = find(key, hash)
            if (entry == null) {
                add(key, hash, value, now)
            } else {
                entry.value = value
                entry.recordedAt = now
                if (entry !== newest) promote(entry)
            }
        }
    }

    private fun add(key: K, hash: Int, value: V, now: Long) {
        val entry = if (size == maxEntries) {
            val evicted = oldest!!
            remove(evicted)
            evicted.key = key
            evicted.value = value
            evicted.recordedAt = now
            evicted.hash = hash
            evicted
        } else {
            if (size == buckets.size) grow()
            Entry(key, value, now, hash)
        }
        insert(entry)
        append(entry)
        size++
    }

    suspend fun getOrFetch(
        key: K,
        forceRefresh: Boolean = false,
        loader: suspend () -> V,
    ): V = fetch(key, { key }, forceRefresh, loader)

    suspend fun getOrFetch(
        lockKey: Any,
        keyProvider: () -> K,
        forceRefresh: Boolean = false,
        loader: suspend () -> V,
    ): V = fetch(lockKey, keyProvider, forceRefresh, loader)

    private suspend inline fun fetch(
        lockKey: Any,
        keyProvider: () -> K,
        forceRefresh: Boolean,
        noinline loader: suspend () -> V,
    ): V {
        if (!forceRefresh) peek(keyProvider())?.let { return it }
        val stripes = locks
        return stripes[Math.floorMod(lockKey.hashCode(), stripes.size)].withLock {
            if (!forceRefresh) peek(keyProvider())?.let { return@withLock it }
            val loaded = loader()
            put(keyProvider(), loaded)
            loaded
        }
    }

    fun invalidate(key: K) {
        synchronized(monitor) {
            find(key, hash(key))?.let(::remove)
        }
    }

    fun invalidateWhere(predicate: Predicate<K>) {
        synchronized(monitor) {
            var entry = oldest
            while (entry != null) {
                val next = entry.newer
                val before = changes
                val matches = predicate.test(entry.key)
                if (before != changes) throw ConcurrentModificationException()
                if (matches) remove(entry)
                entry = next
            }
        }
    }

    fun clear() {
        synchronized(monitor) {
            buckets = emptyArray()
            oldest = null
            newest = null
            size = 0
            changes++
        }
    }

    private fun hash(key: K): Int {
        val hash = key.hashCode()
        return hash xor (hash ushr 16)
    }

    private fun find(key: K, hash: Int): Entry<K, V>? {
        if (size == 0) return null
        var entry = buckets[hash and buckets.lastIndex]
        while (entry != null) {
            if (entry.hash == hash && (entry.key === key || key == entry.key)) return entry
            entry = entry.bucketNext
        }
        return null
    }

    private fun grow() {
        if (buckets.isEmpty()) {
            buckets = arrayOfNulls(Integer.highestOneBit(maxEntries.coerceAtMost(256)) * 2)
            return
        }
        buckets = arrayOfNulls(buckets.size * 2)
        var entry = oldest
        while (entry != null) {
            insert(entry)
            entry = entry.newer
        }
    }

    private fun insert(entry: Entry<K, V>) {
        val index = entry.hash and buckets.lastIndex
        val head = buckets[index]
        entry.bucketPrevious = null
        entry.bucketNext = head
        head?.bucketPrevious = entry
        buckets[index] = entry
    }

    private fun remove(entry: Entry<K, V>) {
        val previous = entry.bucketPrevious
        val next = entry.bucketNext
        if (previous == null) buckets[entry.hash and buckets.lastIndex] = next else previous.bucketNext = next
        next?.bucketPrevious = previous
        unlink(entry)
        size--
        changes++
    }

    private fun promote(entry: Entry<K, V>) {
        val newer = entry.newer!!
        val older = entry.older
        if (older == null) oldest = newer else older.newer = newer
        newer.older = older
        append(entry)
    }

    private fun unlink(entry: Entry<K, V>) {
        val older = entry.older
        val newer = entry.newer
        if (older == null) oldest = newer else older.newer = newer
        if (newer == null) newest = older else newer.older = older
    }

    private fun append(entry: Entry<K, V>) {
        val recent = newest
        entry.older = recent
        entry.newer = null
        if (recent == null) oldest = entry else recent.newer = entry
        newest = entry
        changes++
    }
}
