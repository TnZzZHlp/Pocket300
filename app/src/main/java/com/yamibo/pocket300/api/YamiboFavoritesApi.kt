package com.yamibo.pocket300.api

import com.yamibo.pocket300.logging.AppLogger
import org.json.JSONArray
import org.json.JSONObject

data class YamiboFavoriteThread(
    val favoriteId: Int,
    val threadId: Int,
    val title: String,
    val description: String,
    val createdAtText: String,
    val author: YamiboPostAuthor? = null,
    val replyCount: Int? = null,
)

class YamiboFavoritesApi(private val client: YamiboClient) {
    private val favoritesCache = ApiTtlLruCache<Pair<Long, Int>, List<YamiboFavoriteThread>>(
        maxEntries = FAVORITES_CACHE_SIZE,
        ttlMillis = FAVORITES_CACHE_TTL_MILLIS,
        clockMillis = client.clockMillis,
    )

    fun peekFavoriteThreads(page: Int = 1): List<YamiboFavoriteThread>? {
        require(page > 0) { "page must be a positive integer" }
        return favoritesCache.peek(client.authVersion to page)
    }

    suspend fun getFavoriteThreads(
        page: Int = 1,
        forceRefresh: Boolean = false,
    ): List<YamiboFavoriteThread> {
        require(page > 0) { "page must be a positive integer" }
        return favoritesCache.getOrFetch(
            lockKey = page,
            keyProvider = { client.authVersion to page },
            forceRefresh = forceRefresh,
        ) {
            val response = client.requestMobileApi(
                favoriteThreadListParameters(page),
            )
            response.message?.let { message ->
                val loginRequired = message.code.startsWith("to_login") ||
                    message.code.startsWith("login_before_enter_home")
                throw YamiboApiException(
                    YamiboApiErrorCode.SERVER_ERROR,
                    if (loginRequired) "请先登录百合会" else message.message.ifBlank { "读取收藏失败" },
                    message.code,
                )
            }
            parseFavoriteThreads(response.variables ?: invalidResponse("百合会未返回收藏数据"))
        }
    }

    suspend fun addThread(threadId: Int) {
        require(threadId > 0) { "threadId must be a positive integer" }
        val session = YamiboAuthApi(client).requireSessionWithFormHash("百合会未返回收藏所需的校验值")
        client.requestPage(
            "/home.php",
            mapOf(
                "ac" to "favorite",
                "formhash" to session.formHash,
                "id" to threadId.toString(),
                "mobile" to "2",
                "mod" to "spacecp",
                "type" to "thread",
            ),
        )
        favoritesCache.clear()
        AppLogger.info(TAG) { "Thread $threadId added to favorites" }
    }

    suspend fun removeThread(favoriteId: Int) {
        require(favoriteId > 0) { "favoriteId must be a positive integer" }
        val session = YamiboAuthApi(client).requireSessionWithFormHash("百合会未返回取消收藏所需的校验值")
        client.requestPage(
            "/home.php",
            removeFavoriteParameters(favoriteId),
            removeFavoriteForm(session.formHash),
        )
        favoritesCache.clear()
        AppLogger.info(TAG) { "Favorite $favoriteId removed" }
    }

    private companion object {
        const val TAG = "Favorites"
        const val FAVORITES_CACHE_SIZE = 8
        const val FAVORITES_CACHE_TTL_MILLIS = 120_000L
    }
}

internal fun favoriteThreadListParameters(page: Int): Map<String, String> = mapOf(
    "module" to "myfavthread",
    "page" to page.toString(),
)

internal fun removeFavoriteParameters(favoriteId: Int): Map<String, String> = mapOf(
    "ac" to "favorite",
    "favid" to favoriteId.toString(),
    "mobile" to "2",
    "mod" to "spacecp",
    "op" to "delete",
    "type" to "thread",
)

internal fun removeFavoriteForm(formHash: String): Map<String, String> = mapOf(
    "deletesubmit" to "1",
    "formhash" to formHash,
)

internal fun parseFavoriteThreads(variables: JSONObject): List<YamiboFavoriteThread> {
    val raw = variables.opt("list")
    if (raw == null || raw == JSONObject.NULL) return emptyList()
    val list = raw as? JSONArray ?: invalidResponse("百合会返回了无效的收藏数据")
    return (0 until list.length()).map { index ->
        val value = list.opt(index) as? JSONObject ?: invalidResponse("百合会返回了无效的收藏条目")
        YamiboFavoriteThread(
            favoriteId = value.positiveFavoriteInt("favid"),
            threadId = value.positiveFavoriteInt("id"),
            title = value.favoriteString("title"),
            description = value.favoriteString("description", ""),
            createdAtText = value.favoriteString("dateline", ""),
            author = value.favoriteString("author", "").takeIf(String::isNotBlank)?.let { name ->
                val authorId = value.opt("authorid")?.toString()?.toIntOrNull()?.takeIf { it > 0 }
                YamiboPostAuthor(avatarUrl = authorId?.let(::yamiboAvatarUrl), id = authorId, name = name)
            },
            replyCount = value.opt("replies")?.toString()?.toIntOrNull()?.takeIf { it >= 0 },
        )
    }
}

private fun JSONObject.positiveFavoriteInt(key: String): Int =
    opt(key)?.toString()?.toIntOrNull()?.takeIf { it > 0 }
        ?: invalidResponse("百合会收藏条目包含无效的 $key 字段")

private fun JSONObject.favoriteString(key: String, fallback: String? = null): String {
    val value = opt(key).takeUnless { it == null || it == JSONObject.NULL } as? String
    return value ?: fallback ?: invalidResponse("百合会收藏条目缺少 $key 字段")
}
