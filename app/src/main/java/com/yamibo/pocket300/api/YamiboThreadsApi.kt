package com.yamibo.pocket300.api

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI

data class GetUserThreadsInput(
    val uid: Int,
    val page: Int = 1,
)

data class GetUserRepliesInput(
    val uid: Int,
    val page: Int = 1,
)

data class YamiboUserReply(
    val threadId: Int,
    val postId: Int?,
    val subject: String,
    val forumName: String?,
    val replyExcerpt: String?,
    val createdAtText: String,
    val webUrl: String,
)

data class YamiboUserRepliesPage(
    val uid: Int,
    val replies: List<YamiboUserReply>,
    val pagination: YamiboForumPagination,
)

data class YamiboUserThread(
    val id: Int,
    val subject: String,
    val forumName: String?,
    val createdAtText: String,
    val replyCount: Int?,
    val viewCount: Int?,
    val webUrl: String,
)

data class YamiboUserThreadsPage(
    val uid: Int,
    val threads: List<YamiboUserThread>,
    val pagination: YamiboForumPagination,
)

data class GetForumThreadsInput(
    val forumId: Int,
    val page: Int = 1,
    val pageSize: Int = 20,
    val typeId: Int? = null,
    val sort: YamiboForumThreadSort = YamiboForumThreadSort.LATEST_REPLY,
)

enum class YamiboForumThreadSort(
    internal val filter: String,
    internal val orderBy: String? = null,
    internal val digest: Int? = null,
) {
    LATEST_REPLY("lastpost", "lastpost"),
    POPULAR("heat", "heats"),
    DIGEST("digest", "heats", digest = 1),
    NEWEST("dateline", "dateline"),
}

data class YamiboForumDetails(val name: String, val threadCount: Int)
data class YamiboForumChild(val id: Int, val name: String, val threadCount: Int)
data class YamiboThreadType(val id: Int, val name: String)
data class YamiboThreadAuthor(val name: String, val id: Int? = null)

data class YamiboThread(
    val author: YamiboThreadAuthor,
    val createdAtText: String,
    val id: Int,
    val replyCount: Int,
    val stickyLevel: Int,
    val subject: String,
    val typeName: String?,
)

data class YamiboForumPagination(val hasNextPage: Boolean, val page: Int)

data class YamiboForumThreadsPage(
    val forum: YamiboForumDetails,
    val pagination: YamiboForumPagination,
    val subforums: List<YamiboForumChild>,
    val threadTypes: List<YamiboThreadType>,
    val threads: List<YamiboThread>,
)

class YamiboThreadsApi(private val client: YamiboClient) {
    suspend fun getForumThreads(input: GetForumThreadsInput): YamiboForumThreadsPage {
        val response = client.requestMobileApi(buildForumThreadsParameters(input))
        val serverCode = response.message?.code?.takeIf(String::isNotBlank) ?: response.error
        if (serverCode != null) {
            val message = if (serverCode == "forum_nonexistence") {
                "板块不存在或当前账号无权访问"
            } else {
                response.message?.message?.takeIf(String::isNotBlank) ?: "百合会帖子服务返回了错误"
            }
            throw YamiboApiException(YamiboApiErrorCode.SERVER_ERROR, message, serverCode)
        }
        return parseForumThreads(
            response.variables ?: invalidResponse("百合会未返回帖子列表数据"),
            hasUnknownTotal = input.typeId != null ||
                input.sort != YamiboForumThreadSort.LATEST_REPLY,
        )
    }

    suspend fun getUserThreads(input: GetUserThreadsInput): YamiboUserThreadsPage {
        require(input.uid > 0) { "uid must be a positive integer" }
        require(input.page > 0) { "page must be a positive integer" }
        val response = client.requestPage(
            "/home.php",
            mapOf(
                "do" to "thread",
                "from" to "space",
                "mobile" to "2",
                "mod" to "space",
                "page" to input.page.toString(),
                "type" to "thread",
                "uid" to input.uid.toString(),
                "view" to "me",
            ),
        )
        return parseUserThreadsPage(response.html, response.url, input.uid, input.page)
    }

