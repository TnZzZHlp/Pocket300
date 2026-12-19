package com.yamibo.pocket300.data

import com.yamibo.pocket300.api.YamiboForum
import com.yamibo.pocket300.api.YamiboForumCategory
import com.yamibo.pocket300.api.YamiboForumIndex
import org.junit.Assert.assertEquals
import org.junit.Test

class ForumIndexCacheStoreTest {

    @Test
    fun returnsDefaultForumIndexWhenStorageIsEmpty() {
        val store = ForumIndexCacheStore(read = { null }, write = {})
        assertEquals(DEFAULT_FORUM_INDEX, store.loadOrDefault())
    }

    @Test
    fun roundTripsSavedForumStructureAndResetsStatsToZero() {
        var persisted: String? = null
        val store = ForumIndexCacheStore(read = { persisted }, write = { persisted = it })
        val liveIndex = YamiboForumIndex(
            categories = listOf(
                YamiboForumCategory(
                    id = 14,
                    name = "庙堂",
                    forums = listOf(
                        YamiboForum(16, "管理版", postCount = 73697, threadCount = 5048, todayPostCount = 12, description = "版务"),
                    ),
                ),
                YamiboForumCategory(
                    id = 2,
                    name = "江湖",
                    forums = listOf(
                        YamiboForum(5, "動漫區", postCount = 1669104, threadCount = 32238, todayPostCount = 354, description = "动漫"),
                        YamiboForum(49, "文學區", postCount = 500000, threadCount = 12000, todayPostCount = 88, description = "文学"),
                    ),
                ),
            ),
        )

        store.save(liveIndex)
        val loaded = store.loadOrDefault()

        assertEquals(2, loaded.categories.size)
        assertEquals("庙堂", loaded.categories[0].name)
        assertEquals(listOf(16), loaded.categories[0].forums.map(YamiboForum::id))
        assertEquals("江湖", loaded.categories[1].name)
        assertEquals(listOf(5, 49), loaded.categories[1].forums.map(YamiboForum::id))
        assertEquals("文学", loaded.categories[1].forums[1].description)
        loaded.categories.flatMap(YamiboForumCategory::forums).forEach { forum ->
            assertEquals(0, forum.postCount)
            assertEquals(0, forum.threadCount)
            assertEquals(0, forum.todayPostCount)
        }
    }

    @Test
    fun fallsBackToDefaultWhenStoredJsonIsMalformedOrEmpty() {
        val malformed = ForumIndexCacheStore(read = { "{not-valid-json" }, write = {})
        assertEquals(DEFAULT_FORUM_INDEX, malformed.loadOrDefault())

        val emptyCategories = ForumIndexCacheStore(read = { """{"categories":[]}""" }, write = {})
        assertEquals(DEFAULT_FORUM_INDEX, emptyCategories.loadOrDefault())
    }

    @Test
    fun ignoresInvalidEntriesAndKeepsValidForums() {
        val raw = """
            {
              "categories": [
                {"id": 0, "name": "无效", "forums": [{"id": 1, "name": "A", "description": ""}]},
                {"id": 2, "name": "江湖", "forums": [
                  {"id": -1, "name": "坏ID", "description": ""},
                  {"id": 5, "name": "動漫區", "description": "描述"}
                ]}
              ]
            }
        """.trimIndent()
        val store = ForumIndexCacheStore(read = { raw }, write = {})
        val loaded = store.loadOrDefault()

        assertEquals(1, loaded.categories.size)
        assertEquals(2, loaded.categories.single().id)
        assertEquals(listOf(5), loaded.categories.single().forums.map(YamiboForum::id))
    }

    @Test
    fun doesNotOverwriteExistingCacheWithEmptyForumIndex() {
        var persisted: String? = null
        val store = ForumIndexCacheStore(read = { persisted }, write = { persisted = it })
        store.save(DEFAULT_FORUM_INDEX)
        val snapshot = persisted

        store.save(YamiboForumIndex(emptyList()))
        store.save(YamiboForumIndex(listOf(YamiboForumCategory(1, "空分区", emptyList()))))

        assertEquals(snapshot, persisted)
    }
}
