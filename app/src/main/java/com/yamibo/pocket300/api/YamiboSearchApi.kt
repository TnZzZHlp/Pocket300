package com.yamibo.pocket300.api

import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import kotlin.math.ceil

enum class YamiboSearchScope { SITE, FORUM }
enum class YamiboThreadSearchType { KEYWORD, TITLE, USER_ID }

data class SearchSiteThreadsInput(
    val keyword: String,
    val page: Int = 1,
    val searchId: Int? = null,
    val type: YamiboThreadSearchType = YamiboThreadSearchType.TITLE,
)
data class SearchForumThreadsInput(
    val keyword: String,
    val forumId: Int,
    val page: Int = 1,
    val searchId: Int? = null,
    val type: YamiboThreadSearchType = YamiboThreadSearchType.TITLE,
    val includeForumIds: List<Int> = emptyList(),
)

data class YamiboSearchAuthor(val avatarUrl: String?, val id: Int?, val name: String)
data class YamiboSearchForum(val id: Int, val name: String, val webUrl: String)
data class YamiboSearchThread(
    val author: YamiboSearchAuthor,
    val createdAtText: String,
    val excerpt: String?,
    val forum: YamiboSearchForum,
    val id: Int,
    val imageUrls: List<String>,
    val replyCount: Int,
    val subject: String,
    val viewCount: Int,
    val webUrl: String,
)

data class YamiboSearchPagination(
    val hasNextPage: Boolean,
    val page: Int,
    val pageSize: Int,
    val searchId: Int?,
    val totalPages: Int,
    val totalThreads: Int,
)

data class YamiboSearchPage(
    val forumId: Int?,
    val keyword: String,
    val pagination: YamiboSearchPagination,
    val scope: YamiboSearchScope,
    val threads: List<YamiboSearchThread>,
)

enum class YamiboSearchErrorCode {
    INVALID_KEYWORD, RATE_LIMITED, SEARCH_EXPIRED, INVALID_RESPONSE, NETWORK_ERROR, SERVER_ERROR,
}

class YamiboSearchException(
    val code: YamiboSearchErrorCode,
    message: String,
    val retryAfterMillis: Long? = null,
    cause: Throwable? = null,
) : Exception(message, cause)

data class ParseSearchPageContext(
    val forumId: Int?,
    val page: Int,
    val responseUrl: String,
    val scope: YamiboSearchScope,
    val keywordOverride: String? = null,
)

class YamiboSearchApi(private val client: YamiboClient) {
    suspend fun searchSiteThreads(input: SearchSiteThreadsInput): YamiboSearchPage =
        search(input.keyword, input.page, input.searchId, input.type, YamiboSearchScope.SITE, null, emptyList())

    suspend fun searchForumThreads(input: SearchForumThreadsInput): YamiboSearchPage =
        search(
            input.keyword,
            input.page,
            input.searchId,
            input.type,
            YamiboSearchScope.FORUM,
            input.forumId,
            input.includeForumIds,
        )

    private suspend fun search(
        rawKeyword: String,
        page: Int,
        searchId: Int?,
        type: YamiboThreadSearchType,
        scope: YamiboSearchScope,
        forumId: Int?,
        includeForumIds: List<Int>,
    ): YamiboSearchPage {
        val keyword = rawKeyword.trim()
        if (keyword.isEmpty()) throw YamiboSearchException(
            YamiboSearchErrorCode.INVALID_KEYWORD,
            "请输入搜索关键字"
        )
        if (type == YamiboThreadSearchType.USER_ID && keyword.toIntOrNull()?.takeIf { it > 0 } == null) {
            throw YamiboSearchException(
                YamiboSearchErrorCode.INVALID_KEYWORD,
                "请输入有效的用户 ID"
            )
        }
        require(page > 0) { "page must be a positive integer" }
        searchId?.let { require(it > 0) { "searchId must be a positive integer" } }
        forumId?.let { require(it > 0) { "forumId must be a positive integer" } }
        includeForumIds.forEach { require(it > 0) { "includeForumIds must contain only positive integers" } }

        var response = if (searchId != null) {
            requestCached(page, searchId)
        } else {
            request(
                buildThreadSearchQueryParameters(keyword, type, scope, forumId, includeForumIds),
            )
        }
        if (searchId == null && page > 1) {
            val created = parseSearchPage(
                response.html,
                ParseSearchPageContext(
                    forumId,
                    1,
                    response.url,
                    scope,
                    keyword.takeIf { type == YamiboThreadSearchType.USER_ID },
                )
            )
            val createdId = created.pagination.searchId ?: return created
            response = requestCached(page, createdId)
        }
        val result = parseSearchPage(
            response.html,
            ParseSearchPageContext(
                forumId,
                page,
                response.url,
                scope,
                keyword.takeIf { type == YamiboThreadSearchType.USER_ID },
            )
        )
        if (searchId != null && result.keyword != keyword) {
            throw YamiboSearchException(
                YamiboSearchErrorCode.SEARCH_EXPIRED,
                "搜索结果已过期，请重新搜索"
            )
        }
        return result
    }

