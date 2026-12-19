package com.yamibo.pocket300.api

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class YamiboForum(
    val id: Int,
    val name: String,
    val postCount: Int,
    val threadCount: Int,
    val todayPostCount: Int,
    val description: String,
) {
    internal val topic = forumTopic(name)
}

data class YamiboForumCategory(val id: Int, val name: String, val forums: List<YamiboForum>)
data class YamiboForumIndex(val categories: List<YamiboForumCategory>)

internal data class YamiboForumIndexResponse(
    val index: YamiboForumIndex,
    val resolvedScopeKey: String?,
    val cookieScopeKey: String,
)

class YamiboForumsApi(private val client: YamiboClient) {
    suspend fun getForumIndex(): YamiboForumIndex = getForumIndexWithAuth().index

    internal suspend fun getForumIndexWithAuth(): YamiboForumIndexResponse {
        val response = client.requestMobileApi(mapOf("module" to "forumindex"))
        val serverCode = response.message?.code?.takeIf(String::isNotBlank) ?: response.error
        if (serverCode != null) {
            throw YamiboApiException(
                YamiboApiErrorCode.SERVER_ERROR,
                response.message?.message?.takeIf(String::isNotBlank) ?: "百合会板块服务返回了错误",
                serverCode,
            )
        }
        val variables = response.variables ?: invalidResponse("百合会未返回板块首页数据")
        val resolvedScopeKey = when (val uid = variables.stringOrNull("member_uid")?.toIntOrNull()) {
            null -> null
            0 -> GUEST_AUTH_SCOPE_KEY
            else -> if (uid > 0) "uid_$uid" else null
        }
        val cookieScopeKey = withContext(Dispatchers.IO) { client.readCookieScopeKey() }
        return YamiboForumIndexResponse(
            index = parseForumIndex(variables),
            resolvedScopeKey = resolvedScopeKey,
            cookieScopeKey = cookieScopeKey,
        )
    }
}

fun parseForumIndex(variables: JSONObject): YamiboForumIndex {
    val forumList = variables.arrayOrNull("forumlist") ?: invalidResponse("百合会未返回板块首页数据")
    val categoryList = variables.arrayOrNull("catlist") ?: invalidResponse("百合会未返回板块首页数据")
    val forums = forumList.objects("百合会返回了无效的板块数据").map(::parseForum)
    val byId = LinkedHashMap<Int, YamiboForum>(forums.size)
    forums.forEach { forum -> byId.putIfAbsent(forum.id, forum) }
    val seenCategoryIds = HashSet<Int>()
    val seenForumIds = HashSet<Int>()
    val categories = categoryList.objects("百合会返回了无效的板块分类数据").mapNotNull { category ->
        val ids = category.arrayOrNull("forums") ?: invalidResponse("百合会返回了无效的板块分类数据")
        val categoryId = category.positiveInt("fid", "百合会板块分类数据")
        val categoryName = category.requiredString("name", "百合会板块分类数据")
        val parsedIds = (0 until ids.length()).map { index ->
            ids.optString(index, "").toIntOrNull()
                ?.takeIf { it > 0 }
                ?: invalidResponse("百合会板块分类包含无效的板块 ID")
        }
        if (!seenCategoryIds.add(categoryId)) return@mapNotNull null
        val resolvedForums = parsedIds.mapNotNull { forumId ->
            val forum = byId[forumId] ?: return@mapNotNull null
            if (seenForumIds.add(forum.id)) forum else null
        }
        YamiboForumCategory(
            id = categoryId,
            name = categoryName,
            forums = resolvedForums,
        )
    }
    return YamiboForumIndex(categories)
}

private fun parseForum(value: JSONObject): YamiboForum = YamiboForum(
    id = value.positiveInt("fid", "百合会板块数据"),
    name = value.requiredString("name", "百合会板块数据"),
    postCount = value.nonNegativeInt("posts", "百合会板块数据"),
    threadCount = value.nonNegativeInt("threads", "百合会板块数据"),
    todayPostCount = value.nonNegativeInt("todayposts", "百合会板块数据"),
    description = value.stringOrNull("description").orEmpty(),
)

private fun org.json.JSONArray.objects(errorMessage: String): List<JSONObject> =
    (0 until length()).map { index -> opt(index) as? JSONObject ?: invalidResponse(errorMessage) }
