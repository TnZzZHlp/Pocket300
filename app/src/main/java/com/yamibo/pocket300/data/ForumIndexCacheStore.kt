package com.yamibo.pocket300.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.yamibo.pocket300.api.GUEST_AUTH_SCOPE_KEY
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
                    description = "使用问题看本版",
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

internal fun normalizeForumIndex(index: YamiboForumIndex): YamiboForumIndex? {
    val seenCategoryIds = HashSet<Int>()
    val seenForumIds = HashSet<Int>()
    val normalizedCategories = buildList {
        for (category in index.categories) {
            val categoryName = category.name.trim()
            if (category.id <= 0 || categoryName.isEmpty() || !seenCategoryIds.add(category.id)) {
                continue
            }
            val normalizedForums = buildList {
                for (forum in category.forums) {
                    val forumName = forum.name.trim()
                    if (forum.id <= 0 || forumName.isEmpty() || !seenForumIds.add(forum.id)) {
                        continue
                    }
                    add(
                        if (forumName == forum.name) forum else forum.copy(name = forumName),
                    )
                }
            }
            if (normalizedForums.isNotEmpty()) {
                add(
                    YamiboForumCategory(
                        id = category.id,
                        name = categoryName,
                        forums = normalizedForums,
                    ),
                )
            }
        }
    }
    return normalizedCategories.takeIf(List<YamiboForumCategory>::isNotEmpty)?.let(::YamiboForumIndex)
}

internal class ForumIndexCacheStore(
    private val read: (String) -> String?,
    private val write: (String, String) -> Unit,
    private val clearAuthScopes: () -> Unit = {},
) {
    constructor(context: Context) : this(
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE),
    )

    private constructor(preferences: SharedPreferences) : this(
        read = { scopeKey -> preferences.getString(preferenceKey(scopeKey), null) },
        write = { scopeKey, value ->
            preferences.edit {
                putString(preferenceKey(scopeKey), value)
                // Clean up legacy unscoped key if present.
                remove(LEGACY_KEY_CACHED_INDEX)
            }
        },
        clearAuthScopes = {
            val guestKey = preferenceKey(GUEST_AUTH_SCOPE_KEY)
            val keysToRemove = preferences.all.keys.filter { key ->
                key == LEGACY_KEY_CACHED_INDEX ||
                    (key.startsWith(KEY_PREFIX) && key != guestKey)
            }
            if (keysToRemove.isNotEmpty()) {
                preferences.edit {
                    keysToRemove.forEach(::remove)
                }
            }
        },
    )

    fun loadOrDefault(scopeKey: String): YamiboForumIndex = runCatching {
        val raw = read(scopeKey)?.takeIf(String::isNotBlank) ?: return@runCatching null
        decodeForumIndex(raw)
    }.onFailure { error ->
        AppLogger.warn(TAG, error) { "Invalid cached forum index for scope=$scopeKey; using defaults" }
    }.getOrNull() ?: DEFAULT_FORUM_INDEX

    fun save(scopeKey: String, index: YamiboForumIndex) {
        val normalized = normalizeForumIndex(index) ?: return
        runCatching { write(scopeKey, encodeForumIndex(normalized)) }
            .onFailure { error ->
                AppLogger.warn(TAG, error) { "Failed to persist cached forum index for scope=$scopeKey" }
            }
    }

    fun clearAuthenticatedCaches() {
        runCatching { clearAuthScopes() }
            .onFailure { error ->
                AppLogger.warn(TAG, error) { "Failed to clear authenticated forum index caches" }
            }
    }

    private companion object {
        const val TAG = "ForumIndexCache"
        const val PREFERENCES_NAME = "forum_index_cache"
        const val LEGACY_KEY_CACHED_INDEX = "cached_index"
        const val KEY_PREFIX = "cached_index_"

        fun preferenceKey(scopeKey: String): String = "$KEY_PREFIX$scopeKey"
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

private fun decodeForumIndex(raw: String): YamiboForumIndex? {
    val root = JSONObject(raw)
    val categoriesArray = root.opt("categories") as? JSONArray ?: return null
    val categories = buildList {
        for (i in 0 until categoriesArray.length()) {
            val categoryObj = categoriesArray.opt(i) as? JSONObject ?: continue
            val categoryId = categoryObj.strictPositiveInt("id") ?: continue
            val categoryName = categoryObj.strictString("name")?.trim().orEmpty()
            if (categoryName.isEmpty()) continue
            val forumsArray = categoryObj.opt("forums") as? JSONArray ?: continue
            val forums = buildList {
                for (j in 0 until forumsArray.length()) {
                    val forumObj = forumsArray.opt(j) as? JSONObject ?: continue
                    val forumId = forumObj.strictPositiveInt("id") ?: continue
                    val forumName = forumObj.strictString("name")?.trim().orEmpty()
                    if (forumName.isEmpty()) continue
                    val description = forumObj.strictOptionalString("description") ?: continue
                    add(
                        YamiboForum(
                            id = forumId,
                            name = forumName,
                            postCount = 0,
                            threadCount = 0,
                            todayPostCount = 0,
                            description = description,
                        ),
                    )
                }
            }
            if (forums.isNotEmpty()) {
                add(YamiboForumCategory(id = categoryId, name = categoryName, forums = forums))
            }
        }
    }
    return normalizeForumIndex(YamiboForumIndex(categories))
}

private fun JSONObject.strictPositiveInt(key: String): Int? = when (val value = opt(key)) {
    is Int -> value.takeIf { it > 0 }
    is Long -> value.takeIf { it in 1L..Int.MAX_VALUE.toLong() }?.toInt()
    else -> null
}

private fun JSONObject.strictString(key: String): String? = opt(key) as? String

private fun JSONObject.strictOptionalString(key: String): String? {
    if (!has(key) || isNull(key)) return ""
    return opt(key) as? String
}