    private suspend fun requestCached(page: Int, id: Int) = request(
        listOf(
            "ascdesc" to "desc", "mobile" to "2", "mod" to "forum", "orderby" to "dateline",
            "page" to page.toString(), "searchid" to id.toString(), "searchsubmit" to "yes",
        ),
    )

    private suspend fun request(queryParameters: List<Pair<String, String>>): YamiboPageResponse = try {
        client.requestPage("/search.php", queryParameters)
    } catch (error: YamiboApiException) {
        throw YamiboSearchException(
            error.code.toSearchCode(),
            error.message ?: "百合会请求失败",
            cause = error
        )
    }
}

internal fun buildThreadSearchParameters(
    query: String,
    type: YamiboThreadSearchType,
    scope: YamiboSearchScope,
    forumId: Int?,
): Map<String, String> = buildThreadSearchQueryParameters(query, type, scope, forumId).toMap()

internal fun buildThreadSearchQueryParameters(
    query: String,
    type: YamiboThreadSearchType,
    scope: YamiboSearchScope,
    forumId: Int?,
    includeForumIds: List<Int> = emptyList(),
): List<Pair<String, String>> = buildList {
    val targetForumIds = if (scope == YamiboSearchScope.FORUM && forumId != null) {
        (listOf(forumId) + includeForumIds).distinct()
    } else {
        emptyList()
    }
    add("mobile" to "2")
    when {
        targetForumIds.size > 1 -> {
            add("mod" to "forum")
            targetForumIds.forEach { id -> add("srchfid[]" to id.toString()) }
        }
        targetForumIds.size == 1 -> {
            add("mod" to "curforum")
            add("srhfid" to targetForumIds.single().toString())
        }
        else -> {
            add("mod" to "forum")
        }
    }
    when (type) {
        YamiboThreadSearchType.KEYWORD -> {
            add("srchtxt" to query)
            add("srchtype" to "fulltext")
        }
        YamiboThreadSearchType.TITLE -> {
            add("srchtxt" to query)
            add("srchtype" to "title")
        }
        YamiboThreadSearchType.USER_ID -> add("srchuid" to query)
    }
    add("searchsubmit" to "yes")
}

private val SEARCH_INPUT_PATTERN =
    Regex("""(<input(?=[^>]*\bname=["']srchtxt["'])[^>]*+>)""", RegexOption.IGNORE_CASE)
private val SEARCH_VALUE_PATTERN =
    Regex("""\bvalue=["']([^"']*)["']""", RegexOption.IGNORE_CASE)
private val SEARCH_TOTAL_PATTERN =
    Regex("""相关内容\s*([\d,]+)\s*个""", RegexOption.IGNORE_CASE)
private val SEARCH_EXPLICIT_PAGES_PATTERN =
    Regex("""title=["']共\s*(\d+)\s*页["']""", RegexOption.IGNORE_CASE)
private val SEARCH_THREAD_ID_PATTERN =
    Regex("""viewthread(?:&amp;|&)tid=(\d+)""", RegexOption.IGNORE_CASE)
private val SEARCH_UID_PATTERN =
    Regex("""space(?:&amp;|&)uid=(\d+)""", RegexOption.IGNORE_CASE)
private val SEARCH_AUTHOR_MMC_PATTERN =
    Regex("""<a[^>]*class=["']mmc["'][^>]*+>([\s\S]*?)</a>""", RegexOption.IGNORE_CASE)
private val SEARCH_AUTHOR_MUSER_PATTERN =
    Regex("""<div[^>]*class=["']muser["'][^>]*+>[\s\S]*?<h3[^>]*+>([\s\S]*?)</h3>""", RegexOption.IGNORE_CASE)
