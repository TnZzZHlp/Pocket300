package com.yamibo.pocket300.api

import androidx.compose.runtime.Immutable
import com.yamibo.pocket300.html.decodeHtmlEntities
import com.yamibo.pocket300.html.matchesAt
import com.yamibo.pocket300.html.readEntity
import com.yamibo.pocket300.html.skipHtmlSpace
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

@Immutable
data class YamiboSearchAuthor(val avatarUrl: String?, val id: Int?, val name: String)

@Immutable
data class YamiboSearchForum(val id: Int, val name: String, val webUrl: String)

@Immutable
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

@Immutable
data class YamiboSearchPagination(
    val hasNextPage: Boolean,
    val page: Int,
    val pageSize: Int,
    val searchId: Int?,
    val totalPages: Int,
    val totalThreads: Int,
)

@Immutable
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

private val SEARCH_TIP_PATTERN =
    Regex("""<div[^>]*class=["']jump_c["'][^>]*+>([\s\S]*?)</div>""", RegexOption.IGNORE_CASE)
private val SEARCH_TIP_P_PATTERN =
    Regex("""<p[^>]*+>([\s\S]*?)</p>""", RegexOption.IGNORE_CASE)
private val SEARCH_BASE_URI = URI("$YAMIBO_ORIGIN/")

fun parseSearchPage(html: String, context: ParseSearchPageContext): YamiboSearchPage {
    val scanner = SearchResultScanner(html)
    if (scanner.hasTip) throwForSearchTip(html)
    val keyword = context.keywordOverride ?: scanner.keyword()
    val total = scanner.total()
    val threads = scanner.threads()
    if (total > 0 && threads.isEmpty()) searchInvalid("百合会搜索结果数量与主题列表不一致")
    val explicitPages = scanner.pageCount
    val totalPages = explicitPages?.let { searchCount(it, "总页数") } ?: ceil(total / 20.0).toInt()
    return YamiboSearchPage(
        context.forumId,
        keyword,
        YamiboSearchPagination(
            context.page < totalPages,
            context.page,
            20,
            parseSearchId(scanner.searchId, context.responseUrl),
            totalPages,
            total
        ),
        context.scope,
        threads,
    )
}

private fun parseSearchId(fallback: String?, responseUrl: String): Int? {
    val raw = runCatching {
        val query = URI(responseUrl).rawQuery.orEmpty()
        var start = 0
        while (start < query.length) {
            val end = query.indexOf('&', start).let { if (it < 0) query.length else it }
            if (query.startsWith("searchid=", start)) {
                return@runCatching decodeSearchQuery(query.substring(start + 9, end))
            }
            if (end == start + 8 && query.startsWith("searchid", start)) return@runCatching ""
            start = end + 1
        }
        null
    }.getOrElse { searchInvalid("百合会搜索返回了无效的页面地址") } ?: fallback ?: return null
    return positiveSearchCount(raw, "searchid")
}

@Suppress("DEPRECATION")
private fun decodeSearchQuery(value: String): String = URLDecoder.decode(value, StandardCharsets.UTF_8.name())

private fun throwForSearchTip(html: String) {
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

internal fun searchText(value: String, start: Int = 0, end: Int = value.length): String {
    var i = start
    var run = start
    var output: CharArray? = null
    var size = 0
    while (i < end) {
        when (value[i]) {
            '\r', '\n' -> return complexSearchText(value, start, end)
            '<' -> {
                val close = value.indexOf('>', i + 1)
                if (close !in i until end || value.matchesAt(i, "<br")) return complexSearchText(value, start, end)
                val buffer = output ?: CharArray(end - start).also { output = it }
                value.toCharArray(buffer, size, run, i)
                size += i - run
                i = close + 1
            }
            '&' -> {
                val entity = readEntity(value, i + 1, end, post = false)
                if (entity.code < 0 || entity.code == '\n'.code) return complexSearchText(value, start, end)
                val buffer = output ?: CharArray(end - start).also { output = it }
                value.toCharArray(buffer, size, run, i)
                size += i - run
                size += Character.toChars(entity.code, buffer, size)
                i = entity.end
            }
            else -> {
                i++
                continue
            }
        }
        run = i
    }
    if (output == null) return value.substring(start, end).trim()
    value.toCharArray(output, size, run, end)
    return output.concatToString(0, size + (end - run)).trim()
}

private fun complexSearchText(value: String, start: Int, end: Int): String {
    var open = value.indexOf('<', start)
    var cursor = start
    var output: StringBuilder? = null
    while (open in start until end) {
        val close = value.indexOf('>', open + 1)
        if (close !in open until end) break
        val builder = output ?: StringBuilder(end - start).also { output = it }
        builder.append(value, cursor, open)
        if (value.matchesAt(open, "<br")) {
            val suffix = value.skipHtmlSpace(open + 3)
            if (suffix == close || suffix == close - 1 && value[suffix] == '/') builder.append('\n')
        }
        cursor = close + 1
        open = value.indexOf('<', cursor)
    }
    val stripped = output?.append(value, cursor, end)?.toString() ?: value.substring(start, end)
    val text = decodeHtmlEntities(if ('\r' in stripped) stripped.replace("\r", "") else stripped, post = false)
    var line = text.indexOf('\n')
    if (line < 0) return text.trim()
    val result = StringBuilder(text.length)
    cursor = 0
    while (line >= 0) {
        var end = line
        while (end > cursor && (text[end - 1] == ' ' || text[end - 1] == '\t')) end--
        result.append(text, cursor, end).append('\n')
        cursor = line + 1
        while (cursor < text.length && (text[cursor] == ' ' || text[cursor] == '\t')) cursor++
        line = text.indexOf('\n', cursor)
    }
    return result.append(text, cursor, text.length).toString().trim()
}

private val searchUrlChars = BooleanArray(128) {
    val c = it.toChar()
    c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c in "/-_.?&="
}

private fun String.isSearchPath(decoded: Boolean): Boolean =
    startsWith('/') && !startsWith("//") && all {
        it.code < searchUrlChars.size && searchUrlChars[it.code] && (decoded || it != '&')
    }

internal fun normalizeSearchUrl(raw: String): String {
    if (raw.isSearchPath(decoded = false)) return "$YAMIBO_ORIGIN$raw"
    val value = decodeHtmlEntities(raw.trim(), post = false)
    if (value.startsWith("//")) return "https:$value"
    if (value.isSearchPath(decoded = true)) return "$YAMIBO_ORIGIN$value"
    return SEARCH_BASE_URI.resolve(value).toString()
}

internal fun searchCount(raw: String, field: String): Int =
    (if (',' in raw) raw.replace(",", "") else raw).toIntOrNull()?.takeIf { it >= 0 }
        ?: searchInvalid("百合会搜索结果包含无效的 $field")

private fun positiveSearchCount(raw: String, field: String) =
    searchCount(raw, field).takeIf { it > 0 }
        ?: searchInvalid("百合会搜索结果包含无效的 $field")

internal fun searchInvalid(message: String): Nothing =
    throw YamiboSearchException(YamiboSearchErrorCode.INVALID_RESPONSE, message)

private fun YamiboApiErrorCode.toSearchCode() = when (this) {
    YamiboApiErrorCode.INVALID_RESPONSE -> YamiboSearchErrorCode.INVALID_RESPONSE
    YamiboApiErrorCode.NETWORK_ERROR -> YamiboSearchErrorCode.NETWORK_ERROR
    YamiboApiErrorCode.SERVER_ERROR -> YamiboSearchErrorCode.SERVER_ERROR
}
