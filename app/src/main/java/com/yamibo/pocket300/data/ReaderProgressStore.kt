package com.yamibo.pocket300.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import java.util.IdentityHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal data class ReaderProgress(val textFraction: Float = 0f, val imageIndex: Int = 0)

internal class ReaderProgressStore private constructor(private val cache: Cache) {
    constructor(
        read: () -> String?,
        write: (String) -> Unit,
        capacity: Int = DEFAULT_CAPACITY,
    ) : this(Cache(read, write, capacity))

    constructor(context: Context) : this(context.getSharedPreferences("reader_progress", Context.MODE_PRIVATE))

    private constructor(preferences: SharedPreferences) : this(
        synchronized(caches) {
            caches.getOrPut(preferences) {
                Cache(
                    read = { preferences.getString("positions", null) },
                    write = { value -> preferences.edit { putString("positions", value) } },
                    capacity = DEFAULT_CAPACITY,
                    writer = DebouncedReaderWrite(),
                )
            }
        },
    )

    fun load(threadId: Int, postId: Int): ReaderProgress = cache.load("$threadId:$postId")

    fun saveText(threadId: Int, postId: Int, fraction: Float) {
        if (!fraction.isFinite()) return
        cache.update("$threadId:$postId") { it.copy(textFraction = fraction.coerceIn(0f, 1f)) }
    }

    fun saveImage(threadId: Int, postId: Int, index: Int) {
        if (index < 0) return
        cache.update("$threadId:$postId") { it.copy(imageIndex = index) }
    }

    private class Cache(
        read: () -> String?,
        private val write: (String) -> Unit,
        private val capacity: Int,
        private val writer: DebouncedReaderWrite? = null,
    ) {
        init {
            require(capacity > 0)
        }

        private var mostRecentKey: String? = null
        private val positions by lazy(LazyThreadSafetyMode.NONE) {
            val entries = LinkedHashMap<String, ReaderProgress>(16, 0.75f, true)
            read().orEmpty().lineSequence().forEach { line ->
                val fields = line.split(':')
                if (fields.size != 4) return@forEach
                val threadId = fields[0].toIntOrNull() ?: return@forEach
                val postId = fields[1].toIntOrNull() ?: return@forEach
                val fraction = fields[2].toFloatOrNull()?.takeIf { it >= 0f && it <= 1f } ?: return@forEach
                val index = fields[3].toIntOrNull()?.takeIf { it >= 0 } ?: return@forEach
                val key = "$threadId:$postId"
                entries[key] = ReaderProgress(fraction, index)
                mostRecentKey = key
                if (entries.size > capacity) entries.remove(entries.keys.first())
            }
            entries
        }

        @Synchronized
        fun load(key: String): ReaderProgress {
            val position = positions[key] ?: return ReaderProgress()
            if (key != mostRecentKey) changed(key)
            return position
        }

        @Synchronized
        fun update(key: String, transform: (ReaderProgress) -> ReaderProgress) {
            val previous = positions[key]
            val updated = transform(previous ?: ReaderProgress())
            if (updated == previous && key == mostRecentKey) return
            positions[key] = updated
            if (positions.size > capacity) positions.remove(positions.keys.first())
            changed(key)
        }

        private fun changed(key: String) {
            mostRecentKey = key
            if (writer == null) persist() else writer.schedule(::persist)
        }

        private fun persist() {
            val snapshot = synchronized(this) { LinkedHashMap(positions) }
            write(snapshot.entries.joinToString("\n") { (key, value) ->
                "$key:${value.textFraction}:${value.imageIndex}"
            })
        }
    }

    private companion object {
        const val DEFAULT_CAPACITY = 200
        val caches = IdentityHashMap<SharedPreferences, Cache>()
    }
}

internal class DebouncedReaderWrite {
    private var pending: Job? = null

    @Synchronized
    fun schedule(write: () -> Unit) {
        pending?.cancel()
        pending = scope.launch {
            delay(150L)
            write()
        }
    }

    private companion object {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    }
}
