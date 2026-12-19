package com.yamibo.pocket300.data

import com.yamibo.pocket300.api.GUEST_AUTH_SCOPE_KEY
import com.yamibo.pocket300.api.YamiboForum
import com.yamibo.pocket300.api.YamiboForumCategory
import com.yamibo.pocket300.api.YamiboForumIndex
import java.util.concurrent.ConcurrentHashMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ForumIndexCacheStoreTest {

    private fun memoryStore(): Pair<ConcurrentHashMap<String, String>, ForumIndexCacheStore> {
        val storage = ConcurrentHashMap<String, String>()
        val store = ForumIndexCacheStore(
            read = { key -> storage[key] },
            write = { key, value -> storage[key] = value },
            removeKeysMatching = { predicate -> storage.keys.removeIf(predicate) },
        )
        return storage to store
    }

    @Test
    fun returnsDefaultForumIndexWhenStorageIsEmptyOrBlank() {
        val (storage, store) = memoryStore()
        assertEquals(DEFAULT_FORUM_INDEX, store.loadOrDefault(GUEST_AUTH_SCOPE_KEY))

        storage[ForumIndexCacheStore.preferenceKey(GUEST_AUTH_SCOPE_KEY)] = "   \n  "
        assertEquals(DEFAULT_FORUM_INDEX, store.loadOrDefault(GUEST_AUTH_SCOPE_KEY))
    }

    @Test
    fun roundTripsSavedForumStructureAndResetsStatsToZero() {
        val (_, store) = memoryStore()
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

        store.save("uid_100", liveIndex, cookieAliasScopeKey = "auth_cookie1")
        val loadedByUid = store.loadOrDefault("uid_100")
        val loadedByCookieAlias = store.loadOrDefault("auth_cookie1")

        assertEquals(loadedByUid, loadedByCookieAlias)
        assertEquals(2, loadedByUid.categories.size)
        assertEquals("庙堂", loadedByUid.categories[0].name)
        assertEquals(listOf(16), loadedByUid.categories[0].forums.map(YamiboForum::id))
        assertEquals("江湖", loadedByUid.categories[1].name)
        assertEquals(listOf(5, 49), loadedByUid.categories[1].forums.map(YamiboForum::id))
        assertEquals("文学", loadedByUid.categories[1].forums[1].description)
        loadedByUid.categories.flatMap(YamiboForumCategory::forums).forEach { forum ->
            assertEquals(0, forum.postCount)
            assertEquals(0, forum.threadCount)
            assertEquals(0, forum.todayPostCount)
        }
    }

    @Test
    fun isolatesGuestAndAuthCachesCapsAuthenticatedScopesAndClearsAuthCaches() {
        val (_, store) = memoryStore()
        val guestIndex = YamiboForumIndex(
            listOf(YamiboForumCategory(2, "江湖", listOf(YamiboForum(5, "動漫區", 0, 0, 0, "")))),
        )
        val userAIndex = YamiboForumIndex(
            listOf(
                YamiboForumCategory(
                    2,
                    "江湖",
                    listOf(
                        YamiboForum(5, "動漫區", 0, 0, 0, ""),
                        YamiboForum(49, "文學區", 0, 0, 0, ""),
                    ),
                ),
            ),
        )
        val userBIndex = YamiboForumIndex(
            listOf(YamiboForumCategory(3, "秘境", listOf(YamiboForum(30, "貼圖區", 0, 0, 0, "")))),
        )

        store.save(GUEST_AUTH_SCOPE_KEY, guestIndex)
        store.save("uid_1", userAIndex, cookieAliasScopeKey = "auth_a")
        assertEquals(listOf(5, 49), store.loadOrDefault("uid_1").categories.single().forums.map(YamiboForum::id))
        assertEquals(listOf(5, 49), store.loadOrDefault("auth_a").categories.single().forums.map(YamiboForum::id))

        // Saving user B replaces previous authenticated scope to avoid stale accumulation.
        store.save("uid_2", userBIndex, cookieAliasScopeKey = "auth_b")
        assertEquals(listOf(5), store.loadOrDefault(GUEST_AUTH_SCOPE_KEY).categories.single().forums.map(YamiboForum::id))
        assertEquals(DEFAULT_FORUM_INDEX, store.loadOrDefault("uid_1"))
        assertEquals(DEFAULT_FORUM_INDEX, store.loadOrDefault("auth_a"))
        assertEquals(listOf(30), store.loadOrDefault("uid_2").categories.single().forums.map(YamiboForum::id))
        assertEquals(listOf(30), store.loadOrDefault("auth_b").categories.single().forums.map(YamiboForum::id))

        store.clearAuthenticatedCaches()

        assertEquals(listOf(5), store.loadOrDefault(GUEST_AUTH_SCOPE_KEY).categories.single().forums.map(YamiboForum::id))
        assertEquals(DEFAULT_FORUM_INDEX, store.loadOrDefault("uid_2"))
        assertEquals(DEFAULT_FORUM_INDEX, store.loadOrDefault("auth_b"))
    }

    @Test
    fun fallsBackToDefaultWhenStoredJsonIsMalformedOrEmpty() {
        val malformed = ForumIndexCacheStore(read = { "{not-valid-json" }, write = { _, _ -> })
        assertEquals(DEFAULT_FORUM_INDEX, malformed.loadOrDefault(GUEST_AUTH_SCOPE_KEY))

        val emptyCategories = ForumIndexCacheStore(read = { """{"categories":[]}""" }, write = { _, _ -> })
        assertEquals(DEFAULT_FORUM_INDEX, emptyCategories.loadOrDefault(GUEST_AUTH_SCOPE_KEY))
    }

    @Test
    fun fallsBackToDefaultWhenReadThrowsAndSwallowsWriteExceptions() {
        val brokenRead = ForumIndexCacheStore(
            read = { throw ClassCastException("stored non-string preference") },
            write = { _, _ -> },
        )
        assertEquals(DEFAULT_FORUM_INDEX, brokenRead.loadOrDefault(GUEST_AUTH_SCOPE_KEY))

        var attemptedWrite = false
        val brokenWrite = ForumIndexCacheStore(
            read = { null },
            write = { _, _ ->
                attemptedWrite = true
                throw IllegalStateException("disk full")
            },
        )
        brokenWrite.save(GUEST_AUTH_SCOPE_KEY, DEFAULT_FORUM_INDEX)
        assertTrue(attemptedWrite)
    }

    @Test
    fun deduplicatesCategoryIdsAndForumIdsWithinAndAcrossCategories() {
        val raw = """
            {
              "categories": [
                {
                  "id": 2,
                  "name": "江湖",
                  "forums": [
                    {"id": 5, "name": "動漫區", "description": "首个"},
                    {"id": 5, "name": "重复动漫区", "description": "同分类重复"},
                    {"id": 49, "name": "文學區", "description": ""}
                  ]
                },
                {
                  "id": 2,
                  "name": "重复分类",
                  "forums": [
                    {"id": 30, "name": "貼圖區", "description": ""}
                  ]
                },
                {
                  "id": 14,
                  "name": "庙堂",
                  "forums": [
                    {"id": 5, "name": "跨分类重复", "description": ""},
                    {"id": 16, "name": "管理版", "description": ""}
                  ]
                }
              ]
            }
        """.trimIndent()
        val store = ForumIndexCacheStore(read = { raw }, write = { _, _ -> })
        val loaded = store.loadOrDefault(GUEST_AUTH_SCOPE_KEY)

        assertEquals(listOf(2, 14), loaded.categories.map(YamiboForumCategory::id))
        assertEquals(listOf(5, 49), loaded.categories[0].forums.map(YamiboForum::id))
        assertEquals("首个", loaded.categories[0].forums[0].description)
        assertEquals(listOf(16), loaded.categories[1].forums.map(YamiboForum::id))
    }

    @Test
    fun rejectsStrictJsonTypeViolationsAndFallsBackWhenAllEntriesInvalid() {
        val rawWithMixedTypes = """
            {
              "categories": [
                {
                  "id": 2,
                  "name": "江湖",
                  "forums": [
                    {"id": 5.8, "name": "小数ID", "description": ""},
                    {"id": 9999999999999, "name": "溢出ID", "description": ""},
                    {"id": 6, "name": null, "description": ""},
                    {"id": 7, "name": {"nested": true}, "description": ""},
                    {"id": 8, "name": ["array"], "description": ""},
                    {"id": 9, "name": "合法板块", "description": {"bad": 1}},
                    {"id": 10, "name": "完全合法", "description": null}
                  ]
                }
              ]
            }
        """.trimIndent()
        val store = ForumIndexCacheStore(read = { rawWithMixedTypes }, write = { _, _ -> })
        val loaded = store.loadOrDefault(GUEST_AUTH_SCOPE_KEY)

        assertEquals(listOf(10), loaded.categories.single().forums.map(YamiboForum::id))
        assertEquals("", loaded.categories.single().forums.single().description)

        val allInvalid = """
            {
              "categories": [
                {"id": 0, "name": "无效", "forums": [{"id": 1, "name": "A", "description": ""}]},
                {"id": 2, "name": null, "forums": [{"id": 5, "name": "B", "description": ""}]},
                {"id": 3, "name": "空", "forums": [{"id": -1, "name": "C", "description": ""}]}
              ]
            }
        """.trimIndent()
        val fallbackStore = ForumIndexCacheStore(read = { allInvalid }, write = { _, _ -> })
        assertEquals(DEFAULT_FORUM_INDEX, fallbackStore.loadOrDefault(GUEST_AUTH_SCOPE_KEY))
    }

    @Test
    fun doesNotOverwriteExistingCacheWithEmptyForumIndex() {
        val (storage, store) = memoryStore()
        store.save(GUEST_AUTH_SCOPE_KEY, DEFAULT_FORUM_INDEX)
        val snapshot = storage[ForumIndexCacheStore.preferenceKey(GUEST_AUTH_SCOPE_KEY)]
        assertNotNull(snapshot)

        store.save(GUEST_AUTH_SCOPE_KEY, YamiboForumIndex(emptyList()))
        store.save(GUEST_AUTH_SCOPE_KEY, YamiboForumIndex(listOf(YamiboForumCategory(1, "空分区", emptyList()))))

        assertEquals(snapshot, storage[ForumIndexCacheStore.preferenceKey(GUEST_AUTH_SCOPE_KEY)])
    }
}