    suspend fun getUserReplies(input: GetUserRepliesInput): YamiboUserRepliesPage {
        require(input.uid > 0) { "uid must be a positive integer" }
        require(input.page > 0) { "page must be a positive integer" }
        val response = client.requestPage(
            "/home.php",
            mapOf(
                "do" to "thread",
                "from" to "space",
                "mobile" to "2",
                "mod" to "space",
                "page" to input.page.toString(),
                "type" to "reply",
                "uid" to input.uid.toString(),
                "view" to "me",
            ),
        )
        return parseUserRepliesPage(response.html, response.url, input.uid, input.page)
    }
}

internal fun buildForumThreadsParameters(input: GetForumThreadsInput): Map<String, String> {
    require(input.forumId > 0) { "forumId must be a positive integer" }
    require(input.page > 0) { "page must be a positive integer" }
    require(input.pageSize > 0) { "pageSize must be a positive integer" }
    require(input.pageSize <= 100) { "pageSize must not exceed 100" }
    input.typeId?.let { require(it > 0) { "typeId must be a positive integer" } }

    return buildMap(8) {
        put("fid", input.forumId.toString())
        put("module", "forumdisplay")
        put("page", input.page.toString())
        put("tpp", input.pageSize.toString())
        put("filter", input.sort.filter)
        input.sort.orderBy?.let { put("orderby", it) }
        input.sort.digest?.let { put("digest", it.toString()) }
        input.typeId?.let { put("typeid", it.toString()) }
    }
}

fun parseForumThreads(
    variables: JSONObject,
    hasUnknownTotal: Boolean = false,
): YamiboForumThreadsPage {
    val rawThreads = variables.opt("forum_threadlist") as? JSONArray
        ?: invalidResponse("百合会未返回帖子列表数据")
    val rawSubforums = variables.opt("sublist") as? JSONArray
        ?: invalidResponse("百合会未返回帖子列表数据")
    val forum = parseThreadForum(variables.opt("forum"))
    val page = variables.paginationInt("page")
    val pageSize = variables.paginationInt("tpp")
    val threadTypes = parseThreadTypes(variables.opt("threadtypes"))
    val threads = rawThreads.mapObjects("百合会返回了无效的帖子数据") { parseThread(it, threadTypes) }
    return YamiboForumThreadsPage(
        forum = forum,
        pagination = YamiboForumPagination(
            hasNextPage = if (hasUnknownTotal) {
                threads.size >= pageSize
            } else {
                page.toLong() * pageSize < forum.threadCount
            },
            page = page,
        ),
        subforums = rawSubforums.mapObjects("百合会返回了无效的子板块数据", ::parseThreadSubforum),
        threadTypes = threadTypes,
        threads = threads,
    )
}

private fun parseThreadForum(raw: Any?): YamiboForumDetails {
    val value = raw as? JSONObject ?: invalidResponse("百合会返回了无效的板块详情")
    if (!(value.opt("redirect") as? String).isNullOrEmpty()) {
        throw YamiboApiException(YamiboApiErrorCode.SERVER_ERROR, "该板块是外部链接", "forum_redirect")
    }
    return YamiboForumDetails(
        name = value.threadString("name"),
        threadCount = nonNegative(value.opt("threadcount"), "threadcount"),
    )
}

private fun parseThreadSubforum(value: JSONObject) = YamiboForumChild(
    id = positive(value.opt("fid"), "fid"),
    name = value.threadString("name"),
    threadCount = nonNegative(value.opt("threads"), "threads"),
)

private fun parseThread(value: JSONObject, types: List<YamiboThreadType>): YamiboThread {
    val typeId = value.opt("typeid")
    val author = value.opt("author")
    val authorId = value.opt("authorid")
    val date = value.opt("dateline")
    val tid = value.opt("tid")
    val replies = value.opt("replies")
    val order = value.opt("displayorder")
    val subject = value.opt("subject")
    val typeName = types.nameFor(threadTypeId(typeId))
    val name = author as? String ?: missingString("author")
    val id = optionalAuthorId(authorId)
    return YamiboThread(
        author = YamiboThreadAuthor(name, if (id > 0) id else null),
        createdAtText = date as? String ?: missingString("dateline"),
        id = positive(tid, "tid"),
        replyCount = nonNegative(replies, "replies"),
        stickyLevel = nonNegative(order, "displayorder"),
        subject = subject as? String ?: missingString("subject"),
        typeName = typeName,
    )
}