private val SEARCH_AVATAR_PATTERN =
    Regex("""<a[^>]*class=["']mimg["'][^>]*+>\s*<img[^>]*src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
private val SEARCH_MTIME_PATTERN =
    Regex("""<span[^>]*class=["']mtime["'][^>]*+>([\s\S]*?)</span>""", RegexOption.IGNORE_CASE)
private val SEARCH_TITLE_PATTERN =
    Regex("""<div[^>]*class=["'][^"']*\bthreadlist_tit\b[^"']*["'][^>]*+>([\s\S]*?)</div>""", RegexOption.IGNORE_CASE)
private val SEARCH_EXCERPT_PATTERN =
    Regex("""<div[^>]*class=["'][^"']*\bthreadlist_mes\b[^"']*["'][^>]*+>([\s\S]*?)</div>""", RegexOption.IGNORE_CASE)
private val SEARCH_FORUM_ID_PATTERN =
    Regex("""forumdisplay(?:&amp;|&)fid=(\d+)""", RegexOption.IGNORE_CASE)
private val SEARCH_FORUM_NAME_PATTERN =
    Regex("""<a[^>]*href=["'][^"']*forumdisplay(?:&amp;|&)fid=\d+[^"']*["'][^>]*+>([\s\S]*?)</a>""", RegexOption.IGNORE_CASE)
private val SEARCH_VIEWS_PATTERN =
    Regex("""class=["']dm-eye-fill["'][^>]*+></i>\s*([\d,]+)""", RegexOption.IGNORE_CASE)
private val SEARCH_REPLIES_PATTERN =
    Regex("""class=["']dm-chat-s-fill["'][^>]*+></i>\s*([\d,]+)""", RegexOption.IGNORE_CASE)
private val SEARCH_IMAGE_CONTAINER_PATTERN =
    Regex("""<div[^>]*class=["'][^"']*\bthreadlist_imgs\d*\b[^"']*["'][^>]*+>[\s\S]*?</div>""", RegexOption.IGNORE_CASE)
private val SEARCH_IMAGE_SRC_PATTERN =
    Regex("""<img[^>]*src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
private val SEARCH_ITEM_START_PATTERN =
    Regex("""<li\s+class=["']list["']\s*>""", RegexOption.IGNORE_CASE)
private val SEARCH_ID_PATTERN =
    Regex("""searchid=(\d+)""", RegexOption.IGNORE_CASE)
private val SEARCH_TIP_PATTERN =
    Regex("""<div[^>]*class=["']jump_c["'][^>]*+>([\s\S]*?)</div>""", RegexOption.IGNORE_CASE)
private val SEARCH_TIP_P_PATTERN =
    Regex("""<p[^>]*+>([\s\S]*?)</p>""", RegexOption.IGNORE_CASE)
private val SEARCH_BR_PATTERN = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
private val SEARCH_TAG_PATTERN = Regex("""<[^>]*+>""")
private val SEARCH_SPACE_BEFORE_LF_PATTERN = Regex("""(?<![ \t])[ \t]++\n""")
private val SEARCH_SPACE_AFTER_LF_PATTERN = Regex("""\n[ \t]++""")
private val SEARCH_ENTITY_PATTERN = Regex("""&(?:#(\d+)|#x([\da-f]+)|([a-z]+));""", RegexOption.IGNORE_CASE)
private val SEARCH_BASE_URI = URI("$YAMIBO_ORIGIN/")

fun parseSearchPage(html: String, context: ParseSearchPageContext): YamiboSearchPage {
    throwForSearchTip(html)
    val keyword = context.keywordOverride ?: run {
        val input = requiredSearchMatch(html, SEARCH_INPUT_PATTERN, "搜索框")
        searchText(requiredSearchMatch(input, SEARCH_VALUE_PATTERN, "搜索关键字"))
    }
    val total = searchCount(requiredSearchMatch(html, SEARCH_TOTAL_PATTERN, "结果总数"), "结果总数")
    val threads = parseSearchItems(html)
    if (total > 0 && threads.isEmpty()) searchInvalid("百合会搜索结果数量与主题列表不一致")
    val explicitPages = SEARCH_EXPLICIT_PAGES_PATTERN.find(html)?.groupValues?.get(1)
    val totalPages = explicitPages?.let { searchCount(it, "总页数") } ?: ceil(total / 20.0).toInt()
    return YamiboSearchPage(
        context.forumId,
        keyword,
        YamiboSearchPagination(
            context.page < totalPages,
            context.page,
            20,
            parseSearchId(html, context.responseUrl),
            totalPages,
            total
        ),
        context.scope,
        threads,
    )
}

private fun parseSearchThread(item: String): YamiboSearchThread {
    val id = positiveSearchCount(requiredSearchMatch(item, SEARCH_THREAD_ID_PATTERN, "tid"), "tid")
    val rawUid = SEARCH_UID_PATTERN.find(item)?.groupValues?.get(1)
    val uid = rawUid?.let { searchCount(it, "uid") }?.takeIf { it > 0 }
    val authorRaw = SEARCH_AUTHOR_MMC_PATTERN.find(item)?.groupValues?.get(1)
        ?: SEARCH_AUTHOR_MUSER_PATTERN.find(item)?.groupValues?.get(1)
        ?: searchInvalid("百合会搜索结果缺少有效的作者")
    val authorName = searchText(authorRaw)
    val avatar = SEARCH_AVATAR_PATTERN.find(item)?.groupValues?.get(1)
    val created = searchText(requiredSearchMatch(item, SEARCH_MTIME_PATTERN, "发布时间"))
    val subject = searchText(requiredSearchMatch(item, SEARCH_TITLE_PATTERN, "标题"))
    val excerptRaw = SEARCH_EXCERPT_PATTERN.find(item)?.groupValues?.get(1).orEmpty()
    val forumId = positiveSearchCount(requiredSearchMatch(item, SEARCH_FORUM_ID_PATTERN, "fid"), "fid")
    val forumName = searchText(requiredSearchMatch(item, SEARCH_FORUM_NAME_PATTERN, "板块名")).removePrefix("#")
    val views = searchCount(requiredSearchMatch(item, SEARCH_VIEWS_PATTERN, "浏览数"), "浏览数")
    val replies = searchCount(requiredSearchMatch(item, SEARCH_REPLIES_PATTERN, "回复数"), "回复数")
    val images = parseSearchImages(item)
    if (authorName.isEmpty() || created.isEmpty() || subject.isEmpty() || forumName.isEmpty()) {
        searchInvalid("百合会搜索结果包含空的必要文本字段")
    }
    return YamiboSearchThread(
        YamiboSearchAuthor(avatar?.let(::normalizeSearchUrl), uid, authorName),
        created,
        searchText(excerptRaw).ifEmpty { null },
        YamiboSearchForum(
            forumId,
            forumName,
            "$YAMIBO_ORIGIN/forum.php?mod=forumdisplay&fid=$forumId&mobile=2"
        ),
        id,
        images,
        replies,
        subject,
        views,
        "$YAMIBO_ORIGIN/forum.php?mod=viewthread&tid=$id&mobile=2",
    )
}

private fun parseSearchImages(item: String): List<String> {
    if (!item.contains("threadlist_imgs", ignoreCase = true)) return emptyList()
    val containerMatcher = SEARCH_IMAGE_CONTAINER_PATTERN.toPattern().matcher(item)
    if (!containerMatcher.find()) return emptyList()
    val imageMatcher = SEARCH_IMAGE_SRC_PATTERN.toPattern().matcher(item)
    val images = ArrayList<String>(4)
    do {
        imageMatcher.region(containerMatcher.start(), containerMatcher.end())
        while (imageMatcher.find()) {
            images.add(normalizeSearchUrl(imageMatcher.group(1)!!))
        }
    } while (containerMatcher.find())
    return images
}

private fun parseSearchItems(html: String): List<YamiboSearchThread> {
    val matcher = SEARCH_ITEM_START_PATTERN.toPattern().matcher(html)
    if (!matcher.find()) return emptyList()
    val results = ArrayList<YamiboSearchThread>(20)
    var previousStart = matcher.start()
    while (matcher.find()) {
        val nextStart = matcher.start()
        results.add(parseSearchThread(html.substring(previousStart, nextStart)))
        previousStart = nextStart
    }
    var end = html.length
    val pgIndex = html.indexOf("<div class=\"pg\">", previousStart)
    if (pgIndex in 0 until end) end = pgIndex
    val maskIndex = html.indexOf("<div id=\"mask\"", previousStart)
    if (maskIndex in 0 until end) end = maskIndex
    results.add(parseSearchThread(html.substring(previousStart, end)))
    return results
}

private fun parseSearchId(html: String, responseUrl: String): Int? {
    val raw = runCatching {
        URI(responseUrl).rawQuery.orEmpty().split('&').firstNotNullOfOrNull { pair ->
            val parts = pair.split('=', limit = 2)
            if (parts.firstOrNull() == "searchid") decodeSearchQuery(parts.getOrElse(1) { "" }) else null
        }
    }.getOrElse { searchInvalid("百合会搜索返回了无效的页面地址") }
        ?: SEARCH_ID_PATTERN.find(html)?.groupValues?.get(1)
        ?: return null
    return positiveSearchCount(raw, "searchid")
}

@Suppress("DEPRECATION")
private fun decodeSearchQuery(value: String): String = URLDecoder.decode(value, StandardCharsets.UTF_8.name())

private fun throwForSearchTip(html: String) {
    if (!html.contains("jump_c", ignoreCase = true)) return
    val tip = SEARCH_TIP_PATTERN.find(html)?.groupValues?.get(1) ?: return
    val message = searchText(SEARCH_TIP_P_PATTERN.find(tip)?.groupValues?.get(1) ?: tip)
    when {
        "10 秒内只能进行一次搜索" in message -> throw YamiboSearchException(
            YamiboSearchErrorCode.RATE_LIMITED,
            message,
            10_000
        )

        "搜索指定的主题不存在" in message || "搜索结果已过期" in message -> throw YamiboSearchException(
            YamiboSearchErrorCode.SEARCH_EXPIRED,
            message
        )

        else -> throw YamiboSearchException(
            YamiboSearchErrorCode.SERVER_ERROR,
            message.ifEmpty { "百合会搜索服务返回了错误" })
    }
}

private fun requiredSearchMatch(value: String, regex: Regex, field: String): String =
    regex.find(value)?.groupValues?.getOrNull(1)?.takeIf(String::isNotEmpty)
        ?: searchInvalid("百合会搜索结果缺少有效的 $field")

private fun searchText(value: String): String {
    var text = value
    if ('<' in text) {
        text = SEARCH_BR_PATTERN.replace(text, "\n")
        text = SEARCH_TAG_PATTERN.replace(text, "")
    }
    if ('\r' in text) text = text.replace("\r", "")
    text = decodeSearchEntities(text)
    if ('\n' in text) {
        text = SEARCH_SPACE_BEFORE_LF_PATTERN.replace(text, "\n")
        text = SEARCH_SPACE_AFTER_LF_PATTERN.replace(text, "\n")
    }
    return text.trim()
}

private fun decodeSearchEntities(value: String): String {
    if ('&' !in value) return value
    return SEARCH_ENTITY_PATTERN.replace(value) { match ->
        val decimal = match.groupValues[1]
        val hex = match.groupValues[2]
        if (decimal.isNotEmpty() || hex.isNotEmpty()) {
            runCatching {
                (if (decimal.isNotEmpty()) decimal.toInt() else hex.toInt(16)).let(
                    Character::toChars
                ).concatToString()
            }.getOrDefault(match.value)
        } else {
            when (match.groupValues[3].lowercase()) {
                "amp" -> "&"
                "apos" -> "'"
                "gt" -> ">"
                "lt" -> "<"
                "nbsp" -> "\u00a0"
                "quot" -> "\""
                else -> match.value
            }
        }
    }
}

private fun normalizeSearchUrl(raw: String): String {
    val value = decodeSearchEntities(raw.trim())
    if (value.startsWith("//")) return "https:$value"
    return SEARCH_BASE_URI.resolve(value).toString()
}

private fun searchCount(raw: String, field: String): Int =
    (if (',' in raw) raw.replace(",", "") else raw).toIntOrNull()?.takeIf { it >= 0 }
        ?: searchInvalid("百合会搜索结果包含无效的 $field")

private fun positiveSearchCount(raw: String, field: String) =
    searchCount(raw, field).takeIf { it > 0 }
        ?: searchInvalid("百合会搜索结果包含无效的 $field")

private fun searchInvalid(message: String): Nothing =
    throw YamiboSearchException(YamiboSearchErrorCode.INVALID_RESPONSE, message)

private fun YamiboApiErrorCode.toSearchCode() = when (this) {
    YamiboApiErrorCode.INVALID_RESPONSE -> YamiboSearchErrorCode.INVALID_RESPONSE
    YamiboApiErrorCode.NETWORK_ERROR -> YamiboSearchErrorCode.NETWORK_ERROR
    YamiboApiErrorCode.SERVER_ERROR -> YamiboSearchErrorCode.SERVER_ERROR
}
