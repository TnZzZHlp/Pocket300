package com.yamibo.pocket300.api

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

@Immutable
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

@Immutable
data class YamiboForumCategory(val id: Int, val name: String, val forums: List<YamiboForum>)

@Immutable
data class YamiboForumIndex(val categories: List<YamiboForumCategory>)

internal data class YamiboForumIndexResponse(
    val index: YamiboForumIndex,
    val resolvedScopeKey: String?,
    val cookieAliasScopeKey: String?,
)

class YamiboForumsApi(private val client: YamiboClient) {
    suspend fun getForumIndex(): YamiboForumIndex = getForumIndexWithAuth().index

    internal suspend fun getForumIndexWithAuth(): YamiboForumIndexResponse {
        val operationAuthVersion = client.authVersion
        val cookieScopeBefore = withContext(Dispatchers.IO) { client.readCookieScopeKey() }
        val response = client.requestMobileApi(mapOf("module" to "forumindex"))
        val acceptedVersion = response.acceptedAuthVersion
            ?: throw YamiboApiException(
                YamiboApiErrorCode.SERVER_ERROR,
                "登录状态已变化，请重试",
                serverCode = "auth_changed",
            )
        fun checkAuthVersion() {
            if (
                !client.isAuthVersionValid(operationAuthVersion, allowColdStartContinuation = true) ||
                !client.isAuthVersionValid(acceptedVersion)
            ) {
                throw YamiboApiException(
                    YamiboApiErrorCode.SERVER_ERROR,
                    "登录状态已变化，请重试",
                    serverCode = "auth_changed",
                )
            }
        }
        checkAuthVersion()
        val serverCode = response.message?.code?.takeIf(String::isNotBlank) ?: response.error
        if (serverCode != null) {
            throw YamiboApiException(
                YamiboApiErrorCode.SERVER_ERROR,
                response.message?.message?.takeIf(String::isNotBlank) ?: "百合会板块服务返回了错误",
                serverCode,
            )
        }
        val variables = response.variables ?: invalidResponse("百合会未返回板块首页数据")
        val resolvedScopeKey = when (val uid = variables.memberUidOrNull()) {
            null -> null
            0 -> GUEST_AUTH_SCOPE_KEY
            else -> "uid_$uid"
        }
        val index = withContext(Dispatchers.Default) { parseForumIndex(variables) }
        val cookieScopeAfter = withContext(Dispatchers.IO) { client.readCookieScopeKey() }
        val cookieAliasScopeKey = if (
            resolvedScopeKey != null &&
            resolvedScopeKey != GUEST_AUTH_SCOPE_KEY &&
            cookieScopeBefore.startsWith("auth_") &&
            cookieScopeBefore == cookieScopeAfter
        ) {
            cookieScopeBefore
        } else {
            null
        }
        checkAuthVersion()
        return YamiboForumIndexResponse(
            index = index,
            resolvedScopeKey = resolvedScopeKey,
            cookieAliasScopeKey = cookieAliasScopeKey,
        )
    }
}

fun parseForumIndex(variables: JSONObject): YamiboForumIndex {
    val forumList = variables.arrayOrNull("forumlist") ?: invalidResponse("百合会未返回板块首页数据")
    val categoryList = variables.arrayOrNull("catlist") ?: invalidResponse("百合会未返回板块首页数据")
    val forums = forumList.objects("百合会返回了无效的板块数据").map(::parseForum)
    val byId = LinkedHashMap<Int, YamiboForum>(forums.size)
    forums.forEach { forum ->
        val normalizedName = forum.name.trim()
        if (normalizedName.isEmpty()) return@forEach
        val normalizedForum = if (normalizedName == forum.name) forum else forum.copy(name = normalizedName)
        byId.putIfAbsent(normalizedForum.id, normalizedForum)
    }
    val seenCategoryIds = HashSet<Int>()
    val seenForumIds = HashSet<Int>()
    val categories = categoryList.objects("百合会返回了无效的板块分类数据").mapNotNull { category ->
        val ids = category.arrayOrNull("forums") ?: invalidResponse("百合会返回了无效的板块分类数据")
        val categoryId = category.positiveInt("fid", "百合会板块分类数据")
        val categoryName = category.requiredString("name", "百合会板块分类数据").trim()
        val parsedIds = (0 until ids.length()).map { index ->
            ids.optString(index, "").toIntOrNull()
                ?.takeIf { it > 0 }
                ?: invalidResponse("百合会板块分类包含无效的板块 ID")
        }
        if (categoryName.isEmpty() || categoryId in seenCategoryIds) return@mapNotNull null
        val categorySeenForumIds = HashSet<Int>()
        val resolvedForums = parsedIds.mapNotNull { forumId ->
            val forum = byId[forumId] ?: return@mapNotNull null
            if (forum.id !in seenForumIds && categorySeenForumIds.add(forum.id)) forum else null
        }
        if (resolvedForums.isNotEmpty()) {
            seenCategoryIds.add(categoryId)
            resolvedForums.forEach { seenForumIds.add(it.id) }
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