private fun optionalAuthorId(raw: Any?): Int = when (raw) {
    is String -> raw.decimal(null)
    is Int -> raw
    is Long -> if (raw in 1..Int.MAX_VALUE.toLong()) raw.toInt() else 0
    null, JSONObject.NULL, is JSONArray, is JSONObject -> 0
    else -> raw.toString().toIntOrNull() ?: 0
}

private fun parseThreadTypes(raw: Any?): List<YamiboThreadType> {
    if (raw == null || raw == JSONObject.NULL) return emptyList()
    val value = raw as? JSONObject ?: invalidResponse("百合会返回了无效的主题分类数据")
    val types = value.opt("types") as? JSONObject ?: invalidResponse("百合会返回了无效的主题分类数据")
    val result = ArrayList<YamiboThreadType>(types.length())
    val keys = types.keys()
    var sorted = true
    var previous = 0
    while (keys.hasNext()) {
        val rawId = keys.next()
        val id = rawId.toIntOrNull()?.takeIf { it > 0 }
            ?: invalidResponse("百合会返回了无效的主题分类数据")
        val name = types.opt(rawId) as? String ?: invalidResponse("百合会返回了无效的主题分类数据")
        if (id < previous) sorted = false
        previous = id
        result.add(YamiboThreadType(id, name))
    }
    if (!sorted) result.sortWith { a, b -> a.id.compareTo(b.id) }
    return result
}

private fun List<YamiboThreadType>.nameFor(id: Int): String? {
    if (id == 0) return null
    if (id <= size) {
        val candidate = this[id - 1]
        if (candidate.id == id && (id == size || this[id].id != id)) return candidate.name
    }
    var low = 0
    var high = size
    while (low < high) {
        val mid = (low + high) ushr 1
        if (this[mid].id <= id) low = mid + 1 else high = mid
    }
    return if (low > 0) this[low - 1].takeIf { it.id == id }?.name else null
}

private fun JSONObject.threadString(key: String): String =
    opt(key) as? String ?: missingString(key)

private fun missingString(key: String): Nothing = invalidResponse("百合会帖子数据缺少有效的 $key 字段")

private fun JSONObject.paginationInt(key: String): Int {
    val value = scalarInt(opt(key), key)
    if (value <= 0) invalidResponse("百合会返回了无效的分页数据")
    return value
}

private fun nonNegative(raw: Any?, key: String): Int {
    if (raw == null || raw === JSONObject.NULL || (raw is String && raw.isEmpty())) return 0
    val value = scalarInt(raw, key)
    if (value < 0) invalidInteger(key)
    return value
}

private fun positive(raw: Any?, key: String): Int {
    val value = scalarInt(raw, key)
    if (value <= 0) invalidInteger(key)
    return value
}

private fun scalarInt(raw: Any?, field: String): Int = when (raw) {
    is String -> raw.decimal(field)
    is Int -> raw
    is Long -> if (raw in Int.MIN_VALUE..Int.MAX_VALUE) raw.toInt() else invalidInteger(field)
    else -> invalidInteger(field)
}

private fun String.decimal(requiredField: String?): Int {
    if (length !in 1..9) return parseOtherInteger(requiredField)
    var value = 0
    for (i in indices) {
        val digit = this[i] - '0'
        if (digit !in 0..9) return parseOtherInteger(requiredField)
        value = value * 10 + digit
    }
    return value
}

private fun String.parseOtherInteger(requiredField: String?): Int =
    toIntOrNull() ?: if (requiredField == null) 0 else invalidInteger(requiredField)

private fun invalidInteger(field: String): Nothing =
    invalidResponse("百合会帖子数据包含无效的 $field 字段")

private fun threadTypeId(raw: Any?): Int {
    if (raw is String) {
        if (raw.isEmpty()) return 0
        if (raw.length == 1 && raw[0] in '0'..'9') return raw[0] - '0'
    } else if (raw == null || raw === JSONObject.NULL || raw == 0) return 0
    val value = scalarInt(raw, "typeid")
    if (value <= 0) invalidInteger("typeid")
    return value
}

