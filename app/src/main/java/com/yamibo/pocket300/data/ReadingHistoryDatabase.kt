package com.yamibo.pocket300.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.compose.runtime.Immutable
import androidx.core.database.sqlite.transaction
import com.yamibo.pocket300.api.YamiboThreadDetails
import com.yamibo.pocket300.logging.AppLogger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@Immutable
data class ReadingHistoryEntry(
    val threadId: Int,
    val forumId: Int,
    val subject: String,
    val authorName: String,
    val lastPostAtText: String,
    val lastReadFloor: Int,
    val readAt: Long,
    val authorId: Int? = null,
    val authorAvatarUrl: String? = null,
)

class ReadingHistoryDatabase internal constructor(
    context: Context,
    databaseName: String = DATABASE_NAME,
    eagerLoad: Boolean = true,
) : SQLiteOpenHelper(context, databaseName, null, DATABASE_VERSION) {

    private val entriesLock = Any()
    private val _entries = MutableStateFlow<Map<Int, ReadingHistoryEntry>>(emptyMap())
    val entries: StateFlow<Map<Int, ReadingHistoryEntry>> = _entries.asStateFlow()
    private val initialLoad = CompletableDeferred<Unit>()
    @Volatile
    private var initialLoadCompleted = false

    init {
        if (eagerLoad) {
            refreshEntries()
            initialLoadCompleted = true
            initialLoad.complete(Unit)
        } else {
            initScope.launch {
                try {
                    refreshEntries()
                } finally {
                    initialLoadCompleted = true
                    initialLoad.complete(Unit)
                }
            }
        }
    }

    suspend fun awaitInitialized() {
        initialLoad.await()
    }

    override fun onConfigure(database: SQLiteDatabase) {
        super.onConfigure(database)
        database.enableWriteAheadLogging()
    }

    override fun onCreate(database: SQLiteDatabase) {
        AppLogger.info(TAG) { "Creating reading history database schema version $DATABASE_VERSION" }
        database.execSQL(
            """
            CREATE TABLE reading_history (
                thread_id INTEGER PRIMARY KEY,
                forum_id INTEGER NOT NULL,
                subject TEXT NOT NULL,
                author_name TEXT NOT NULL,
                author_id INTEGER,
                author_avatar_url TEXT,
                last_post_at_text TEXT NOT NULL,
                read_at INTEGER NOT NULL,
                last_read_floor INTEGER NOT NULL DEFAULT 1
            )
            """.trimIndent(),
        )
        createIndexes(database)
    }

    override fun onUpgrade(database: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        AppLogger.info(TAG) { "Upgrading reading history database from version $oldVersion to $newVersion" }
        if (oldVersion < 2) {
            database.execSQL(
                "ALTER TABLE reading_history ADD COLUMN last_read_floor INTEGER NOT NULL DEFAULT 1",
            )
            database.execSQL("DROP INDEX IF EXISTS reading_history_read_at")
            createIndexes(database)
        }
        if (oldVersion < 3) addThreadAuthorColumns(database, "reading_history")
    }

    fun record(thread: YamiboThreadDetails, lastReadFloor: Int, readAt: Long = System.currentTimeMillis()) {
        val normalizedFloor = lastReadFloor.coerceAtLeast(1)
        val entry = ReadingHistoryEntry(
            threadId = thread.id,
            forumId = thread.forumId,
            subject = thread.subject,
            authorName = thread.author.name,
            lastPostAtText = thread.lastPostAtText,
            lastReadFloor = normalizedFloor,
            readAt = readAt,
            authorId = thread.author.id,
            authorAvatarUrl = thread.author.avatarUrl,
        )
        val values = ContentValues(9).apply {
            put("thread_id", thread.id)
            put("forum_id", thread.forumId)
            put("subject", thread.subject)
            put("author_name", thread.author.name)
            put("author_id", thread.author.id)
            put("author_avatar_url", thread.author.avatarUrl)
            put("last_post_at_text", thread.lastPostAtText)
            put("last_read_floor", normalizedFloor)
            put("read_at", readAt)
        }
        val shouldTrimDb = !initialLoadCompleted || run {
            val current = _entries.value
            thread.id !in current && current.size >= MAX_ENTRIES
        }
        writableDatabase.transaction {
            insertWithOnConflict("reading_history", null, values, SQLiteDatabase.CONFLICT_REPLACE)
            if (shouldTrimDb) trimToMaxEntries()
        }
        synchronized(entriesLock) {
            if (!initialLoadCompleted) {
                refreshEntriesLocked()
            } else {
                val current = _entries.value
                val newestReadAt = current.values.firstOrNull()?.readAt
                val updated = LinkedHashMap<Int, ReadingHistoryEntry>(minOf(current.size + 1, MAX_ENTRIES) + 1)
                if (newestReadAt == null || readAt >= newestReadAt) {
                    updated[entry.threadId] = entry
                    for ((id, existing) in current) {
                        if (id == entry.threadId) continue
                        if (updated.size >= MAX_ENTRIES) break
                        updated[id] = existing
                    }
                } else {
                    var inserted = false
                    for ((id, existing) in current) {
                        if (id == entry.threadId) continue
                        if (!inserted && readAt >= existing.readAt) {
                            updated[entry.threadId] = entry
                            inserted = true
                        }
                        if (updated.size >= MAX_ENTRIES) break
                        updated[id] = existing
                    }
                    if (!inserted && updated.size < MAX_ENTRIES) {
                        updated[entry.threadId] = entry
                    }
                }
                _entries.value = updated
            }
        }
        AppLogger.verbose(TAG) {
            "Recorded reading position for thread ${thread.id}; floor=$normalizedFloor"
        }
    }

    fun markRead(
        threads: Collection<CustomListThread>,
        readAt: Long = System.currentTimeMillis(),
    ) {
        if (threads.isEmpty()) return
        val unique = threads.distinctBy(CustomListThread::threadId)
        val values = ContentValues(9)
        writableDatabase.transaction {
            for (thread in unique) {
                values.clear()
                values.put("thread_id", thread.threadId)
                values.put("forum_id", thread.forumId)
                values.put("subject", thread.subject)
                values.put("author_name", thread.authorName)
                values.put("author_id", thread.authorId)
                values.put("author_avatar_url", thread.authorAvatarUrl)
                values.put("last_post_at_text", "")
                values.put("last_read_floor", 1)
                values.put("read_at", readAt)
                insertWithOnConflict(
                    "reading_history",
                    null,
                    values,
                    SQLiteDatabase.CONFLICT_IGNORE,
                )
            }
            trimToMaxEntries()
        }
        refreshEntries()
        AppLogger.info(TAG) { "Marked ${unique.size} threads as read" }
    }

    fun markUnread(threadIds: Collection<Int>) {
        if (threadIds.isEmpty()) return
        val unique = threadIds.distinct()
        writableDatabase.transaction {
            var offset = 0
            while (offset < unique.size) {
                val end = minOf(offset + DELETE_BATCH_SIZE, unique.size)
                val count = end - offset
                val args = Array(count) { i -> unique[offset + i].toString() }
                val placeholders = buildString(count * 2 - 1) {
                    repeat(count) { idx ->
                        if (idx > 0) append(',')
                        append('?')
                    }
                }
                delete("reading_history", "thread_id IN ($placeholders)", args)
                offset = end
            }
        }
        synchronized(entriesLock) {
            if (!initialLoadCompleted) {
                refreshEntriesLocked()
            } else {
                val removeSet = unique.toHashSet()
                val current = _entries.value
                val updated = LinkedHashMap<Int, ReadingHistoryEntry>(current.size)
                var changed = false
                for ((id, entry) in current) {
                    if (id in removeSet) {
                        changed = true
                    } else {
                        updated[id] = entry
                    }
                }
                if (changed) _entries.value = updated
            }
        }
    }

    fun remove(threadId: Int) {
        writableDatabase.delete(
            "reading_history",
            "thread_id = ?",
            arrayOf(threadId.toString()),
        )
        synchronized(entriesLock) {
            if (!initialLoadCompleted) {
                refreshEntriesLocked()
            } else {
                val current = _entries.value
                if (threadId in current) {
                    val updated = LinkedHashMap<Int, ReadingHistoryEntry>(current.size)
                    for ((id, entry) in current) {
                        if (id != threadId) updated[id] = entry
                    }
                    _entries.value = updated
                }
            }
        }
        AppLogger.info(TAG) { "Removed thread $threadId from reading history" }
    }

    fun clearAll() {
        writableDatabase.delete("reading_history", null, null)
        synchronized(entriesLock) {
            _entries.value = emptyMap()
        }
        AppLogger.info(TAG) { "Cleared all reading history entries" }
    }

    fun getAll(): List<ReadingHistoryEntry> = readableDatabase.query(
        "reading_history",
        COLUMNS,
        null,
        null,
        null,
        null,
        "read_at DESC",
    ).use { cursor ->
        buildList(cursor.count) {
            while (cursor.moveToNext()) {
                add(
                    ReadingHistoryEntry(
                        threadId = cursor.getInt(0),
                        forumId = cursor.getInt(1),
                        subject = cursor.getString(2),
                        authorName = cursor.getString(3),
                        lastPostAtText = cursor.getString(4),
                        lastReadFloor = cursor.getInt(5),
                        readAt = cursor.getLong(6),
                        authorId = if (cursor.isNull(7)) null else cursor.getInt(7),
                        authorAvatarUrl = cursor.getString(8),
                    ),
                )
            }
        }
    }

    private fun refreshEntries() {
        synchronized(entriesLock) {
            refreshEntriesLocked()
        }
    }

    private fun refreshEntriesLocked() {
        val map = readableDatabase.query(
            "reading_history",
            COLUMNS,
            null,
            null,
            null,
            null,
            "read_at DESC",
        ).use { cursor ->
            val result = LinkedHashMap<Int, ReadingHistoryEntry>(cursor.count + 1)
            while (cursor.moveToNext()) {
                val entry = ReadingHistoryEntry(
                    threadId = cursor.getInt(0),
                    forumId = cursor.getInt(1),
                    subject = cursor.getString(2),
                    authorName = cursor.getString(3),
                    lastPostAtText = cursor.getString(4),
                    lastReadFloor = cursor.getInt(5),
                    readAt = cursor.getLong(6),
                    authorId = if (cursor.isNull(7)) null else cursor.getInt(7),
                    authorAvatarUrl = cursor.getString(8),
                )
                result[entry.threadId] = entry
            }
            result
        }
        _entries.value = map
    }

    private fun SQLiteDatabase.trimToMaxEntries() {
        execSQL(
            """
            DELETE FROM reading_history
            WHERE thread_id IN (
                SELECT thread_id FROM reading_history ORDER BY read_at DESC LIMIT -1 OFFSET $MAX_ENTRIES
            )
            """.trimIndent(),
        )
    }

    companion object {
        private const val TAG = "ReadingHistoryDatabase"
        private const val DATABASE_NAME = "pocket300.db"
        private const val DATABASE_VERSION = 3
        private const val MAX_ENTRIES = 500
        private const val DELETE_BATCH_SIZE = 200
        private val initScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val COLUMNS = arrayOf(
            "thread_id",
            "forum_id",
            "subject",
            "author_name",
            "last_post_at_text",
            "last_read_floor",
            "read_at",
            "author_id",
            "author_avatar_url",
        )

        private fun createIndexes(database: SQLiteDatabase) {
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS reading_history_read_at_thread_id " +
                    "ON reading_history(read_at DESC, thread_id)",
            )
        }

        @Volatile
        private var instance: ReadingHistoryDatabase? = null

        fun getInstance(context: Context): ReadingHistoryDatabase = instance ?: synchronized(this) {
            instance ?: ReadingHistoryDatabase(
                context = context.applicationContext,
                eagerLoad = false,
            ).also { instance = it }
        }
    }
}
