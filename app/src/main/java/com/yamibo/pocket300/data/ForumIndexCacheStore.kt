package com.yamibo.pocket300.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.yamibo.pocket300.api.GUEST_AUTH_SCOPE_KEY
import com.yamibo.pocket300.api.YamiboForum
import com.yamibo.pocket300.api.YamiboForumCategory
import com.yamibo.pocket300.api.YamiboForumIndex
import com.yamibo.pocket300.logging.AppLogger
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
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
    val seenCategoryIds = HashSet<Int>(index.categories.size * 2)
    val seenForumIds = HashSet<Int>(32)
    val normalizedCategories = buildList(index.categories.size) {
        for (category in index.categories) {
            val categoryName = category.name.trim()
            if (category.id <= 0 || categoryName.isEmpty() || category.id in seenCategoryIds) {
                continue
            }
            val normalizedForums = buildList(category.forums.size) {
                for (forum in category.forums) {
                    val forumName = forum.name.trim()
                    if (
                        forum.id <= 0 ||
                        forumName.isEmpty() ||
                        !seenForumIds.add(forum.id)
                    ) {
                        continue
                    }
                    add(
                        if (forumName == forum.name) forum else forum.copy(name = forumName),
                    )
                }
            }
            if (normalizedForums.isNotEmpty()) {
                seenCategoryIds.add(category.id)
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

internal data class ForumIndexCacheLoadResult(
    val index: YamiboForumIndex,
    val resolvedScopeKey: String?,
)

internal class ForumIndexCacheStore private constructor(
    private val read: (String) -> String?,
    private val write: (String, String) -> Unit,
    private val removeKeysMatching: ((String) -> Boolean) -> Unit,
    private val atomicSave: ((removePredicate: ((String) -> Boolean)?, entries: List<Pair<String, String>>) -> Unit)?,
) {
    constructor(
        read: (String) -> String?,
        write: (String, String) -> Unit,
        removeKeysMatching: ((String) -> Boolean) -> Unit = {},
    ) : this(read = read, write = write, removeKeysMatching = removeKeysMatching, atomicSave = null)

    constructor(context: Context) : this(
        preferencesProvider = lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
            context.applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        },
    )

    private constructor(preferencesProvider: Lazy<SharedPreferences>) : this(
        read = { key -> preferencesProvider.value.getString(key, null) },
        write = { key, value ->
            preferencesProvider.value.edit {
                putString(key, value)
                remove(LEGACY_KEY_CACHED_INDEX)
            }
        },
        removeKeysMatching = { predicate ->
            val prefs = preferencesProvider.value
            val keysToRemove = prefs.all.keys.filter(predicate)
            if (keysToRemove.isNotEmpty()) {
                prefs.edit {
                    keysToRemove.forEach(::remove)
                }
            }
        },
        atomicSave = { removePredicate, entries ->
            val prefs = preferencesProvider.value
            val keysToRemove = if (removePredicate != null) {
                prefs.all.keys.filter(removePredicate)
            } else {
                emptyList()
            }
            prefs.edit {
                keysToRemove.forEach(::remove)
                remove(LEGACY_KEY_CACHED_INDEX)
                for ((key, value) in entries) {
                    putString(key, value)
                }
            }
        },
    )

    fun loadOrDefault(scopeKey: String): YamiboForumIndex = loadWithScope(scopeKey).index

    fun loadWithScope(scopeKey: String): ForumIndexCacheLoadResult = runCatching {
        val effectiveScopeKey = resolveScopeKey(scopeKey)
        val raw = read(preferenceKey(effectiveScopeKey))?.takeIf(String::isNotBlank)
            ?: return@runCatching null
        val decoded = decodeForumIndex(raw) ?: return@runCatching null
        ForumIndexCacheLoadResult(index = decoded, resolvedScopeKey = effectiveScopeKey)
    }.onFailure { error ->
        AppLogger.warn(TAG, error) { "Invalid cached forum index for scope=$scopeKey; using defaults" }
    }.getOrNull() ?: ForumIndexCacheLoadResult(index = DEFAULT_FORUM_INDEX, resolvedScopeKey = null)

    fun save(
        scopeKey: String,
        index: YamiboForumIndex,
        cookieAliasScopeKey: String? = null,
    ) {
        val normalized = normalizeForumIndex(index) ?: return
        runCatching {
            val dataKey = preferenceKey(scopeKey)
            val aliasKey = cookieAliasScopeKey
                ?.takeIf { it.startsWith(COOKIE_SCOPE_PREFIX) && scopeKey != GUEST_AUTH_SCOPE_KEY }
                ?.let(::aliasPreferenceKey)

            val removePredicate: ((String) -> Boolean)? = if (scopeKey != GUEST_AUTH_SCOPE_KEY) {
                val guestKey = preferenceKey(GUEST_AUTH_SCOPE_KEY)
                val predicate: (String) -> Boolean = { existingKey ->
                    existingKey == LEGACY_KEY_CACHED_INDEX ||
                        (existingKey.startsWith(KEY_PREFIX) && existingKey != guestKey && existingKey != dataKey) ||
                        (existingKey.startsWith(ALIAS_PREFIX) && existingKey != aliasKey)
                }
                predicate
            } else {
                null
            }
            val encoded = encodeForumIndex(normalized)
            val batch = atomicSave
            if (batch != null) {
                val entries = if (aliasKey != null) {
                    listOf(dataKey to encoded, aliasKey to scopeKey)
                } else {
                    listOf(dataKey to encoded)
                }
                batch(removePredicate, entries)
            } else {
                if (removePredicate != null) {
                    removeKeysMatching(removePredicate)
                }
                write(dataKey, encoded)
                if (aliasKey != null) {
                    write(aliasKey, scopeKey)
                }
            }
        }.onFailure { error ->
            AppLogger.warn(TAG, error) { "Failed to persist cached forum index for scope=$scopeKey" }
        }
    }

    fun clearCookieAlias(cookieScopeKey: String) {
        if (!cookieScopeKey.startsWith(COOKIE_SCOPE_PREFIX)) return
        runCatching {
            val aliasKey = aliasPreferenceKey(cookieScopeKey)
            removeKeysMatching { it == aliasKey }
        }.onFailure { error ->
            AppLogger.warn(TAG, error) { "Failed to clear cookie alias for scope=$cookieScopeKey" }
        }
    }

    fun clearAuthenticatedCaches() {
        runCatching {
            val guestKey = preferenceKey(GUEST_AUTH_SCOPE_KEY)
            removeKeysMatching { existingKey ->
                existingKey == LEGACY_KEY_CACHED_INDEX ||
                    (existingKey.startsWith(KEY_PREFIX) && existingKey != guestKey) ||
                    existingKey.startsWith(ALIAS_PREFIX)
            }
        }.onFailure { error ->
            AppLogger.warn(TAG, error) { "Failed to clear authenticated forum index caches" }
        }
    }

    private fun resolveScopeKey(scopeKey: String): String {
        if (!scopeKey.startsWith(COOKIE_SCOPE_PREFIX)) return scopeKey
        val mapped = read(aliasPreferenceKey(scopeKey))?.trim().orEmpty()
        return if (mapped.startsWith(UID_SCOPE_PREFIX)) mapped else scopeKey
    }

    internal companion object {
        const val TAG = "ForumIndexCache"
        const val PREFERENCES_NAME = "forum_index_cache"
        const val LEGACY_KEY_CACHED_INDEX = "cached_index"
        const val KEY_PREFIX = "cached_index_"
        const val ALIAS_PREFIX = "scope_alias_"
        const val COOKIE_SCOPE_PREFIX = "auth_"
        const val UID_SCOPE_PREFIX = "uid_"

        fun preferenceKey(scopeKey: String): String = "$KEY_PREFIX$scopeKey"
        fun aliasPreferenceKey(cookieScopeKey: String): String = "$ALIAS_PREFIX$cookieScopeKey"
    }
}

internal class ForumIndexCacheCoordinator(
    private val store: ForumIndexCacheStore,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val mutex = Mutex()

    suspend fun loadOrDefault(scopeKey: String): YamiboForumIndex = loadWithScope(scopeKey).index

    suspend fun loadWithScope(scopeKey: String): ForumIndexCacheLoadResult = mutex.withLock {
        withContext(ioDispatcher) {
            store.loadWithScope(scopeKey)
        }
    }

    suspend fun save(
        scopeKey: String,
        index: YamiboForumIndex,
        cookieAliasScopeKey: String? = null,
    ) = mutex.withLock {
        withContext(ioDispatcher) {
            store.save(scopeKey, index, cookieAliasScopeKey)
        }
    }

    suspend fun clearCookieAlias(cookieScopeKey: String) = mutex.withLock {
        withContext(ioDispatcher) {
            store.clearCookieAlias(cookieScopeKey)
        }
    }

    suspend fun clearAuthenticatedCaches() = mutex.withLock {
        withContext(ioDispatcher) {
            store.clearAuthenticatedCaches()
        }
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
    val seenCategoryIds = HashSet<Int>(categoriesArray.length() * 2)
    val seenForumIds = HashSet<Int>(32)
    val categories = buildList(categoriesArray.length()) {
        for (i in 0 until categoriesArray.length()) {
            val categoryObj = categoriesArray.opt(i) as? JSONObject ?: continue
            val categoryId = categoryObj.strictPositiveInt("id") ?: continue
            if (categoryId in seenCategoryIds) continue
            val categoryName = categoryObj.strictString("name")?.trim().orEmpty()
            if (categoryName.isEmpty()) continue
            val forumsArray = categoryObj.opt("forums") as? JSONArray ?: continue
            val forums = buildList(forumsArray.length()) {
                for (j in 0 until forumsArray.length()) {
                    val forumObj = forumsArray.opt(j) as? JSONObject ?: continue
                    val forumId = forumObj.strictPositiveInt("id") ?: continue
                    val forumName = forumObj.strictString("name")?.trim().orEmpty()
                    if (forumName.isEmpty()) continue
                    val description = forumObj.strictOptionalString("description") ?: continue
                    if (!seenForumIds.add(forumId)) continue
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
                seenCategoryIds.add(categoryId)
                add(YamiboForumCategory(id = categoryId, name = categoryName, forums = forums))
            }
        }
    }
    return categories.takeIf(List<YamiboForumCategory>::isNotEmpty)?.let(::YamiboForumIndex)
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