private inline fun <T> JSONArray.mapObjects(error: String, transform: (JSONObject) -> T): List<T> {
    val size = length()
    if (size == 0) return emptyList()
    val result = ArrayList<T>(size)
    for (index in 0 until size) {
        result.add(transform(opt(index) as? JSONObject ?: invalidResponse(error)))
    }
    return result
}

internal fun parseUserThreadsPage(
    html: String,
    responseUrl: String,
    uid: Int,
    page: Int,
): YamiboUserThreadsPage {
    if (isUserThreadsLoginPage(html, responseUrl)) {
        throw YamiboApiException(YamiboApiErrorCode.SERVER_ERROR, "请先登录百合会", "not_authenticated")
    }
    parseUserThreadsPageError(html)?.let { throw it }
    if (!matchesUserThreadsIdentity(html, responseUrl, uid)) {
        throw YamiboApiException(YamiboApiErrorCode.INVALID_RESPONSE, "无法解析该用户的主题列表")
    }

    val seenIds = mutableSetOf<Int>()
    val threads = mutableListOf<YamiboUserThread>()
    val containerBlocks = extractUserThreadItemBlocks(html)
    for (block in containerBlocks) {
        val parsed = parseUserThreadItemBlock(block) ?: continue
        if (seenIds.add(parsed.id)) {
            threads += parsed
        }
    }

    val hasNextPage = threads.isNotEmpty() && hasUserThreadsNextPage(html, page)
    return YamiboUserThreadsPage(
        uid = uid,
        threads = threads,
        pagination = YamiboForumPagination(hasNextPage = hasNextPage, page = page),
    )
}

internal fun parseUserRepliesPage(
    html: String,
    responseUrl: String,
    uid: Int,
    page: Int,
): YamiboUserRepliesPage {
    if (isUserThreadsLoginPage(html, responseUrl)) {
        throw YamiboApiException(YamiboApiErrorCode.SERVER_ERROR, "请先登录百合会", "not_authenticated")
    }
    parseUserThreadsPageError(html)?.let { throw it }
    if (!matchesUserRepliesIdentity(html, responseUrl, uid)) {
        throw YamiboApiException(YamiboApiErrorCode.INVALID_RESPONSE, "无法解析该用户的回复列表")
    }

    val seenKeys = mutableSetOf<String>()
    val replies = mutableListOf<YamiboUserReply>()
    val containerBlocks = extractUserReplyItemBlocks(html)
    for (block in containerBlocks) {
        val parsed = parseUserReplyItemBlock(block)
        if (parsed != null) {
            val prev = replies.lastOrNull()
            // Desktop Discuz reply tables often place the thread title in one <tr> and the findpost
            // detail row(s) in the immediately following <tr>(s) for the same threadId.
            if (prev != null &&
                prev.threadId == parsed.threadId &&
                prev.postId == null &&
                parsed.postId != null &&
                block.contains("findpost", ignoreCase = true)
            ) {
                val merged = prev.copy(
                    postId = parsed.postId,
                    replyExcerpt = parsed.replyExcerpt ?: parsed.subject.takeIf { it != prev.subject },
                    createdAtText = parsed.createdAtText.ifEmpty { prev.createdAtText },
                    webUrl = parsed.webUrl,
                )
                replies[replies.lastIndex] = merged
                seenKeys.add(userReplyDedupKey(merged))
                continue
            }
            val key = userReplyDedupKey(parsed)
            if (seenKeys.add(key)) {
                replies += parsed
            }
        }
    }

    val hasNextPage = replies.isNotEmpty() && hasUserThreadsNextPage(html, page)
    return YamiboUserRepliesPage(
        uid = uid,
        replies = replies,
        pagination = YamiboForumPagination(hasNextPage = hasNextPage, page = page),
    )
}

private fun matchesUserRepliesIdentity(html: String, responseUrl: String, uid: Int): Boolean {
    if (!matchesUserThreadsIdentity(html, responseUrl, uid)) return false
    if ("type=reply" in responseUrl) return true
    if ("type=reply" in html) return true
    return html.contains("goto=findpost", ignoreCase = true)
}

