package com.yamibo.pocket300.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yamibo.pocket300.api.YamiboThreadSearchType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CustomListDatabaseTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val databaseName = "custom-lists-bangumi-test.db"
    private val binding = BangumiSubjectBinding(
        subjectId = 123,
        subjectType = 1,
        name = "Original",
        nameCn = "中文名",
        coverUrl = "https://lain.bgm.tv/cover.jpg",
        summary = "简介",
        score = 8.2,
        rank = 42,
        totalEps = 24,
        totalVolumes = 3,
        tags = listOf("漫画", "校园"),
        aliases = listOf("Alias", "别名"),
        metadataUpdatedAt = 456,
    )

    @Before
    fun clearBefore() {
        context.deleteDatabase(databaseName)
    }

    @After
    fun clearAfter() {
        context.deleteDatabase(databaseName)
    }

    @Test
    fun migratesVersionFiveWithoutChangingExistingList() {
        val original = CustomListDatabase(context, databaseName).use { lists ->
            val id = lists.createList("旧列表", listOf("关键词"), YamiboThreadSearchType.TITLE, now = 1)
            lists.excludeThread(id, threadId = 42, now = 2)
            lists.getList(id)!!.also {
                lists.writableDatabase.execSQL("DROP TABLE custom_list_bangumi")
                lists.writableDatabase.version = 5
            }
        }

        CustomListDatabase(context, databaseName).use { lists ->
            assertEquals(7, lists.readableDatabase.version)
            assertEquals(original, lists.getLists().single())
            lists.upsertBangumiBinding(original.id, binding)
            assertEquals(original.copy(bangumi = binding), lists.getList(original.id))
        }
    }

    @Test
    fun savesNewListWithBindingAndPersistsUnbindOnEdit() {
        val id = CustomListDatabase(context, databaseName).use { lists ->
            lists.saveList(
                listId = null,
                name = "列表",
                keywords = listOf("关键词"),
                searchType = YamiboThreadSearchType.KEYWORD,
                autoRefreshIntervalHours = 24,
                autoDownloadNewThreads = false,
                autoDeleteAfterImageReading = false,
                bangumi = binding,
            )
        }

        CustomListDatabase(context, databaseName).use { lists ->
            assertEquals(binding, lists.getList(id)?.bangumi)
            assertEquals(binding, lists.getLists().single().bangumi)
            lists.upsertBangumiBinding(id, binding.copy(subjectId = 321))
            assertEquals(321, lists.getList(id)?.bangumi?.subjectId)

            lists.saveList(
                listId = id,
                name = "列表",
                keywords = listOf("关键词"),
                searchType = YamiboThreadSearchType.KEYWORD,
                autoRefreshIntervalHours = 24,
                autoDownloadNewThreads = false,
                autoDeleteAfterImageReading = false,
                bangumi = null,
            )
            assertNull(lists.getLists().single().bangumi)
        }
    }

    @Test
    fun batchImportSkipsDuplicatesPreservesOrderAndPublishesOneCount() = runBlocking {
        CustomListDatabase(context, databaseName).use { lists ->
            val existing = lists.createList("Existing", listOf("A"), YamiboThreadSearchType.TITLE)
            lists.upsertBangumiBinding(existing, binding)
            val first = BangumiListImport(binding.copy(subjectId = 42), listOf("B"), 7, "Forum")
            val second = first.copy(binding = binding.copy(subjectId = 2))

            val counts = mutableListOf<Int>()
            val observer = launch(Dispatchers.Unconfined) { lists.listCount.collect { counts.add(it) } }
            val result = try {
                lists.importBangumiLists(listOf(first, first.copy(binding = binding), first, second))
            } finally {
                observer.cancel()
            }

            assertEquals(BangumiImportResult(2, 2, 0), result)
            assertEquals(listOf(1, 3), counts)
            assertEquals(listOf(123, 42, 2), lists.getLists().sortedBy { it.id }.map { it.bangumi?.subjectId })
        }
    }

    @Test
    fun failedBatchRetriesValidListsWithoutDuplicatingThem() {
        CustomListDatabase(context, databaseName).use { lists ->
            val first = BangumiListImport(binding, listOf("A"), null, null)
            val invalid = first.copy(binding = binding.copy(subjectId = 2), searchForumId = -1)
            val last = first.copy(binding = binding.copy(subjectId = 3))

            val result = lists.importBangumiLists(listOf(first, invalid, last))

            assertEquals(BangumiImportResult(2, 0, 1), result)
            assertEquals(2, lists.listCount.value)
            assertEquals(setOf(123, 3), lists.getBoundBangumiSubjectIds())
        }
    }

    @Test
    fun updatesCollectionFieldsWithoutChangingMetadata() {
        CustomListDatabase(context, databaseName).use { lists ->
            val id = lists.createList("列表", listOf("关键词"), YamiboThreadSearchType.KEYWORD)
            lists.upsertBangumiBinding(id, binding)
            lists.updateBangumiCollectionState(id, 3, 12, 1, 8, 789)

            assertEquals(
                binding.copy(
                    collectionType = 3, epStatus = 12, volStatus = 1, userRate = 8, collectionSyncedAt = 789,
                ),
                lists.getList(id)?.bangumi,
            )
        }
    }

    @Test
    fun cascadesBindingDeletionWhenListIsDeleted() {
        CustomListDatabase(context, databaseName).use { lists ->
            val id = lists.createList("列表", listOf("关键词"), YamiboThreadSearchType.KEYWORD)
            lists.upsertBangumiBinding(id, binding)

            lists.deleteList(id)

            lists.readableDatabase.rawQuery(
                "SELECT list_id FROM custom_list_bangumi WHERE list_id = ?",
                arrayOf(id.toString()),
            ).use { assertEquals(0, it.count) }
        }
    }
}
