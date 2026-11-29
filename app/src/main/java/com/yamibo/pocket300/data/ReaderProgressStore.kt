package com.yamibo.pocket300.data

import android.content.Context
import androidx.core.content.edit

internal data class ReaderProgress(val textFraction: Float = 0f, val imageIndex: Int = 0)

internal class ReaderProgressStore(
    private val read: () -> String?,
    private val write: (String) -> Unit,
    private val capacity: Int = 200,
) {
    constructor(context: Context) : this(context.getSharedPreferences("reader_progress", Context.MODE_PRIVATE))

    private constructor(preferences: android.content.SharedPreferences) : this(
        read = { preferences.getString("positions", null) },
        write = { value -> preferences.edit { putString("positions", value) } },
    )

    init {
        require(capacity > 0)
    }

    fun load(threadId: Int, postId: Int): ReaderProgress {
        val positions = readPositions()
        val key = threadId to postId
        val position = positions[key] ?: return ReaderProgress()
        if (positions.keys.last() != key) {
            positions.remove(key)
            positions[key] = position
            persist(positions)
        }
        return position
    }

    fun saveText(threadId: Int, postId: Int, fraction: Float) {
        if (!fraction.isFinite()) return
        update(threadId to postId) { it.copy(textFraction = fraction.coerceIn(0f, 1f)) }
    }

    fun saveImage(threadId: Int, postId: Int, index: Int) {
        if (index < 0) return
        update(threadId to postId) { it.copy(imageIndex = index) }
    }

    private fun update(key: Pair<Int, Int>, transform: (ReaderProgress) -> ReaderProgress) {
        val positions = readPositions()
        val previous = positions[key]
        val updated = transform(previous ?: ReaderProgress())
        if (updated == previous && positions.keys.last() == key) return
        positions.remove(key)
        positions[key] = updated
        persist(positions)
    }

    private fun readPositions(): LinkedHashMap<Pair<Int, Int>, ReaderProgress> =
        linkedMapOf<Pair<Int, Int>, ReaderProgress>().apply {
            read().orEmpty().lineSequence().forEach { line ->
                val fields = line.split(':')
                if (fields.size != 4) return@forEach
                val threadId = fields[0].toIntOrNull() ?: return@forEach
                val postId = fields[1].toIntOrNull() ?: return@forEach
                val fraction = fields[2].toFloatOrNull()?.takeIf { it in 0f..1f } ?: return@forEach
                val index = fields[3].toIntOrNull()?.takeIf { it >= 0 } ?: return@forEach
                put(threadId to postId, ReaderProgress(fraction, index))
            }
        }

    private fun persist(positions: Map<Pair<Int, Int>, ReaderProgress>) {
        write(positions.entries.toList().takeLast(capacity).joinToString("\n") { (key, value) ->
            "${key.first}:${key.second}:${value.textFraction}:${value.imageIndex}"
        })
    }
}