internal fun userReplyDedupKey(reply: YamiboUserReply): String =
    if (reply.postId != null) {
        "${reply.threadId}:${reply.postId}"
    } else {
        "${reply.threadId}:0:${reply.createdAtText}:${reply.replyExcerpt.orEmpty().hashCode()}"
    }

private fun extractUserReplyItemBlocks(html: String): List<String> {
    val scopedHtml = USER_THREAD_LIST_SECTION_PATTERN.find(html)?.value ?: html
    val listItems = USER_THREAD_LI_PATTERN.findAll(scopedHtml).map { it.groupValues[1] }.toList()
    if (listItems.any { USER_REPLY_LINK_PATTERN.containsMatchIn(it) }) return listItems
    val tableRows = USER_THREAD_TR_PATTERN.findAll(scopedHtml).map { it.groupValues[1] }.toList()
    if (tableRows.any { USER_REPLY_LINK_PATTERN.containsMatchIn(it) }) return tableRows
    return emptyList()
}

private fun parseUserReplyItemBlock(block: String): YamiboUserReply? {
    val linkMatch = USER_REPLY_LINK_PATTERN.find(block) ?: return null
    val href = cleanUserThreadHtmlText(linkMatch.groupValues[1])
    val threadId = extractReplyThreadId(href) ?: return null
    val postId = extractReplyPostId(block)
    val innerHtml = linkMatch.groupValues[2]
    val subject = cleanUserThreadHtmlText(
        innerHtml.replace(USER_THREAD_INNER_BADGE_PATTERN, " "),
    ).ifEmpty {
        USER_THREAD_TITLE_ATTR_PATTERN.find(linkMatch.value)?.groupValues?.get(1)?.let(::cleanUserThreadHtmlText).orEmpty()
    }
    if (subject.isEmpty()) return null

    val forumName = USER_THREAD_FORUM_LINK_PATTERN.find(block)?.groupValues?.get(1)
        ?.let(::cleanUserThreadHtmlText)
        ?.takeIf(String::isNotEmpty)

    val replyExcerpt = USER_REPLY_EXCERPT_PATTERN.find(block)?.let { match ->
        match.groupValues[1].ifEmpty { match.groupValues[2] }
    }?.let(::cleanUserThreadHtmlText)?.takeIf { it.isNotEmpty() && it != subject }

    val blockPlain = cleanUserThreadHtmlText(block)
    val createdAtText = USER_THREAD_DATE_PATTERN.find(blockPlain)?.value.orEmpty()
    val webUrl = if (postId != null) {
        "$YAMIBO_ORIGIN/forum.php?mod=redirect&goto=findpost&ptid=$threadId&pid=$postId"
    } else {
        "$YAMIBO_ORIGIN/thread-$threadId-1-1.html"
    }

    return YamiboUserReply(
        threadId = threadId,
        postId = postId,
        subject = subject,
        forumName = forumName,
        replyExcerpt = replyExcerpt,
        createdAtText = createdAtText,
        webUrl = webUrl,
    )
}

private fun extractReplyThreadId(href: String): Int? {
    extractThreadIdFromHref(href)?.let { return it }
    return USER_REPLY_PTID_PATTERN.find(href)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }
}

private fun extractReplyPostId(block: String): Int? {
    val unescaped = block.replace("&amp;", "&")
    return USER_REPLY_PID_PATTERN.find(unescaped)?.let { match ->
        match.groupValues[1].ifEmpty { match.groupValues[2] }.toIntOrNull()
    }?.takeIf { it > 0 }
}

private fun matchesUserThreadsIdentity(html: String, responseUrl: String, uid: Int): Boolean {
    val urlUid = extractUserThreadsUid(responseUrl)
    if (urlUid != null && urlUid != uid) return false
    val isSpaceThreadUrl = runCatching {
        val uri = URI(responseUrl)
        val path = uri.path.orEmpty()
        val query = uri.rawQuery.orEmpty()
        (path.endsWith("/home.php") && ("do=thread" in query || "mod=space" in query)) ||
            "space-uid-$uid" in path
    }.getOrDefault(false)
    val hasThreadContainer = USER_THREAD_CONTAINER_PATTERN.containsMatchIn(html)
    if (urlUid == uid && (isSpaceThreadUrl || hasThreadContainer)) return true
    return hasThreadContainer && Regex("""\buid=$uid(?:\D|$)|\bspace-uid-$uid\.html""", RegexOption.IGNORE_CASE)
        .containsMatchIn(html)
}

