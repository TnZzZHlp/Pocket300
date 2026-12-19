package com.yamibo.pocket300.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.yamibo.pocket300.api.YamiboForum
import com.yamibo.pocket300.api.YamiboForumCategory
import com.yamibo.pocket300.api.YamiboForumIndex
import com.yamibo.pocket300.logging.AppLogger
import org.json.JSONArray
import org.json.JSONObject

internal val DEFAULT_FORUM_INDEX = YamiboForumIndex(
    categories = listOf(
        YamiboForumCategory(
            id = 14,
            name = "庙堂",
            forums = listOf(
                YamiboForum(
                    id = 16,
                    name = "管理版",
                    postCount = 0,
                    threadCount = 0,
                    todayPostCount = 0,
                    description = "既无论先民后主，何必辩你们我们。",
                ),
                YamiboForum(
                    id = 370,
                    name = "使用指南",
                    postCount = 0,
                    threadCount = 0,
                    todayPostCount = 0,
                    description = "使用问题看本版，解决不了加答疑群：105282278",
                ),
            ),
        ),
        YamiboForumCategory(
            id = 2,
            name = "江湖",
            forums = listOf(
                YamiboForum(
                    id = 5,
                    name = "動漫區",
                    postCount = 0,
                    threadCount = 0,
                    todayPostCount = 0,
                    description = "请不要在莉莉安女子学院里狂奔……你给我站住！！",
                ),
            ),
        ),
    ),
)

internal class ForumIndexCacheStore(
    private val read: () -> String?,
    private val write: (String) -> Unit,
) {
    constructor(context: Context) : this(
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE),
    )

    private constructor(preferences: SharedPreferences) : this(
        read = { preferences.getString(KEY_CACHED_INDEX, null) },
        write = { value -> preferences.edit { putString(KEY_CACHED_INDEX, value) } },
    )

    fun loadOrDefault(): YamiboForumIndex {
        val raw = read()?.takeIf(String::isNotBlank) ?: return DEFAULT_FORUM_INDEX
        return runCatching { decodeForumIndex(raw) }
            .onFailure { error ->
                AppLogger.warn(TAG, error) { "Invalid cached forum index; using defaults" }
            }
            .getOrNull()
            ?.takeIf { index -> index.categories.any { it.forums.isNotEmpty() } }
            ?: DEFAULT_FORUM_INDEX
    }

    fun save(index: YamiboForumIndex) {
        val nonEmptyCategories = index.categories.filter { it.forums.isNotEmpty() }
        if (nonEmptyCategories.isEmpty()) return
        runCatching { write(encodeForumIndex(YamiboForumIndex(nonEmptyCategories))) }
            .onFailure { error ->
                AppLogger.warn(TAG, error) { "Failed to persist cached forum index" }
            }
    }

    private companion object {
        const val TAG = "ForumIndexCache"
        const val PREFERENCES_NAME = "forum_index_cache"
        const val KEY_CACHED_INDEX = "cached_index"
    }
}

private fun encodeForumIndex(index: YamiboForumIndex): String {
    val categoriesArray = JSONArray()
    index.categories.forEach { category ->
        val forumsArray = JSONArray()
        category.forums.forEach { forum ->
            forumsArray.put(
                JSONObject()
                    .put("id", forum.id)
                    .put("name", forum.name)
                    .put("description", forum.description),
            )
        }
        categoriesArray.put(
            JSONObject()
                .put("id", category.id)
                .put("name", category.name)
                .put("forums", forumsArray),
        )
    }
    return JSONObject().put("categories", categoriesArray).toString()
}

private fun decodeForumIndex(raw: String): YamiboForumIndex {
    val root = JSONObject(raw)
    val categoriesArray = root.optJSONArray("categories") ?: return YamiboForumIndex(emptyList())
    val categories = buildList {
        for (i in 0 until categoriesArray.length()) {
            val categoryObj = categoriesArray.optJSONObject(i) ?: continue
            val categoryId = categoryObj.optInt("id", -1)
            val categoryName = categoryObj.optString("name", "").trim()
            if (categoryId <= 0 || categoryName.isEmpty()) continue
            val forumsArray = categoryObj.optJSONArray("forums") ?: continue
            val forums = buildList {
                for (j in 0 until forumsArray.length()) {
                    val forumObj = forumsArray.optJSONObject(j) ?: continue
                    val forumId = forumObj.optInt("id", -1)
                    val forumName = forumObj.optString("name", "").trim()
                    if (forumId <= 0 || forumName.isEmpty()) continue
                    add(
                        YamiboForum(
                            id = forumId,
                            name = forumName,
                            postCount = 0,
                            threadCount = 0,
                            todayPostCount = 0,
                            description = forumObj.optString("description", ""),
                        ),
                    )
                }
            }
            if (forums.isNotEmpty()) {
                add(YamiboForumCategory(id = categoryId, name = categoryName, forums = forums))
            }
        }
    }
    return YamiboForumIndex(categories)
}
