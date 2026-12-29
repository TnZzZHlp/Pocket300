package com.yamibo.pocket300.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.core.database.sqlite.transaction
import com.yamibo.pocket300.api.YamiboSearchThread
import com.yamibo.pocket300.api.YamiboThreadSearchType
import com.yamibo.pocket300.logging.AppLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal class BangumiSubjectAlreadyBoundException : IllegalStateException()

internal data class CustomListAutoRefreshSchedule(
    val id: Long,
    val lastSyncedAt: Long?,
    val autoRefreshIntervalHours: Int,
)

class CustomListDatabase internal constructor(
    context: Context,
    databaseName: String = DATABASE_NAME,
    eagerLoad: Boolean = true,
) : SQLiteOpenHelper(context, databaseName, null, DATABASE_VERSION) {

    private val _listCount = MutableStateFlow(0)
    val listCount: StateFlow<Int> = _listCount.asStateFlow()

    init {
        if (eagerLoad) {
            refreshListCount()
        } else {
            initScope.launch { refreshListCount() }
        }
    }

    override fun onConfigure(database: SQLiteDatabase) {
        super.onConfigure(database)
        database.enableWriteAheadLogging()
        database.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(database: SQLiteDatabase) {
        AppLogger.info(TAG) { "Creating custom list database schema version $DATABASE_VERSION" }
        database.execSQL(
            """
            CREATE TABLE custom_lists (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                keywords TEXT NOT NULL,
                search_type TEXT NOT NULL DEFAULT 'title',
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL,
                last_synced_at INTEGER,
                auto_refresh_interval_hours INTEGER NOT NULL DEFAULT 24,
                auto_download_new_threads INTEGER NOT NULL DEFAULT 0,
                auto_delete_after_image_reading INTEGER NOT NULL DEFAULT 0,
                search_forum_id INTEGER,
                search_forum_name TEXT,
                quick_reader_post_index INTEGER NOT NULL DEFAULT 1,
                quick_reader_mode TEXT NOT NULL DEFAULT 'auto',
                quick_reader_resume_last_floor INTEGER NOT NULL DEFAULT 1,
                quick_reader_navigation TEXT NOT NULL DEFAULT 'auto'
            )
            """.trimIndent(),
        )
        database.execSQL(
            """
            CREATE TABLE custom_list_threads (
                list_id INTEGER NOT NULL,
                thread_id INTEGER NOT NULL,
                forum_id INTEGER NOT NULL,
                forum_name TEXT NOT NULL,
                subject TEXT NOT NULL,
                author_name TEXT NOT NULL,
                author_id INTEGER,
                author_avatar_url TEXT,
                created_at_text TEXT NOT NULL,
                excerpt TEXT,
                reply_count INTEGER NOT NULL,
                view_count INTEGER NOT NULL,
                web_url TEXT NOT NULL,
                PRIMARY KEY (list_id, thread_id),
                FOREIGN KEY (list_id) REFERENCES custom_lists(id) ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        database.execSQL(
            """
            CREATE TABLE custom_list_exclusions (
                list_id INTEGER NOT NULL,
                thread_id INTEGER NOT NULL,
                excluded_at INTEGER NOT NULL,
                PRIMARY KEY (list_id, thread_id),
                FOREIGN KEY (list_id) REFERENCES custom_lists(id) ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        database.execSQL(
            "CREATE INDEX custom_list_threads_list_id ON custom_list_threads(list_id, thread_id DESC)",
        )
        createAutoDownloadsTable(database)
        database.createBangumiTable()
    }

    override fun onUpgrade(database: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        AppLogger.info(TAG) { "Upgrading custom list database from version $oldVersion to $newVersion" }
        if (oldVersion < 2) {
            database.execSQL(
                "ALTER TABLE custom_lists ADD COLUMN search_type TEXT NOT NULL DEFAULT 'title'",
            )
        }
        if (oldVersion < 3) {
            database.execSQL(
                "ALTER TABLE custom_lists ADD COLUMN auto_refresh_interval_hours INTEGER NOT NULL DEFAULT 24",
            )
        }
        if (oldVersion < 4) {
            database.execSQL(
                "ALTER TABLE custom_lists ADD COLUMN auto_download_new_threads INTEGER NOT NULL DEFAULT 0",
            )
            database.execSQL(
                "ALTER TABLE custom_lists ADD COLUMN auto_delete_after_image_reading INTEGER NOT NULL DEFAULT 0",
            )
            createAutoDownloadsTable(database)
        }
        if (oldVersion < 5) addThreadAuthorColumns(database, "custom_list_threads")
        if (oldVersion < 6) database.createBangumiTable()
        if (oldVersion < 7) {
            database.execSQL("ALTER TABLE custom_lists ADD COLUMN search_forum_id INTEGER")
            database.execSQL("ALTER TABLE custom_lists ADD COLUMN search_forum_name TEXT")
        }
        if (oldVersion < 8) {
            database.execSQL(
                "ALTER TABLE custom_lists ADD COLUMN quick_reader_post_index INTEGER NOT NULL DEFAULT 1",
            )
            database.execSQL(
                "ALTER TABLE custom_lists ADD COLUMN quick_reader_mode TEXT NOT NULL DEFAULT 'text'",
            )
            database.execSQL(
                "ALTER TABLE custom_lists ADD COLUMN quick_reader_resume_last_floor INTEGER NOT NULL DEFAULT 1",
            )
        }
        if (oldVersion < 9) {
            database.execSQL(
                "ALTER TABLE custom_lists ADD COLUMN quick_reader_navigation TEXT NOT NULL DEFAULT 'auto'",
            )
        }
        if (oldVersion < 10) {
            database.execSQL(
                "UPDATE custom_lists SET quick_reader_mode = 'auto' WHERE quick_reader_mode = 'text'",
            )
        }
    }

    fun createList(
        name: String,
        keywords: List<String>,
        searchType: YamiboThreadSearchType,
        now: Long = System.currentTimeMillis(),
        autoRefreshIntervalHours: Int = DEFAULT_CUSTOM_LIST_AUTO_REFRESH_INTERVAL_HOURS,
        autoDownloadNewThreads: Boolean = DEFAULT_CUSTOM_LIST_AUTO_DOWNLOAD_NEW_THREADS,
        autoDeleteAfterImageReading: Boolean =
            DEFAULT_CUSTOM_LIST_AUTO_DELETE_AFTER_IMAGE_READING,
        searchForumId: Int? = null,
        searchForumName: String? = null,
        quickReaderPostIndex: Int = DEFAULT_CUSTOM_LIST_QUICK_READER_POST_INDEX,
        quickReaderMode: CustomListQuickReaderMode = CustomListQuickReaderMode.AUTO,
        quickReaderResumeLastFloor: Boolean = DEFAULT_CUSTOM_LIST_QUICK_READER_RESUME_LAST_FLOOR,
        quickReaderNavigation: CustomListQuickReaderNavigation = CustomListQuickReaderNavigation.AUTO,
    ): Long = saveList(
        null, name, keywords, searchType, autoRefreshIntervalHours, autoDownloadNewThreads,
        autoDeleteAfterImageReading, bangumi = null, searchForumId = searchForumId,
        searchForumName = searchForumName, quickReaderPostIndex = quickReaderPostIndex,
        quickReaderMode = quickReaderMode, quickReaderResumeLastFloor = quickReaderResumeLastFloor,
        quickReaderNavigation = quickReaderNavigation, now = now,
    )

    internal fun saveList(
        listId: Long?,
        name: String,
        keywords: List<String>,
        searchType: YamiboThreadSearchType,
        autoRefreshIntervalHours: Int,
        autoDownloadNewThreads: Boolean,
        autoDeleteAfterImageReading: Boolean,
        bangumi: BangumiSubjectBinding?,
        searchForumId: Int? = null,
        searchForumName: String? = null,
        quickReaderPostIndex: Int = DEFAULT_CUSTOM_LIST_QUICK_READER_POST_INDEX,
        quickReaderMode: CustomListQuickReaderMode = CustomListQuickReaderMode.AUTO,
        quickReaderResumeLastFloor: Boolean = DEFAULT_CUSTOM_LIST_QUICK_READER_RESUME_LAST_FLOOR,
        quickReaderNavigation: CustomListQuickReaderNavigation = CustomListQuickReaderNavigation.AUTO,
        now: Long = System.currentTimeMillis(),
        requireUnboundBangumiSubject: Boolean = false,
        refreshCount: Boolean = true,
    ): Long = writableDatabase.transaction {
        if (requireUnboundBangumiSubject && bangumi != null && this.hasBangumiSubject(bangumi.subjectId)) {
            throw BangumiSubjectAlreadyBoundException()
        }
        val id = if (listId == null) {
            val values = listValues(
                name, keywords, searchType, now, autoRefreshIntervalHours, autoDownloadNewThreads,
                autoDeleteAfterImageReading, searchForumId, searchForumName,
                quickReaderPostIndex, quickReaderMode, quickReaderResumeLastFloor, quickReaderNavigation,
            ).apply { put("created_at", now) }
            insertOrThrow("custom_lists", null, values)
        } else {
            updateList(
                listId, name, keywords, searchType, now, autoRefreshIntervalHours,
                autoDownloadNewThreads, autoDeleteAfterImageReading, searchForumId, searchForumName,
                quickReaderPostIndex, quickReaderMode, quickReaderResumeLastFloor, quickReaderNavigation,
            )
            listId
        }
        if (bangumi != null) upsertBangumiBinding(id, bangumi) else deleteBangumiBinding(id)
        id
    }.also { id ->
        if (listId == null && refreshCount) {
            refreshListCount()
            AppLogger.info(TAG) { "Created custom list $id" }
        }
    }

    internal fun importBangumiLists(items: List<BangumiListImport>): BangumiImportResult {
        if (items.isEmpty()) return BangumiImportResult(0, 0, 0)
        val result = try {
            writableDatabase.transaction {
                val bound = getBoundBangumiSubjectIds().toMutableSet()
                var imported = 0
                for (item in items) {
                    if (!bound.add(item.binding.subjectId)) continue
                    saveBangumiImport(item, requireUnbound = false)
                    imported++
                }
                BangumiImportResult(imported, items.size - imported, 0)
            }
        } catch (error: Exception) {
            AppLogger.warn(TAG, error) { "Batch import rolled back; retrying lists individually" }
            var imported = 0
            var skipped = 0
            for (item in items) {
                try {
                    saveBangumiImport(item, requireUnbound = true)
                    imported++
                } catch (_: BangumiSubjectAlreadyBoundException) {
                    skipped++
                } catch (error: Exception) {
                    AppLogger.warn(TAG, error) { "Could not import subject ${item.binding.subjectId}" }
                }
            }
            BangumiImportResult(imported, skipped, items.size - imported - skipped)
        }
        if (result.importedCount > 0) {
            try {
                refreshListCount()
            } catch (error: Exception) {
                AppLogger.warn(TAG, error) { "Could not refresh list count after import" }
            }
        }
        return result
    }

    private fun saveBangumiImport(item: BangumiListImport, requireUnbound: Boolean) {
        saveList(
            listId = null,
            name = item.binding.nameCn.ifBlank { item.binding.name },
            keywords = item.keywords,
            searchType = YamiboThreadSearchType.TITLE,
            autoRefreshIntervalHours = DEFAULT_CUSTOM_LIST_AUTO_REFRESH_INTERVAL_HOURS,
            autoDownloadNewThreads = DEFAULT_CUSTOM_LIST_AUTO_DOWNLOAD_NEW_THREADS,
            autoDeleteAfterImageReading = DEFAULT_CUSTOM_LIST_AUTO_DELETE_AFTER_IMAGE_READING,
            bangumi = item.binding,
            searchForumId = item.searchForumId,
            searchForumName = item.searchForumName,
            now = item.binding.metadataUpdatedAt,
            requireUnboundBangumiSubject = requireUnbound,
            refreshCount = false,
        )
    }

    fun updateList(
        id: Long,
        name: String,
        keywords: List<String>,
        searchType: YamiboThreadSearchType,
        now: Long = System.currentTimeMillis(),
        autoRefreshIntervalHours: Int = DEFAULT_CUSTOM_LIST_AUTO_REFRESH_INTERVAL_HOURS,
        autoDownloadNewThreads: Boolean = DEFAULT_CUSTOM_LIST_AUTO_DOWNLOAD_NEW_THREADS,
        autoDeleteAfterImageReading: Boolean =
            DEFAULT_CUSTOM_LIST_AUTO_DELETE_AFTER_IMAGE_READING,
        searchForumId: Int? = null,
        searchForumName: String? = null,
        quickReaderPostIndex: Int = DEFAULT_CUSTOM_LIST_QUICK_READER_POST_INDEX,
        quickReaderMode: CustomListQuickReaderMode = CustomListQuickReaderMode.AUTO,
        quickReaderResumeLastFloor: Boolean = DEFAULT_CUSTOM_LIST_QUICK_READER_RESUME_LAST_FLOOR,
        quickReaderNavigation: CustomListQuickReaderNavigation = CustomListQuickReaderNavigation.AUTO,
    ) {
        val existingSyncKey = readableDatabase.rawQuery(
            "SELECT keywords, search_type, search_forum_id FROM custom_lists WHERE id = ?",
            arrayOf(id.toString()),
        ).use { cursor ->
            if (!cursor.moveToFirst()) null else {
                Triple(
                    cursor.getString(0).lineSequence().filter(String::isNotBlank).toList(),
                    parseCustomListSearchType(cursor.getString(1)),
                    if (cursor.isNull(2)) null else cursor.getInt(2).takeIf { it > 0 },
                )
            }
        }
        val values = listValues(
            name = name,
            keywords = keywords,
            searchType = searchType,
            updatedAt = now,
            autoRefreshIntervalHours = autoRefreshIntervalHours,
            autoDownloadNewThreads = autoDownloadNewThreads,
            autoDeleteAfterImageReading = autoDeleteAfterImageReading,
            searchForumId = searchForumId,
            searchForumName = searchForumName,
            quickReaderPostIndex = quickReaderPostIndex,
            quickReaderMode = quickReaderMode,
            quickReaderResumeLastFloor = quickReaderResumeLastFloor,
            quickReaderNavigation = quickReaderNavigation,
        ).apply {
            if (existingSyncKey == null ||
                existingSyncKey.first != keywords ||
                existingSyncKey.second != searchType ||
                existingSyncKey.third != searchForumId
            ) {
                putNull("last_synced_at")
            }
        }
        writableDatabase.update(
            "custom_lists",
            values,
            "id = ?",
            arrayOf(id.toString()),
        )
        AppLogger.info(TAG) { "Updated custom list $id" }
    }

    fun updateQuickReaderSettings(
        id: Long,
        postIndex: Int,
        mode: CustomListQuickReaderMode,
        resumeLastFloor: Boolean,
        navigation: CustomListQuickReaderNavigation,
    ) {
        require(postIndex > 0) { "quickReaderPostIndex must be a positive integer" }
        val values = ContentValues().apply {
            put("quick_reader_post_index", postIndex)
            put("quick_reader_mode", mode.name.lowercase())
            put("quick_reader_resume_last_floor", if (resumeLastFloor) 1 else 0)
            put("quick_reader_navigation", navigation.name.lowercase())
        }
        writableDatabase.update(
            "custom_lists",
            values,
            "id = ?",
            arrayOf(id.toString()),
        )
    }

    fun deleteList(id: Long) {
        writableDatabase.delete("custom_lists", "id = ?", arrayOf(id.toString()))
        refreshListCount()
        AppLogger.info(TAG) { "Deleted custom list $id" }
    }

    private fun refreshListCount() {
        _listCount.value = readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM custom_lists",
            null,
        ).use { cursor ->
            if (cursor.moveToFirst()) cursor.getInt(0) else 0
        }
    }

    internal fun refreshListCountPublic() {
        refreshListCount()
    }

    internal fun getAutoRefreshSchedules(): List<CustomListAutoRefreshSchedule> = readableDatabase.rawQuery(
        "SELECT id, last_synced_at, auto_refresh_interval_hours FROM custom_lists",
        null,
    ).use { cursor ->
        buildList(cursor.count) {
            while (cursor.moveToNext()) {
                add(
                    CustomListAutoRefreshSchedule(
                        id = cursor.getLong(0),
                        lastSyncedAt = if (cursor.isNull(1)) null else cursor.getLong(1),
                        autoRefreshIntervalHours = cursor.getInt(2)
                            .takeIf { it > 0 }
                            ?: DEFAULT_CUSTOM_LIST_AUTO_REFRESH_INTERVAL_HOURS,
                    ),
                )
            }
        }
    }

    fun getLists(): List<CustomThreadList> = readableDatabase.rawQuery(
        "$LIST_SELECT_ALL ORDER BY l.updated_at DESC, l.id DESC",
        null,
    ).use { cursor ->
        buildList(cursor.count) {
            while (cursor.moveToNext()) add(cursor.toCustomList())
        }
    }

    fun getList(id: Long): CustomThreadList? = readableDatabase.rawQuery(
        "$LIST_SELECT WHERE l.id = ?",
        arrayOf(id.toString()),
    ).use { cursor -> if (cursor.moveToFirst()) cursor.toCustomList() else null }

    internal fun getActiveBangumiCoverUrls(): Set<String> = readableDatabase.rawQuery(
        "SELECT DISTINCT cover_url FROM $BANGUMI_TABLE WHERE cover_url IS NOT NULL AND TRIM(cover_url) != ''",
        null,
    ).use { cursor ->
        buildSet {
            while (cursor.moveToNext()) add(cursor.getString(0))
        }
    }

    internal fun getBoundBangumiSubjectIds(): Set<Int> = readableDatabase.rawQuery(
        "SELECT DISTINCT subject_id FROM $BANGUMI_TABLE",
        null,
    ).use { cursor ->
        buildSet {
            while (cursor.moveToNext()) add(cursor.getInt(0))
        }
    }

    internal fun hasBangumiSubject(subjectId: Int): Boolean =
        readableDatabase.hasBangumiSubject(subjectId)

    private fun SQLiteDatabase.hasBangumiSubject(subjectId: Int): Boolean = rawQuery(
        "SELECT 1 FROM $BANGUMI_TABLE WHERE subject_id = ? LIMIT 1",
        arrayOf(subjectId.toString()),
    ).use { it.moveToFirst() }

    fun upsertBangumiBinding(listId: Long, binding: BangumiSubjectBinding) {
        writableDatabase.insertWithOnConflict(
            BANGUMI_TABLE, null, binding.toContentValues(listId), SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    fun deleteBangumiBinding(listId: Long) {
        writableDatabase.delete(BANGUMI_TABLE, "list_id = ?", arrayOf(listId.toString()))
    }

    fun updateBangumiCollectionState(
        listId: Long,
        collectionType: Int?,
        epStatus: Int?,
        volStatus: Int?,
        userRate: Int?,
        collectionSyncedAt: Long?,
        expectedSubjectId: Int? = null,
    ) {
        writableDatabase.update(
            BANGUMI_TABLE,
            bangumiCollectionValues(collectionType, epStatus, volStatus, userRate, collectionSyncedAt),
            if (expectedSubjectId == null) "list_id = ?" else "list_id = ? AND subject_id = ?",
            if (expectedSubjectId == null) arrayOf(listId.toString())
            else arrayOf(listId.toString(), expectedSubjectId.toString()),
        )
    }

    fun getThreads(listId: Long): List<CustomListThread> = readableDatabase.query(
        "custom_list_threads",
        THREAD_COLUMNS,
        "list_id = ?",
        arrayOf(listId.toString()),
        null,
        null,
        "thread_id DESC",
    ).use { cursor ->
        buildList(cursor.count) {
            while (cursor.moveToNext()) {
                add(
                    CustomListThread(
                        listId = cursor.getLong(0),
                        threadId = cursor.getInt(1),
                        forumId = cursor.getInt(2),
                        forumName = cursor.getString(3),
                        subject = cursor.getString(4),
                        authorName = cursor.getString(5),
                        createdAtText = cursor.getString(6),
                        excerpt = cursor.getString(7),
                        replyCount = cursor.getInt(8),
                        viewCount = cursor.getInt(9),
                        webUrl = cursor.getString(10),
                        authorId = if (cursor.isNull(11)) null else cursor.getInt(11),
                        authorAvatarUrl = cursor.getString(12),
                    ),
                )
            }
        }
    }

    fun getThreadIdsByList(): Map<Long, Set<Int>> = readableDatabase.query(
        "custom_list_threads",
        arrayOf("list_id", "thread_id"),
        null,
        null,
        null,
        null,
        null,
    ).use { cursor ->
        val threadIdsByList = HashMap<Long, MutableSet<Int>>()
        while (cursor.moveToNext()) {
            threadIdsByList
                .getOrPut(cursor.getLong(0)) { HashSet() }
                .add(cursor.getInt(1))
        }
        threadIdsByList
    }

    fun replaceThreads(
        listId: Long,
        threads: Collection<YamiboSearchThread>,
        now: Long = System.currentTimeMillis(),
    ): List<CustomListThread> {
        val addedThreads = writableDatabase.transaction {
            val existingThreadIds = threadIdsForList(listId)
            delete("custom_list_threads", "list_id = ?", arrayOf(listId.toString()))
            val excludedThreadIds = excludedThreadIds(listId)
            val acceptedThreads = threads
                .distinctBy(YamiboSearchThread::id)
                .filterNot { it.id in excludedThreadIds }
            acceptedThreads.forEach { thread ->
                insertOrThrow("custom_list_threads", null, threadValues(listId, thread))
            }
            update(
                "custom_lists",
                ContentValues().apply {
                    put("last_synced_at", now)
                    put("updated_at", now)
                },
                "id = ?",
                arrayOf(listId.toString()),
            )
            acceptedThreads
                .filterNot { it.id in existingThreadIds }
                .map { it.toCustomListThread(listId) }
        }
        AppLogger.debug(TAG) {
            "Replaced threads for custom list $listId; inputCount=${threads.size}, " +
                "addedCount=${addedThreads.size}"
        }
        return addedThreads
    }

    fun mergeThreads(
        listId: Long,
        threads: Collection<YamiboSearchThread>,
        now: Long = System.currentTimeMillis(),
    ): List<CustomListThread> {
        val addedThreads = writableDatabase.transaction {
            val existingThreadIds = threadIdsForList(listId)
            val excludedThreadIds = excludedThreadIds(listId)
            val acceptedThreads = threads
                .distinctBy(YamiboSearchThread::id)
                .filterNot { it.id in excludedThreadIds }
            acceptedThreads.forEach { thread ->
                insertWithOnConflict(
                    "custom_list_threads",
                    null,
                    threadValues(listId, thread),
                    SQLiteDatabase.CONFLICT_REPLACE,
                )
            }
            update(
                "custom_lists",
                ContentValues().apply {
                    put("last_synced_at", now)
                    put("updated_at", now)
                },
                "id = ?",
                arrayOf(listId.toString()),
            )
            acceptedThreads
                .filterNot { it.id in existingThreadIds }
                .map { it.toCustomListThread(listId) }
        }
        AppLogger.debug(TAG) {
            "Merged threads for custom list $listId; inputCount=${threads.size}, " +
                "addedCount=${addedThreads.size}"
        }
        return addedThreads
    }

    fun excludeThread(listId: Long, threadId: Int, now: Long = System.currentTimeMillis()) {
        excludeThreads(listId, listOf(threadId), now)
    }

    fun excludeThreads(
        listId: Long,
        threadIds: Collection<Int>,
        now: Long = System.currentTimeMillis(),
    ): Int {
        val uniqueThreadIds = threadIds.distinct()
        if (uniqueThreadIds.isEmpty()) return 0
        return writableDatabase.transaction {
            var addedExclusions = 0
            uniqueThreadIds.forEach { threadId ->
                val inserted = insertWithOnConflict(
                    "custom_list_exclusions",
                    null,
                    ContentValues().apply {
                        put("list_id", listId)
                        put("thread_id", threadId)
                        put("excluded_at", now)
                    },
                    SQLiteDatabase.CONFLICT_IGNORE,
                )
                if (inserted != -1L) addedExclusions++
                delete(
                    "custom_list_threads",
                    "list_id = ? AND thread_id = ?",
                    arrayOf(listId.toString(), threadId.toString()),
                )
            }
            addedExclusions
        }.also { addedExclusions ->
            AppLogger.info(TAG) {
                "Excluded $addedExclusions threads from custom list $listId"
            }
        }
    }

    fun clearExclusions(listId: Long) {
        writableDatabase.delete(
            "custom_list_exclusions",
            "list_id = ?",
            arrayOf(listId.toString()),
        )
        AppLogger.info(TAG) { "Cleared exclusions for custom list $listId" }
    }

    /** Records that this list, rather than a manual action, started the topic download. */
    fun recordAutoDownload(listId: Long, threadId: Int) {
        writableDatabase.insertWithOnConflict(
            "custom_list_auto_downloads",
            null,
            ContentValues().apply {
                put("list_id", listId)
                put("thread_id", threadId)
            },
            SQLiteDatabase.CONFLICT_IGNORE,
        )
    }

    /**
     * Returns whether a completed automatic download should be removed after its images are read.
     * Manual downloads are intentionally absent from [custom_list_auto_downloads].
     */
    fun shouldDeleteAutoDownloadedThreadAfterImageReading(threadId: Int): Boolean =
        readableDatabase.rawQuery(
            """
            SELECT 1
            FROM custom_list_auto_downloads d
            JOIN custom_lists l ON l.id = d.list_id
            WHERE d.thread_id = ?
              AND l.auto_download_new_threads = 1
              AND l.auto_delete_after_image_reading = 1
            LIMIT 1
            """.trimIndent(),
            arrayOf(threadId.toString()),
        ).use { cursor -> cursor.moveToFirst() }

    fun clearAutoDownloadRecord(threadId: Int) {
        writableDatabase.delete(
            "custom_list_auto_downloads",
            "thread_id = ?",
            arrayOf(threadId.toString()),
        )
    }

    fun clearAutoDownloadRecords() {
        writableDatabase.delete("custom_list_auto_downloads", null, null)
    }

    private fun listValues(
        name: String,
        keywords: List<String>,
        searchType: YamiboThreadSearchType,
        updatedAt: Long,
        autoRefreshIntervalHours: Int,
        autoDownloadNewThreads: Boolean,
        autoDeleteAfterImageReading: Boolean,
        searchForumId: Int? = null,
        searchForumName: String? = null,
        quickReaderPostIndex: Int = DEFAULT_CUSTOM_LIST_QUICK_READER_POST_INDEX,
        quickReaderMode: CustomListQuickReaderMode = CustomListQuickReaderMode.AUTO,
        quickReaderResumeLastFloor: Boolean = DEFAULT_CUSTOM_LIST_QUICK_READER_RESUME_LAST_FLOOR,
        quickReaderNavigation: CustomListQuickReaderNavigation = CustomListQuickReaderNavigation.AUTO,
    ) = ContentValues().apply {
        require(autoRefreshIntervalHours > 0) {
            "autoRefreshIntervalHours must be a positive integer"
        }
        require(quickReaderPostIndex > 0) {
            "quickReaderPostIndex must be a positive integer"
        }
        searchForumId?.let {
            require(it > 0) { "searchForumId must be a positive integer" }
        }
        put("name", name.trim())
        put("keywords", keywords.joinToString("\n"))
        put("search_type", searchType.name.lowercase())
        put("updated_at", updatedAt)
        put("auto_refresh_interval_hours", autoRefreshIntervalHours)
        put("auto_download_new_threads", autoDownloadNewThreads)
        put("auto_delete_after_image_reading", autoDeleteAfterImageReading)
        put("quick_reader_post_index", quickReaderPostIndex)
        put("quick_reader_mode", quickReaderMode.name.lowercase())
        put("quick_reader_resume_last_floor", if (quickReaderResumeLastFloor) 1 else 0)
        put("quick_reader_navigation", quickReaderNavigation.name.lowercase())
        if (searchForumId != null) {
            put("search_forum_id", searchForumId)
            val normalizedForumName = searchForumName?.trim()?.takeIf(String::isNotEmpty)
            if (normalizedForumName != null) {
                put("search_forum_name", normalizedForumName)
            } else {
                putNull("search_forum_name")
            }
        } else {
            putNull("search_forum_id")
            putNull("search_forum_name")
        }
    }

    private fun threadValues(listId: Long, thread: YamiboSearchThread) = ContentValues().apply {
        put("list_id", listId)
        put("thread_id", thread.id)
        put("forum_id", thread.forum.id)
        put("forum_name", thread.forum.name)
        put("subject", thread.subject)
        put("author_name", thread.author.name)
        put("author_id", thread.author.id)
        put("author_avatar_url", thread.author.avatarUrl)
        put("created_at_text", thread.createdAtText)
        put("excerpt", thread.excerpt)
        put("reply_count", thread.replyCount)
        put("view_count", thread.viewCount)
        put("web_url", thread.webUrl)
    }

    private fun SQLiteDatabase.threadIdsForList(listId: Long): Set<Int> = rawQuery(
        "SELECT thread_id FROM custom_list_threads WHERE list_id = ?",
        arrayOf(listId.toString()),
    ).use { cursor ->
        buildSet {
            while (cursor.moveToNext()) add(cursor.getInt(0))
        }
    }

    private fun SQLiteDatabase.excludedThreadIds(listId: Long): Set<Int> = rawQuery(
        "SELECT thread_id FROM custom_list_exclusions WHERE list_id = ?",
        arrayOf(listId.toString()),
    ).use { cursor ->
        buildSet {
            while (cursor.moveToNext()) add(cursor.getInt(0))
        }
    }

    private fun YamiboSearchThread.toCustomListThread(listId: Long) = CustomListThread(
        listId = listId,
        threadId = id,
        forumId = forum.id,
        forumName = forum.name,
        subject = subject,
        authorName = author.name,
        createdAtText = createdAtText,
        excerpt = excerpt,
        replyCount = replyCount,
        viewCount = viewCount,
        webUrl = webUrl,
        authorId = author.id,
        authorAvatarUrl = author.avatarUrl,
    )

    private fun android.database.Cursor.toCustomList(): CustomThreadList {
        val searchForumId = if (isNull(12)) null else getInt(12).takeIf { it > 0 }
        val searchForumName = if (searchForumId == null || isNull(13)) {
            null
        } else {
            getString(13)?.takeIf(String::isNotBlank)
        }
        val quickReaderPostIndex = if (isNull(14)) {
            DEFAULT_CUSTOM_LIST_QUICK_READER_POST_INDEX
        } else {
            getInt(14).takeIf { it > 0 }
                ?: DEFAULT_CUSTOM_LIST_QUICK_READER_POST_INDEX
        }
        val quickReaderMode = if (isNull(15)) {
            CustomListQuickReaderMode.AUTO
        } else {
            parseCustomListQuickReaderMode(getString(15))
        }
        val quickReaderResumeLastFloor = if (isNull(16)) {
            DEFAULT_CUSTOM_LIST_QUICK_READER_RESUME_LAST_FLOOR
        } else {
            getInt(16) != 0
        }
        val quickReaderNavigation = if (isNull(17)) {
            CustomListQuickReaderNavigation.AUTO
        } else {
            parseCustomListQuickReaderNavigation(getString(17))
        }
        return CustomThreadList(
            id = getLong(0),
            name = getString(1),
            keywords = getString(2).lineSequence().filter(String::isNotBlank).toList(),
            searchType = parseCustomListSearchType(getString(3)),
            createdAt = getLong(4),
            updatedAt = getLong(5),
            lastSyncedAt = if (isNull(6)) null else getLong(6),
            threadCount = getInt(8),
            excludedCount = getInt(9),
            autoRefreshIntervalHours = getInt(7)
                .takeIf { it > 0 }
                ?: DEFAULT_CUSTOM_LIST_AUTO_REFRESH_INTERVAL_HOURS,
            autoDownloadNewThreads = getInt(10) != 0,
            autoDeleteAfterImageReading = getInt(11) != 0,
            bangumi = toBangumiBinding(startColumn = 18),
            searchForumId = searchForumId,
            searchForumName = searchForumName,
            quickReaderPostIndex = quickReaderPostIndex,
            quickReaderMode = quickReaderMode,
            quickReaderResumeLastFloor = quickReaderResumeLastFloor,
            quickReaderNavigation = quickReaderNavigation,
        )
    }

    companion object {
        private const val TAG = "CustomListDatabase"
        private const val DATABASE_NAME = "custom_lists.db"
        private const val DATABASE_VERSION = 10
        private val initScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val LIST_SELECT = """
            SELECT l.id, l.name, l.keywords, l.search_type, l.created_at, l.updated_at, l.last_synced_at,
                   l.auto_refresh_interval_hours,
                   (SELECT COUNT(*) FROM custom_list_threads t WHERE t.list_id = l.id),
                   (SELECT COUNT(*) FROM custom_list_exclusions e WHERE e.list_id = l.id),
                   l.auto_download_new_threads, l.auto_delete_after_image_reading,
                   l.search_forum_id, l.search_forum_name,
                   l.quick_reader_post_index, l.quick_reader_mode, l.quick_reader_resume_last_floor,
                   l.quick_reader_navigation,
                   b.name AS bangumi_name, b.subject_id, b.subject_type, b.name_cn, b.cover_url,
                   b.summary, b.score, b.rank, b.total_eps, b.total_volumes, b.tags_json, b.aliases_json,
                   b.collection_type, b.ep_status, b.vol_status, b.user_rate, b.metadata_updated_at,
                   b.collection_synced_at
            FROM custom_lists l LEFT JOIN $BANGUMI_TABLE b ON b.list_id = l.id
        """.trimIndent()
        private val LIST_SELECT_ALL = """
            SELECT l.id, l.name, l.keywords, l.search_type, l.created_at, l.updated_at, l.last_synced_at,
                   l.auto_refresh_interval_hours,
                   COALESCE(tc.cnt, 0),
                   COALESCE(ec.cnt, 0),
                   l.auto_download_new_threads, l.auto_delete_after_image_reading,
                   l.search_forum_id, l.search_forum_name,
                   l.quick_reader_post_index, l.quick_reader_mode, l.quick_reader_resume_last_floor,
                   l.quick_reader_navigation,
                   b.name AS bangumi_name, b.subject_id, b.subject_type, b.name_cn, b.cover_url,
                   b.summary, b.score, b.rank, b.total_eps, b.total_volumes, b.tags_json, b.aliases_json,
                   b.collection_type, b.ep_status, b.vol_status, b.user_rate, b.metadata_updated_at,
                   b.collection_synced_at
            FROM custom_lists l
            LEFT JOIN (SELECT list_id, COUNT(*) AS cnt FROM custom_list_threads GROUP BY list_id) tc ON tc.list_id = l.id
            LEFT JOIN (SELECT list_id, COUNT(*) AS cnt FROM custom_list_exclusions GROUP BY list_id) ec ON ec.list_id = l.id
            LEFT JOIN $BANGUMI_TABLE b ON b.list_id = l.id
        """.trimIndent()
        private val THREAD_COLUMNS = arrayOf(
            "list_id", "thread_id", "forum_id", "forum_name", "subject", "author_name",
            "created_at_text", "excerpt", "reply_count", "view_count", "web_url",
            "author_id", "author_avatar_url",
        )

        private fun createAutoDownloadsTable(database: SQLiteDatabase) {
            database.execSQL(
                """
                CREATE TABLE IF NOT EXISTS custom_list_auto_downloads (
                    list_id INTEGER NOT NULL,
                    thread_id INTEGER NOT NULL,
                    PRIMARY KEY (list_id, thread_id),
                    FOREIGN KEY (list_id) REFERENCES custom_lists(id) ON DELETE CASCADE
                )
                """.trimIndent(),
            )
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS custom_list_auto_downloads_thread_id " +
                    "ON custom_list_auto_downloads(thread_id)",
            )
        }

        @Volatile
        private var instance: CustomListDatabase? = null

        fun getInstance(context: Context): CustomListDatabase = instance ?: synchronized(this) {
            instance ?: CustomListDatabase(
                context = context.applicationContext,
                eagerLoad = false,
            ).also { instance = it }
        }
    }
}