private fun isUserThreadsLoginPage(html: String, responseUrl: String): Boolean {
    val uriMatch = runCatching {
        val uri = URI(responseUrl)
        uri.path.endsWith("/member.php") && uri.query.orEmpty().split('&').any { it == "mod=logging" }
    }.getOrDefault(false)
    return uriMatch ||
        Regex("""\bpg_logging\b""", RegexOption.IGNORE_CASE).containsMatchIn(html) ||
        Regex("""<form\b[^>]*\bid=["']loginform["']""", RegexOption.IGNORE_CASE).containsMatchIn(html)
}

private fun parseUserThreadsPageError(html: String): YamiboApiException? {
    val messageBlock = Regex(
        """<div\b[^>]*id=["']messagetext["'][^>]*>([\s\S]*?)</div>|<div\b[^>]*class=["'][^"']*\balert_error\b[^"']*["'][^>]*>([\s\S]*?)</div>""",
        RegexOption.IGNORE_CASE,
    ).find(html)?.let { match ->
        cleanUserThreadHtmlText(match.groupValues[1].ifEmpty { match.groupValues[2] })
    }?.takeIf(String::isNotEmpty) ?: return null
    return when {
        "登录" in messageBlock ->
            YamiboApiException(YamiboApiErrorCode.SERVER_ERROR, "请先登录百合会", "not_authenticated")
        "不存在" in messageBlock ->
            YamiboApiException(YamiboApiErrorCode.SERVER_ERROR, "该用户不存在", "space_does_not_exist")
        "权限" in messageBlock || "隐私" in messageBlock ->
            YamiboApiException(YamiboApiErrorCode.SERVER_ERROR, "暂无权限查看该用户的主题", "nopermission")
        else ->
            YamiboApiException(YamiboApiErrorCode.SERVER_ERROR, messageBlock)
    }
}

private fun extractUserThreadsUid(responseUrl: String): Int? {
    val uri = runCatching { URI(responseUrl) }.getOrNull() ?: return null
    val queryUid = uri.rawQuery.orEmpty()
        .split('&')
        .firstNotNullOfOrNull { pair ->
            val parts = pair.split('=', limit = 2)
            if (parts.size == 2 && parts[0].equals("uid", ignoreCase = true)) parts[1].toIntOrNull() else null
        }
    if (queryUid != null) return queryUid
    return Regex("""(?:^|/)space-uid-(\d+)\.html""", RegexOption.IGNORE_CASE)
        .find(uri.path.orEmpty())
        ?.groupValues
        ?.get(1)
        ?.toIntOrNull()
}

private fun extractUserThreadItemBlocks(html: String): List<String> {
    val scopedHtml = USER_THREAD_LIST_SECTION_PATTERN.find(html)?.value ?: html
    val listItems = USER_THREAD_LI_PATTERN.findAll(scopedHtml).map { it.groupValues[1] }.toList()
    if (listItems.any { USER_THREAD_LINK_PATTERN.containsMatchIn(it) }) return listItems
    val tableRows = USER_THREAD_TR_PATTERN.findAll(scopedHtml).map { it.groupValues[1] }.toList()
    if (tableRows.any { USER_THREAD_LINK_PATTERN.containsMatchIn(it) }) return tableRows
    return emptyList()
}

private fun parseUserThreadItemBlock(block: String): YamiboUserThread? {
    val linkMatch = USER_THREAD_LINK_PATTERN.find(block) ?: return null
    val href = cleanUserThreadHtmlText(linkMatch.groupValues[1])
    val threadId = extractThreadIdFromHref(href) ?: return null
    val innerHtml = linkMatch.groupValues[2]
    val subject = cleanUserThreadHtmlText(
        innerHtml.replace(USER_THREAD_INNER_BADGE_PATTERN, " "),
    ).ifEmpty {
        USER_THREAD_TITLE_ATTR_PATTERN.find(linkMatch.value)?.groupValues?.get(1)?.let(::cleanUserThreadHtmlText).orEmpty()
    }
    if (subject.isEmpty()) return null

    val forumName = USER_THREAD_FORUM_LINK_PATTERN.find(block)?.groupValues?.get(1)
        ?.let(::cleanUserThreadHtmlText)
        ?.takeIf(String::isNotEmpty)

    var replyCount: Int? = null
    var viewCount: Int? = null
    val slashStats = USER_THREAD_SLASH_STATS_PATTERN.find(block)
    if (slashStats != null) {
        replyCount = slashStats.groupValues[1].toIntOrNull()
        viewCount = slashStats.groupValues[2].toIntOrNull()
    } else {
        replyCount = USER_THREAD_NUM_SPAN_PATTERN.find(block)?.groupValues?.get(1)?.toIntOrNull()
            ?: USER_THREAD_REPLY_LABEL_PATTERN.find(block)?.groupValues?.get(1)?.toIntOrNull()
        viewCount = USER_THREAD_VIEW_LABEL_PATTERN.find(block)?.groupValues?.get(1)?.toIntOrNull()
    }

    val blockPlain = cleanUserThreadHtmlText(block)
    val createdAtText = USER_THREAD_DATE_PATTERN.find(blockPlain)?.value.orEmpty()
    val webUrl = "$YAMIBO_ORIGIN/thread-$threadId-1-1.html"

    return YamiboUserThread(
        id = threadId,
        subject = subject,
        forumName = forumName,
        createdAtText = createdAtText,
        replyCount = replyCount,
        viewCount = viewCount,
        webUrl = webUrl,
    )
}

private fun extractThreadIdFromHref(href: String): Int? {
    USER_THREAD_SEO_ID_PATTERN.find(href)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }?.let { return it }
    USER_THREAD_QUERY_ID_PATTERN.find(href)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }?.let { return it }
    return null
}

private fun hasUserThreadsNextPage(html: String, currentPage: Int): Boolean {
    val pagerBlock = USER_THREAD_PAGER_PATTERN.find(html)?.value ?: return false
    if (USER_THREAD_NEXT_CLASS_PATTERN.containsMatchIn(pagerBlock)) return true
    if (Regex("""<a\b[^>]*href=["'][^"']*\bpage=${currentPage + 1}(?:\D|$)[^"']*["']""", RegexOption.IGNORE_CASE)
            .containsMatchIn(pagerBlock)
    ) return true
    return USER_THREAD_NEXT_TEXT_PATTERN.containsMatchIn(pagerBlock)
}

private fun cleanUserThreadHtmlText(value: String): String = value
    .replace(USER_THREAD_TAG_PATTERN, " ")
    .replace("&nbsp;", " ")
    .replace("&amp;", "&")
    .replace("&lt;", "<")
    .replace("&gt;", ">")
    .replace("&quot;", "\"")
    .replace("&#39;", "'")
    .replace(Regex("""&#(\d+);""")) { match ->
        match.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: match.value
    }
    .replace(Regex("""\s+"""), " ")
    .trim()

private val USER_THREAD_CONTAINER_PATTERN = Regex(
    """class=["'][^"']*\b(?:threadlist|pg_space|tl|bm_c)\b[^"']*["']""",
    RegexOption.IGNORE_CASE,
)
private val USER_THREAD_LIST_SECTION_PATTERN = Regex(
    """<div\b[^>]*class=["'][^"']*\b(?:threadlist|tl)\b[^"']*["'][^>]*>[\s\S]*?(?:<div\b[^>]*class=["'][^"']*\bpg\b|</form>|</body>|$)""",
    RegexOption.IGNORE_CASE,
)
private val USER_THREAD_PAGER_PATTERN = Regex(
    """<div\b[^>]*class=["'][^"']*\b(?:pg|page)\b[^"']*["'][^>]*>[\s\S]*?</div>""",
    RegexOption.IGNORE_CASE,
)
private val USER_THREAD_LI_PATTERN = Regex("""<li\b[^>]*>([\s\S]*?)</li>""", RegexOption.IGNORE_CASE)
private val USER_THREAD_TR_PATTERN = Regex("""<tr\b[^>]*>([\s\S]*?)</tr>""", RegexOption.IGNORE_CASE)
private val USER_THREAD_LINK_PATTERN = Regex(
    """<a\b[^>]*\bhref=["']([^"']*(?:thread-\d+-|mod=viewthread[^"']*tid=\d+)[^"']*)["'][^>]*>([\s\S]*?)</a>""",
    RegexOption.IGNORE_CASE,
)
private val USER_THREAD_INNER_BADGE_PATTERN = Regex(
    """<span\b[^>]*class=["'][^"']*\b(?:num|icon|reply|by)\b[^"']*["'][^>]*>[\s\S]*?</span>""",
    RegexOption.IGNORE_CASE,
)
private val USER_THREAD_TITLE_ATTR_PATTERN = Regex("""\btitle=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
private val USER_THREAD_FORUM_LINK_PATTERN = Regex(
    """<a\b[^>]*\bhref=["'][^"']*(?:forum-\d+-|mod=forumdisplay[^"']*fid=\d+)[^"']*["'][^>]*>([\s\S]*?)</a>""",
    RegexOption.IGNORE_CASE,
)
private val USER_THREAD_NUM_SPAN_PATTERN = Regex(
    """<span\b[^>]*class=["'][^"']*\bnum\b[^"']*["'][^>]*>\s*(\d+)\s*</span>""",
    RegexOption.IGNORE_CASE,
)
private val USER_THREAD_SLASH_STATS_PATTERN = Regex("""(?:回复|评论)?\s*(\d+)\s*/\s*(\d+)""")
private val USER_THREAD_REPLY_LABEL_PATTERN = Regex("""(?:回复|回帖)\s*[:：]?\s*(\d+)""")
private val USER_THREAD_VIEW_LABEL_PATTERN = Regex("""(?:查看|浏览)\s*[:：]?\s*(\d+)""")
private val USER_THREAD_DATE_PATTERN = Regex(
    """\d{4}-\d{1,2}-\d{1,2}(?:\s+\d{1,2}:\d{2})?|\d+\s*(?:分钟|小时|天)前|(?:今天|昨天|前天)(?:\s+\d{1,2}:\d{2})?""",
)
private val USER_THREAD_SEO_ID_PATTERN = Regex("""(?:^|/)thread-(\d+)-""", RegexOption.IGNORE_CASE)
private val USER_THREAD_QUERY_ID_PATTERN = Regex("""(?:[?&]|&amp;)tid=(\d+)""", RegexOption.IGNORE_CASE)
private val USER_THREAD_NEXT_CLASS_PATTERN = Regex(
    """<a\b[^>]*class=["'][^"']*\bnxt\b[^"']*["'][^>]*href=["'][^"']+["']""",
    RegexOption.IGNORE_CASE,
)
private val USER_THREAD_NEXT_TEXT_PATTERN = Regex(
    """<a\b[^>]*href=["'][^"']+["'][^>]*>\s*下一页\s*</a>""",
    RegexOption.IGNORE_CASE,
)
private val USER_THREAD_TAG_PATTERN = Regex("""<[^>]*>""")
private val USER_REPLY_LINK_PATTERN = Regex(
    """<a\b[^>]*href=["']([^"']*(?:thread-\d+-|mod=viewthread[^"']*\btid=\d+|goto=findpost[^"']*\bptid=\d+)[^"']*)["'][^>]*>([\s\S]*?)</a>""",
    RegexOption.IGNORE_CASE,
)
private val USER_REPLY_PTID_PATTERN = Regex("""\bptid=(\d+)""", RegexOption.IGNORE_CASE)
private val USER_REPLY_PID_PATTERN = Regex("""\bpid=(\d+)|#pid(\d+)""", RegexOption.IGNORE_CASE)
private val USER_REPLY_EXCERPT_PATTERN = Regex(
    """<div\b[^>]*class=["'][^"']*\b(?:xg1|quote|reply_content)\b[^"']*["'][^>]*>([\s\S]*?)</div>|<p\b[^>]*class=["'][^"']*\b(?:xg1|reply_excerpt)\b[^"']*["'][^>]*>([\s\S]*?)</p>""",
    RegexOption.IGNORE_CASE,
)
