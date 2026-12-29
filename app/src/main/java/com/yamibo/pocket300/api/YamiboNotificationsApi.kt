package com.yamibo.pocket300.api

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

enum class YamiboNotificationCategory {
    ALL,
    POST,
    SYSTEM,
}

@Immutable
data class YamiboNotificationTarget(
    val threadId: Int,
    val postId: Int? = null,
)

@Immutable
data class YamiboNotification(
    val id: Int,
    val type: String,
    val isUnread: Boolean,
    val author: YamiboPostAuthor?,
    val message: String,
    val datelineText: String,
    val target: YamiboNotificationTarget?,
)

@Immutable
data class YamiboNotificationsPage(
    val items: List<YamiboNotification>,
    val page: Int,
    val hasNextPage: Boolean,
    internal val ownerUid: Int? = null,
)

class YamiboNotificationsApi(private val client: YamiboClient) {
    private sealed interface MobileNotificationsFetch {
        data class Ready(val page: YamiboNotificationsPage, val acceptedVersion: Long) : MobileNotificationsFetch
        data class FallbackToHtml(val ownerUid: Int?) : MobileNotificationsFetch
    }

    suspend fun getNotifications(
        page: Int = 1,
        category: YamiboNotificationCategory = YamiboNotificationCategory.ALL,
    ): YamiboNotificationsPage {
        require(page >= 1) { "Page must be at least 1" }
        val operationAuthVersion = client.authVersion
        val initialCookieScope = withContext(Dispatchers.IO) { client.readCookieScopeKey() }
        val apiFetch = try {
            fetchViaMobileApi(page = page, category = category)
        } catch (error: CancellationException) {
            throw error
        } catch (error: YamiboApiException) {
            if (error.serverCode in LOGIN_REQUIRED_CODES || error.serverCode == AUTH_CHANGED_CODE) throw error
            MobileNotificationsFetch.FallbackToHtml(ownerUid = null)
        } catch (_: Exception) {
            MobileNotificationsFetch.FallbackToHtml(ownerUid = null)
        }
        val (result, clearAuthVersion, allowColdStartContinuation, canClearUnread) = when (apiFetch) {
            is MobileNotificationsFetch.Ready -> {
                if (
                    !client.isAuthVersionValid(operationAuthVersion, allowColdStartContinuation = true) ||
                    !client.isAuthVersionValid(apiFetch.acceptedVersion)
                ) {
                    throw YamiboApiException(
                        YamiboApiErrorCode.SERVER_ERROR,
                        "登录状态已变化，请重试",
                        serverCode = AUTH_CHANGED_CODE,
                    )
                }
                Quadruple(apiFetch.page, operationAuthVersion, true, apiFetch.page.ownerUid != null)
            }
            is MobileNotificationsFetch.FallbackToHtml -> {
                val expectedOwnerUid = apiFetch.ownerUid ?: client.getCurrentCachedSession()?.uid
                if (
                    expectedOwnerUid == null ||
                    !client.isUidCompatibleWithAuthVersion(operationAuthVersion, expectedOwnerUid)
                ) {
                    throw YamiboApiException(
                        YamiboApiErrorCode.SERVER_ERROR,
                        "登录状态已变化，请重试",
                        serverCode = AUTH_CHANGED_CODE,
                    )
                }
                val htmlPage = fetchViaHtmlPage(
                    page = page,
                    category = category,
                    expectedUid = expectedOwnerUid,
                    expectedCookieScope = initialCookieScope,
                )
                val currentCookieScope = withContext(Dispatchers.IO) { client.readCookieScopeKey() }
                val confirmedUidAfter = client.getCurrentCachedSession()?.uid
                val cookieChanged = initialCookieScope != GUEST_AUTH_SCOPE_KEY &&
                    currentCookieScope != initialCookieScope
                if (
                    cookieChanged ||
                    !client.isUidCompatibleWithAuthVersion(operationAuthVersion, expectedOwnerUid) ||
                    (confirmedUidAfter != null && confirmedUidAfter != expectedOwnerUid)
                ) {
                    throw YamiboApiException(
                        YamiboApiErrorCode.SERVER_ERROR,
                        "登录状态已变化，请重试",
                        serverCode = AUTH_CHANGED_CODE,
                    )
                }
                Quadruple(htmlPage.copy(ownerUid = expectedOwnerUid), operationAuthVersion, true, true)
            }
        }
        if (page == 1 && category == YamiboNotificationCategory.ALL && canClearUnread) {
            client.clearUnreadPromptCount(
                expectedAuthVersion = clearAuthVersion,
                allowColdStartContinuation = allowColdStartContinuation,
                expectedUid = result.ownerUid,
            )
        }
        return result
    }

    private suspend fun fetchViaMobileApi(
        page: Int,
        category: YamiboNotificationCategory,
    ): MobileNotificationsFetch {
        val metaSnapshot = client.captureMobileApiMetaSnapshot()
        val params = buildMap {
            put("module", "mynotelist")
            put("page", page.toString())
            when (category) {
                YamiboNotificationCategory.ALL -> Unit
                YamiboNotificationCategory.POST -> put("view", "mypost")
                YamiboNotificationCategory.SYSTEM -> put("view", "system")
            }
        }
        val response = client.requestMobileApi(params, applyAuthMetadata = false)
        val rawUid = response.variables?.memberUidOrNull()
        if (rawUid == 0) {
            client.commitMobileApiMetadata(response, metaSnapshot)
        }
        val serverMessage = response.message
        if (serverMessage != null && serverMessage.code in LOGIN_REQUIRED_CODES) {
            throw YamiboApiException(
                YamiboApiErrorCode.SERVER_ERROR,
                serverMessage.message.ifBlank { "请先登录百合会后查看站内提醒" },
                serverCode = serverMessage.code,
            )
        }
        val fallbackOwnerUid = rawUid?.takeIf { it > 0 }
        if (response.error != null) {
            if (!client.isAuthVersionValid(metaSnapshot.authVersion, allowColdStartContinuation = true)) {
                throw YamiboApiException(
                    YamiboApiErrorCode.SERVER_ERROR,
                    "登录状态已变化，请重试",
                    serverCode = AUTH_CHANGED_CODE,
                )
            }
            return MobileNotificationsFetch.FallbackToHtml(ownerUid = fallbackOwnerUid)
        }
        val variables = response.variables ?: return MobileNotificationsFetch.FallbackToHtml(ownerUid = fallbackOwnerUid)
        val rawList = variables.opt("list")
        val rawEntryCount = when (rawList) {
            is JSONArray -> rawList.length()
            is JSONObject -> rawList.length()
            else -> return MobileNotificationsFetch.FallbackToHtml(ownerUid = fallbackOwnerUid)
        }
        val parsed = withContext(Dispatchers.Default) {
            val all = parseMobileNotificationsPage(variables, page)
            when {
                all.items.size < rawEntryCount -> null
                category == YamiboNotificationCategory.ALL -> all
                else -> all.copy(items = all.items.filter { matchesNotificationCategory(it.type, category) })
            }
        } ?: return MobileNotificationsFetch.FallbackToHtml(ownerUid = fallbackOwnerUid)
        val ownerUid = rawUid?.takeIf { it > 0 }
            ?: throw YamiboApiException(
                YamiboApiErrorCode.SERVER_ERROR,
                "登录状态已变化，请重试",
                serverCode = AUTH_CHANGED_CODE,
            )
        val acceptedVersion = withContext(Dispatchers.IO) {
            client.commitMobileApiMetadata(response, metaSnapshot)
        } ?: throw YamiboApiException(
            YamiboApiErrorCode.SERVER_ERROR,
            "登录状态已变化，请重试",
            serverCode = AUTH_CHANGED_CODE,
        )
        return MobileNotificationsFetch.Ready(
            page = parsed.copy(ownerUid = ownerUid),
            acceptedVersion = acceptedVersion,
        )
    }

    private suspend fun fetchViaHtmlPage(
        page: Int,
        category: YamiboNotificationCategory,
        expectedUid: Int,
        expectedCookieScope: String,
    ): YamiboNotificationsPage {
        val params = buildMap {
            put("mod", "space")
            put("do", "notice")
            put("page", page.toString())
            when (category) {
                YamiboNotificationCategory.ALL -> Unit
                YamiboNotificationCategory.POST -> put("view", "mypost")
                YamiboNotificationCategory.SYSTEM -> put("view", "system")
            }
        }
        val response = client.requestPage(
            path = "/home.php",
            parameters = params,
            expectedUid = expectedUid,
            expectedCookieScope = expectedCookieScope,
            requireConfirmedSession = false,
        )
        return withContext(Dispatchers.Default) {
            if (isNotificationLoginPage(response.html, response.url)) {
                throw YamiboApiException(
                    YamiboApiErrorCode.SERVER_ERROR,
                    "请先登录百合会后查看站内提醒",
                    serverCode = "to_login",
                )
            }
            for (rawUidToken in extractScriptDiscuzUidValues(response.html)) {
                val htmlDiscuzUid = rawUidToken.toIntOrNull()
                if (htmlDiscuzUid == null || htmlDiscuzUid != expectedUid) {
                    throw YamiboApiException(
                        YamiboApiErrorCode.SERVER_ERROR,
                        "登录状态已变化，请重试",
                        serverCode = AUTH_CHANGED_CODE,
                    )
                }
            }
            if (!isValidNotificationHtmlPage(response.html)) {
                throw YamiboApiException(
                    YamiboApiErrorCode.INVALID_RESPONSE,
                    "无法识别站内提醒页面内容",
                )
            }
            parseHtmlNotificationsPage(response.html, page, category)
        }
    }

    private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

    private companion object {
        const val AUTH_CHANGED_CODE = "auth_changed"
        val LOGIN_REQUIRED_CODES = setOf("to_login", "not_loggedin", "no_privilege")
    }
}

internal fun parseMobileNotificationsPage(
    variables: JSONObject,
    page: Int,
    category: YamiboNotificationCategory = YamiboNotificationCategory.ALL,
): YamiboNotificationsPage {
    val rawList = variables.opt("list")
    val entries = when (rawList) {
        is JSONArray -> (0 until rawList.length()).mapNotNull { rawList.optJSONObject(it) }
        is JSONObject -> buildList {
            val keys = rawList.keys()
            while (keys.hasNext()) {
                rawList.optJSONObject(keys.next())?.let(::add)
            }
        }
        else -> emptyList()
    }
    val allItems = entries.mapNotNull(::parseMobileNotificationItem)
    val filtered = if (category == YamiboNotificationCategory.ALL) allItems
    else allItems.filter { matchesNotificationCategory(it.type, category) }
    val perPage = variables.opt("perpage")?.toString()?.toIntOrNull()?.takeIf { it > 0 } ?: 20
    val count = variables.opt("count")?.toString()?.toIntOrNull()?.takeIf { it >= 0 }
    val hasNextPage = when {
        count != null -> page * perPage < count
        else -> entries.size >= perPage
    }
    return YamiboNotificationsPage(
        items = filtered,
        page = page,
        hasNextPage = hasNextPage,
    )
}

private fun parseMobileNotificationItem(entry: JSONObject): YamiboNotification? {
    val id = entry.opt("id")?.toString()?.trim()?.toIntOrNull() ?: return null
    val rawNote = entry.stringOrNull("note") ?: return null
    val message = cleanNotificationHtml(rawNote)
    if (message.isBlank()) return null

    val type = entry.optString("type", "").trim().lowercase(Locale.US)
    val isUnread = entry.opt("new")?.toString()?.trim() == "1"
    val authorId = entry.opt("authorid")?.toString()?.trim()?.toIntOrNull()?.takeIf { it > 0 }
    val authorName = entry.optString("author", "").trim()
    val author = if (authorName.isNotEmpty() || authorId != null) {
        YamiboPostAuthor(
            avatarUrl = authorId?.let { yamiboAvatarUrl(it) },
            id = authorId,
            name = authorName.ifEmpty { "UID $authorId" },
        )
    } else {
        null
    }
    val datelineText = formatNotificationDateline(entry.opt("dateline")?.toString())
    val target = extractNotificationTarget(
        html = rawNote,
        fromId = entry.opt("from_id")?.toString()?.trim()?.toIntOrNull(),
        fromIdType = entry.optString("from_idtype", "").trim().lowercase(Locale.US),
    )
    return YamiboNotification(
        id = id,
        type = type,
        isUnread = isUnread,
        author = author,
        message = message,
        datelineText = datelineText,
        target = target,
    )
}

internal fun parseHtmlNotificationsPage(
    html: String,
    page: Int,
    category: YamiboNotificationCategory = YamiboNotificationCategory.ALL,
): YamiboNotificationsPage {
    val items = findHtmlElements(html, "dl").mapNotNull { element ->
        val dlAttrs = parseHtmlAttributes(element.rawAttributes)
        val rawNoticeId = dlAttrs["notice"] ?: return@mapNotNull null
        val id = rawNoticeId.trim().toIntOrNull() ?: return@mapNotNull null
        val visibleBlock = stripNonVisibleHtmlRegions(element.innerHtml)
        val rawNoteHtml = findNtcBodyHtml(visibleBlock) ?: return@mapNotNull null
        val visibleNoteHtml = stripNonVisibleHtmlRegions(rawNoteHtml)
        val message = cleanNotificationHtml(visibleNoteHtml)
        if (message.isBlank()) return@mapNotNull null
        val isUnread = unreadMarkerPattern.containsMatchIn(visibleBlock)
        val authorId = authorUidPattern.find(visibleBlock)?.let { uidMatch ->
            uidMatch.groupValues[1].ifEmpty { uidMatch.groupValues[2] }.toIntOrNull()
        }?.takeIf { it > 0 }
        val authorName = authorNamePattern.find(visibleBlock)?.groupValues?.get(1)?.let(::cleanNotificationHtml)
        val author = if (!authorName.isNullOrBlank() || authorId != null) {
            YamiboPostAuthor(
                avatarUrl = authorId?.let { yamiboAvatarUrl(it) },
                id = authorId,
                name = authorName.orEmpty().ifBlank { "UID $authorId" },
            )
        } else {
            null
        }
        val datelineText = noticeDatePattern.find(visibleBlock)?.groupValues?.get(1)?.let(::cleanNotificationHtml).orEmpty()
        val target = extractNotificationTarget(visibleNoteHtml, fromId = null, fromIdType = "")
        val inferredType = when (category) {
            YamiboNotificationCategory.POST -> "post"
            YamiboNotificationCategory.SYSTEM -> "system"
            YamiboNotificationCategory.ALL -> if (target != null) "post" else "system"
        }
        YamiboNotification(
            id = id,
            type = inferredType,
            isUnread = isUnread,
            author = author,
            message = message,
            datelineText = datelineText,
            target = target,
        )
    }.filter { matchesNotificationCategory(it.type, category) }.toList()

    val visibleHtml = stripNonVisibleHtmlRegions(html)
    val pagerBlock = pagerContainerPattern.find(visibleHtml)?.value.orEmpty()
    val hasNextPage = pagerBlock.contains("class=\"nxt\"")
    return YamiboNotificationsPage(
        items = items,
        page = page,
        hasNextPage = hasNextPage,
    )
}

internal fun matchesNotificationCategory(
    type: String,
    category: YamiboNotificationCategory,
): Boolean = when (category) {
    YamiboNotificationCategory.ALL -> true
    YamiboNotificationCategory.POST -> type in POST_NOTIFICATION_TYPES || type.isEmpty()
    YamiboNotificationCategory.SYSTEM -> type !in POST_NOTIFICATION_TYPES && type.isNotEmpty()
}

internal fun extractNotificationTarget(
    html: String,
    fromId: Int?,
    fromIdType: String,
): YamiboNotificationTarget? {
    val visibleHtml = stripNonVisibleHtmlRegions(html)
    for (rawAttrs in findOpenTagAttributes(visibleHtml, "a")) {
        val href = parseHtmlAttributes(rawAttrs)["href"]?.replace("&amp;", "&") ?: continue
        parseNotificationTargetUrl(href)?.let { return it }
    }
    if (fromId != null && fromId > 0 && fromIdType in setOf("thread", "tid")) {
        return YamiboNotificationTarget(threadId = fromId, postId = null)
    }
    return null
}

private fun parseNotificationTargetUrl(url: String): YamiboNotificationTarget? {
    findPostPattern.find(url)?.let { match ->
        val tid = match.groupValues[1].toIntOrNull()
        val pid = match.groupValues[2].toIntOrNull()
        if (tid != null && tid > 0) return YamiboNotificationTarget(threadId = tid, postId = pid)
    }
    findPostReversedPattern.find(url)?.let { match ->
        val pid = match.groupValues[1].toIntOrNull()
        val tid = match.groupValues[2].toIntOrNull()
        if (tid != null && tid > 0) return YamiboNotificationTarget(threadId = tid, postId = pid)
    }
    viewThreadPattern.find(url)?.let { match ->
        val tid = match.groupValues[1].toIntOrNull()
        val anchorPid = postAnchorPattern.find(url)?.groupValues?.get(1)?.toIntOrNull()
        if (tid != null && tid > 0) return YamiboNotificationTarget(threadId = tid, postId = anchorPid)
    }
    staticThreadPattern.find(url)?.let { match ->
        val tid = match.groupValues[1].toIntOrNull()
        val anchorPid = postAnchorPattern.find(url)?.groupValues?.get(1)?.toIntOrNull()
        if (tid != null && tid > 0) return YamiboNotificationTarget(threadId = tid, postId = anchorPid)
    }
    return null
}

private fun formatNotificationDateline(raw: String?): String {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isEmpty()) return ""
    val epochSeconds = trimmed.toLongOrNull()
    if (epochSeconds != null && epochSeconds > 0L) {
        val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        return formatter.format(Date(epochSeconds * 1000L))
    }
    return cleanNotificationHtml(trimmed)
}

private fun cleanNotificationHtml(raw: String): String = stripHtmlTagsQuoteAware(stripNonVisibleHtmlRegions(raw))
    .replace("&nbsp;", " ")
    .replace("&amp;", "&")
    .replace("&lt;", "<")
    .replace("&gt;", ">")
    .replace("&quot;", "\"")
    .replace("&#39;", "'")
    .replace(Regex("[ \\t\\r]+"), " ")
    .replace(Regex("\\n\\s*\\n+"), "\n")
    .trim()

private fun stripHtmlTagsQuoteAware(html: String): String {
    if (!html.contains('<')) return html
    val out = StringBuilder(html.length)
    var i = 0
    while (i < html.length) {
        if (html[i] != '<') {
            out.append(html[i])
            i++
            continue
        }
        if (html.startsWith("<!--", i)) {
            val endComment = html.indexOf("-->", i + 4)
            i = if (endComment >= 0) endComment + 3 else html.length
            continue
        }
        val next = html.getOrNull(i + 1)
        if (next != null && (next.isLetter() || next == '/' || next == '!')) {
            val closeIdx = findTagCloseIndex(html, i + 1)
            if (closeIdx < 0) break
            if (next.isLetter()) {
                val nameEnd = readHtmlTagNameEnd(html, i + 1)
                if (html.substring(i + 1, nameEnd).equals("br", ignoreCase = true)) {
                    out.append('\n')
                }
            }
            i = closeIdx + 1
            continue
        }
        out.append(html[i])
        i++
    }
    return out.toString()
}

private fun stripNonVisibleHtmlRegions(html: String): String {
    if (!html.contains('<')) return html
    val out = StringBuilder(html.length)
    var i = 0
    while (i < html.length) {
        if (html[i] != '<') {
            out.append(html[i])
            i++
            continue
        }
        if (html.startsWith("<!--", i)) {
            val endComment = html.indexOf("-->", i + 4)
            i = if (endComment >= 0) endComment + 3 else html.length
            continue
        }
        val firstNameChar = html.getOrNull(i + 1)
        if (firstNameChar != null && firstNameChar.isLetter()) {
            val nameEnd = readHtmlTagNameEnd(html, i + 1)
            val parsedName = html.substring(i + 1, nameEnd)
            val closeIdx = findTagCloseIndex(html, nameEnd)
            if (closeIdx < 0) break
            if (parsedName.equals("template", ignoreCase = true)) {
                i = skipNestedTemplateRegion(html, closeIdx + 1)
                continue
            }
            if (parsedName.lowercase(Locale.US) in HTML_RAW_OR_RCDATA_TAGS) {
                val closeRange = findClosingTagRange(html, parsedName, closeIdx + 1)
                i = closeRange?.second ?: html.length
                continue
            }
            out.append(html, i, closeIdx + 1)
            i = closeIdx + 1
            continue
        }
        out.append(html[i])
        i++
    }
    return out.toString()
}

private fun isNotificationLoginPage(html: String, url: String): Boolean =
    url.contains("mod=logging", ignoreCase = true) ||
        html.contains("name=\"login\"", ignoreCase = true) ||
        html.contains("id=\"loginform", ignoreCase = true)

internal fun isValidNotificationHtmlPage(html: String): Boolean {
    val rawNoticeCount = findOpenTagAttributes(html, "dl").count { rawAttributes ->
        "notice" in parseHtmlAttributes(rawAttributes)
    }
    if (rawNoticeCount > 0) {
        val parsedCount = parseHtmlNotificationsPage(
            html = html,
            page = 1,
            category = YamiboNotificationCategory.ALL,
        ).items.size
        return parsedCount == rawNoticeCount
    }
    return findHtmlElements(html, "div").any { element ->
        val classes = splitHtmlClassTokens(parseHtmlAttributes(element.rawAttributes)["class"])
        "emp" in classes && cleanNotificationHtml(element.innerHtml) == "暂时没有新提醒"
    }
}

internal fun extractScriptDiscuzUidValues(html: String): List<String> {
    val values = mutableListOf<String>()
    for (scriptElement in findHtmlElements(html, "script")) {
        val script = scriptElement.innerHtml
        val length = script.length
        var i = 0
        var canStartRegex = true
        // 0 = statement block, 1 = object literal, 2 = function/class expression body
        var nextBraceKind = 0
        var pendingControlHeader = false
        var pendingAsyncExpr = false
        var pendingFunctionExprHeader = false
        var afterDot = false
        var bracketDepth = 0
        // 0 = normal paren, 1 = control statement paren, 2 = function expression param paren
        val parenStack = ArrayDeque<Int>()
        val braceStack = ArrayDeque<Int>()
        val ternaryStack = ArrayDeque<Triple<Int, Int, Int>>()
        fun skipWsAndComments(start: Int): Int {
            var pos = start
            while (pos < length) {
                val ch = script[pos]
                when {
                    ch.isWhitespace() -> pos++
                    ch == '/' && pos + 1 < length && script[pos + 1] == '/' -> {
                        pos += 2
                        while (pos < length && !script[pos].isJsLineTerminator()) pos++
                    }
                    ch == '/' && pos + 1 < length && script[pos + 1] == '*' -> {
                        pos += 2
                        while (pos + 1 < length && !(script[pos] == '*' && script[pos + 1] == '/')) pos++
                        pos = if (pos + 1 < length) pos + 2 else length
                    }
                    else -> break
                }
            }
            return pos
        }
        fun skipQuoted(start: Int, quote: Char): Int {
            var pos = start + 1
            while (pos < length) {
                val ch = script[pos]
                if (ch == '\\' && pos + 1 < length) {
                    pos += 2
                } else if (ch == quote) {
                    return pos + 1
                } else {
                    pos++
                }
            }
            return length
        }
        fun skipRegexLiteral(start: Int): Int {
            var pos = start + 1
            var inCharClass = false
            while (pos < length) {
                val ch = script[pos]
                when {
                    ch == '\\' && pos + 1 < length -> pos += 2
                    ch == '[' && !inCharClass -> {
                        inCharClass = true
                        pos++
                    }
                    ch == ']' && inCharClass -> {
                        inCharClass = false
                        pos++
                    }
                    ch == '/' && !inCharClass -> {
                        pos++
                        while (pos < length && script[pos].isLetter()) pos++
                        return pos
                    }
                    ch.isJsLineTerminator() -> return pos
                    else -> pos++
                }
            }
            return length
        }
        fun isIdentChar(ch: Char): Boolean = ch.isLetterOrDigit() || ch == '_' || ch == '$'

        while (i < length) {
            val ch = script[i]
            when {
                ch.isWhitespace() -> {
                    if (ch.isJsLineTerminator()) pendingAsyncExpr = false
                    i++
                }
                ch == '\'' || ch == '"' || ch == '`' -> {
                    i = skipQuoted(i, ch)
                    canStartRegex = false
                    nextBraceKind = 0
                    pendingControlHeader = false
                    pendingAsyncExpr = false
                    pendingFunctionExprHeader = false
                    afterDot = false
                }
                ch == '/' && i + 1 < length && (script[i + 1] == '/' || script[i + 1] == '*') -> {
                    val commentEnd = skipWsAndComments(i)
                    if ((i until commentEnd).any { script[it].isJsLineTerminator() }) {
                        pendingAsyncExpr = false
                    }
                    i = commentEnd
                }
                ch == '/' && canStartRegex -> {
                    i = skipRegexLiteral(i)
                    canStartRegex = false
                    nextBraceKind = 0
                    pendingControlHeader = false
                    pendingAsyncExpr = false
                    pendingFunctionExprHeader = false
                    afterDot = false
                }
                (ch == '+' && script.getOrNull(i + 1) == '+') ||
                    (ch == '-' && script.getOrNull(i + 1) == '-') -> {
                    // Postfix ++/-- (when !canStartRegex) keeps canStartRegex = false so a following `/` is division.
                    nextBraceKind = 0
                    pendingControlHeader = false
                    pendingAsyncExpr = false
                    pendingFunctionExprHeader = false
                    afterDot = false
                    i += 2
                }
                ch.isDigit() || (ch == '.' && script.getOrNull(i + 1)?.isDigit() == true) -> {
                    if (ch == '0' && script.getOrNull(i + 1)?.lowercaseChar() in setOf('x', 'b', 'o')) {
                        i += 2
                        while (i < length && (script[i].isLetterOrDigit() || script[i] == '_')) i++
                    } else {
                        while (i < length && (script[i].isDigit() || script[i] == '_')) i++
                        if (i < length && script[i] == '.') {
                            i++
                            while (i < length && (script[i].isDigit() || script[i] == '_')) i++
                        }
                        if (i < length && (script[i] == 'e' || script[i] == 'E')) {
                            val expStart = i + 1
                            var expPos = expStart
                            if (expPos < length && (script[expPos] == '+' || script[expPos] == '-')) expPos++
                            if (expPos < length && script[expPos].isDigit()) {
                                i = expPos
                                while (i < length && (script[i].isDigit() || script[i] == '_')) i++
                            }
                        }
                        if (i < length && script[i] == 'n') i++
                    }
                    canStartRegex = false
                    nextBraceKind = 0
                    pendingControlHeader = false
                    pendingAsyncExpr = false
                    pendingFunctionExprHeader = false
                    afterDot = false
                }
                ch == '.' -> {
                    afterDot = true
                    canStartRegex = true
                    nextBraceKind = 0
                    pendingControlHeader = false
                    pendingAsyncExpr = false
                    pendingFunctionExprHeader = false
                    i++
                }
                ch == '(' -> {
                    val parenKind = when {
                        pendingFunctionExprHeader -> 2
                        pendingControlHeader -> 1
                        else -> 0
                    }
                    parenStack.addLast(parenKind)
                    pendingControlHeader = false
                    pendingAsyncExpr = false
                    pendingFunctionExprHeader = false
                    afterDot = false
                    canStartRegex = true
                    nextBraceKind = 1
                    i++
                }
                ch == ')' -> {
                    val parenKind = if (parenStack.isNotEmpty()) parenStack.removeLast() else 0
                    pendingControlHeader = false
                    pendingAsyncExpr = false
                    pendingFunctionExprHeader = false
                    afterDot = false
                    canStartRegex = parenKind == 1
                    nextBraceKind = if (parenKind == 2) 2 else 0
                    i++
                }
                ch == '{' -> {
                    braceStack.addLast(nextBraceKind)
                    canStartRegex = true
                    nextBraceKind = 0
                    pendingControlHeader = false
                    pendingAsyncExpr = false
                    pendingFunctionExprHeader = false
                    afterDot = false
                    i++
                }
                ch == '}' -> {
                    val braceKind = if (braceStack.isNotEmpty()) braceStack.removeLast() else 0
                    canStartRegex = braceKind == 0
                    nextBraceKind = 0
                    pendingControlHeader = false
                    pendingAsyncExpr = false
                    pendingFunctionExprHeader = false
                    afterDot = false
                    i++
                }
                ch == '[' -> {
                    bracketDepth++
                    canStartRegex = true
                    nextBraceKind = 1
                    pendingControlHeader = false
                    pendingAsyncExpr = false
                    pendingFunctionExprHeader = false
                    afterDot = false
                    i++
                }
                ch == ']' -> {
                    if (bracketDepth > 0) bracketDepth--
                    canStartRegex = false
                    nextBraceKind = 0
                    pendingControlHeader = false
                    pendingAsyncExpr = false
                    pendingFunctionExprHeader = false
                    afterDot = false
                    i++
                }
                ch == '?' -> {
                    pendingAsyncExpr = false
                    pendingFunctionExprHeader = false
                    if (script.getOrNull(i + 1) == '.' && script.getOrNull(i + 2)?.isDigit() != true) {
                        // Optional chaining `?.` (per ECMAScript, `?.` followed by a digit is ternary `?` + `.5`).
                        afterDot = true
                        canStartRegex = true
                        nextBraceKind = 0
                        pendingControlHeader = false
                        i += 2
                    } else if (script.getOrNull(i + 1) == '?') {
                        // Nullish coalescing `??`
                        canStartRegex = true
                        nextBraceKind = 1
                        pendingControlHeader = false
                        afterDot = false
                        i += 2
                    } else {
                        ternaryStack.addLast(Triple(parenStack.size, bracketDepth, braceStack.size))
                        canStartRegex = true
                        nextBraceKind = 1
                        pendingControlHeader = false
                        afterDot = false
                        i++
                    }
                }
                ch == ':' -> {
                    val currentDepth = Triple(parenStack.size, bracketDepth, braceStack.size)
                    canStartRegex = true
                    nextBraceKind = if (ternaryStack.lastOrNull() == currentDepth) {
                        ternaryStack.removeLast()
                        1
                    } else if (braceStack.lastOrNull() == 1) {
                        1
                    } else {
                        0
                    }
                    pendingControlHeader = false
                    pendingAsyncExpr = false
                    pendingFunctionExprHeader = false
                    afterDot = false
                    i++
                }
                isIdentChar(ch) -> {
                    val start = i
                    while (i < length && isIdentChar(script[i])) i++
                    val ident = script.substring(start, i)
                    val isKeyword = !afterDot
                    val wasExpressionPosition = nextBraceKind == 1
                    val wasPendingAsyncExpr = pendingAsyncExpr
                    val wasPendingFunctionExpr = pendingFunctionExprHeader
                    afterDot = false
                    canStartRegex = isKeyword && ident in JS_REGEX_PREFIX_KEYWORDS
                    pendingControlHeader = isKeyword && ident in JS_CONTROL_HEADER_KEYWORDS
                    pendingAsyncExpr = isKeyword && ident == "async" && wasExpressionPosition
                    pendingFunctionExprHeader = when {
                        isKeyword && ident == "function" && (wasExpressionPosition || wasPendingAsyncExpr) -> true
                        wasPendingFunctionExpr -> true
                        else -> false
                    }
                    nextBraceKind = when {
                        isKeyword && ident == "class" && wasExpressionPosition -> 2
                        isKeyword && ident in JS_OBJECT_PREFIX_KEYWORDS -> 1
                        else -> 0
                    }
                    if (ident.equals("discuz_uid", ignoreCase = true)) {
                        val afterIdent = skipWsAndComments(i)
                        if (
                            afterIdent < length &&
                            script[afterIdent] == '=' &&
                            script.getOrNull(afterIdent + 1) != '='
                        ) {
                            val rhsStart = skipWsAndComments(afterIdent + 1)
                            if (rhsStart < length) {
                                val firstRhs = script[rhsStart]
                                val rawToken: String
                                val rhsEnd: Int
                                if (firstRhs == '\'' || firstRhs == '"') {
                                    rhsEnd = skipQuoted(rhsStart, firstRhs)
                                    val innerEnd = if (rhsEnd > rhsStart + 1 && script[rhsEnd - 1] == firstRhs) {
                                        rhsEnd - 1
                                    } else {
                                        rhsEnd
                                    }
                                    rawToken = script.substring(rhsStart + 1, innerEnd).trim()
                                } else {
                                    var endPos = rhsStart
                                    while (endPos < length) {
                                        val c = script[endPos]
                                        if (
                                            c.isWhitespace() ||
                                            c == ';' || c == ',' || c == ')' || c == '}' ||
                                            (c == '/' && (script.getOrNull(endPos + 1) == '/' || script.getOrNull(endPos + 1) == '*'))
                                        ) {
                                            break
                                        }
                                        endPos++
                                    }
                                    rhsEnd = endPos
                                    rawToken = script.substring(rhsStart, rhsEnd).trim()
                                }
                                val afterRhs = skipWsAndComments(rhsEnd)
                                val hasLineTerminator = (rhsEnd until afterRhs).any { idx ->
                                    script[idx].isJsLineTerminator()
                                }
                                val continuesAfterNewline = hasLineTerminator && afterRhs < length && (
                                    script[afterRhs] in JS_EXPRESSION_CONTINUATION_CHARS ||
                                        (script[afterRhs] == '!' && script.getOrNull(afterRhs + 1) == '=') ||
                                        isJsContinuationKeywordAt(script, afterRhs)
                                    )
                                val validTerminator = afterRhs == length ||
                                    script[afterRhs] in setOf(';', ',', ')', '}') ||
                                    (hasLineTerminator && !continuesAfterNewline)
                                values += if (validTerminator) rawToken else ""
                                i = rhsEnd
                                canStartRegex = false
                                nextBraceKind = 0
                                pendingControlHeader = false
                                pendingAsyncExpr = false
                                pendingFunctionExprHeader = false
                            } else {
                                values += ""
                                i = rhsStart
                            }
                        }
                    }
                }
                else -> {
                    val keepFunctionExprHeader = pendingFunctionExprHeader && ch == '*'
                    canStartRegex = ch != ']'
                    nextBraceKind = if (ch in JS_OBJECT_PREFIX_PUNCTUATION) 1 else 0
                    pendingControlHeader = false
                    pendingAsyncExpr = false
                    pendingFunctionExprHeader = keepFunctionExprHeader
                    afterDot = false
                    i++
                }
            }
        }
    }
    return values
}

private data class HtmlElement(
    val rawAttributes: String,
    val innerHtml: String,
)

private fun findTagCloseIndex(html: String, startIndex: Int): Int {
    var i = startIndex
    var quote: Char? = null
    while (i < html.length) {
        val ch = html[i]
        if (quote != null) {
            if (ch == quote) quote = null
        } else {
            when (ch) {
                '\'', '"' -> quote = ch
                '>' -> return i
            }
        }
        i++
    }
    return -1
}

private fun Char.isJsLineTerminator(): Boolean =
    this == '\n' || this == '\r' || this == '\u2028' || this == '\u2029'

private fun Char.isHtmlAsciiWhitespace(): Boolean =
    this == ' ' || this == '\t' || this == '\n' || this == '\r' || this == '\u000C'

private fun readHtmlTagNameEnd(html: String, startIndex: Int): Int {
    var pos = startIndex
    while (pos < html.length) {
        val ch = html[pos]
        if (ch.isHtmlAsciiWhitespace() || ch == '/' || ch == '>') break
        pos++
    }
    return pos
}

private fun isSkippedHtmlRawOrRcdataTag(parsedName: String, targetTag: String): Boolean =
    !parsedName.equals(targetTag, ignoreCase = true) &&
        parsedName.lowercase(Locale.US) in HTML_RAW_OR_RCDATA_TAGS

private fun findClosingTagRange(html: String, tagName: String, fromIndex: Int): Pair<Int, Int>? {
    val closePrefix = "</$tagName"
    var searchFrom = fromIndex
    while (searchFrom < html.length) {
        val idx = html.indexOf(closePrefix, searchFrom, ignoreCase = true)
        if (idx < 0) return null
        var pos = idx + closePrefix.length
        while (pos < html.length && html[pos].isHtmlAsciiWhitespace()) pos++
        if (pos < html.length && html[pos] == '>') {
            return idx to (pos + 1)
        }
        searchFrom = idx + closePrefix.length
    }
    return null
}

private fun isJsContinuationKeywordAt(script: String, index: Int): Boolean {
    fun matchesWord(word: String): Boolean {
        if (!script.regionMatches(index, word, 0, word.length)) return false
        val after = script.getOrNull(index + word.length)
        return after == null || !(after.isLetterOrDigit() || after == '_' || after == '$')
    }
    return matchesWord("in") || matchesWord("instanceof")
}

private fun skipNestedTemplateRegion(html: String, startIndex: Int): Int {
    var depth = 1
    var i = startIndex
    while (i < html.length && depth > 0) {
        if (html[i] != '<') {
            i++
            continue
        }
        if (html.startsWith("<!--", i)) {
            val endComment = html.indexOf("-->", i + 4)
            i = if (endComment >= 0) endComment + 3 else html.length
            continue
        }
        if (html.regionMatches(i, "</template", 0, 10, ignoreCase = true)) {
            var pos = i + 10
            while (pos < html.length && html[pos].isHtmlAsciiWhitespace()) pos++
            if (pos < html.length && html[pos] == '>') {
                depth--
                i = pos + 1
                continue
            }
        }
        val firstNameChar = html.getOrNull(i + 1)
        if (firstNameChar != null && firstNameChar.isLetter()) {
            val nameEnd = readHtmlTagNameEnd(html, i + 1)
            val parsedName = html.substring(i + 1, nameEnd)
            val closeIdx = findTagCloseIndex(html, nameEnd)
            if (closeIdx < 0) return html.length
            if (parsedName.equals("template", ignoreCase = true)) {
                depth++
                i = closeIdx + 1
            } else if (parsedName.lowercase(Locale.US) in HTML_RAW_OR_RCDATA_TAGS) {
                val closeRange = findClosingTagRange(html, parsedName, closeIdx + 1)
                i = closeRange?.second ?: html.length
            } else {
                i = closeIdx + 1
            }
            continue
        }
        i++
    }
    return i
}

private fun findOpenTagAttributes(html: String, tagName: String): List<String> {
    val result = mutableListOf<String>()
    var i = 0
    while (i < html.length) {
        if (html[i] != '<') {
            i++
            continue
        }
        if (html.startsWith("<!--", i)) {
            val endComment = html.indexOf("-->", i + 4)
            i = if (endComment >= 0) endComment + 3 else html.length
            continue
        }
        val firstNameChar = html.getOrNull(i + 1)
        if (firstNameChar != null && firstNameChar.isLetter()) {
            val nameEnd = readHtmlTagNameEnd(html, i + 1)
            val parsedName = html.substring(i + 1, nameEnd)
            val closeIdx = findTagCloseIndex(html, nameEnd)
            if (closeIdx < 0) break
            if (parsedName.equals(tagName, ignoreCase = true)) {
                result += html.substring(nameEnd, closeIdx)
            }
            if (parsedName.equals("template", ignoreCase = true) && !tagName.equals("template", ignoreCase = true)) {
                i = skipNestedTemplateRegion(html, closeIdx + 1)
            } else if (isSkippedHtmlRawOrRcdataTag(parsedName, tagName)) {
                val closeRange = findClosingTagRange(html, parsedName, closeIdx + 1)
                i = closeRange?.second ?: html.length
            } else {
                i = closeIdx + 1
            }
            continue
        }
        i++
    }
    return result
}

private fun findHtmlElements(html: String, tagName: String): List<HtmlElement> {
    val result = mutableListOf<HtmlElement>()
    val closePrefix = "</$tagName"
    val isRawTextTag = tagName.equals("script", ignoreCase = true) || tagName.equals("style", ignoreCase = true)
    val openStack = ArrayDeque<Pair<String, Int>>()
    var i = 0
    while (i < html.length) {
        if (html[i] != '<') {
            i++
            continue
        }
        if (html.startsWith("<!--", i)) {
            val endComment = html.indexOf("-->", i + 4)
            i = if (endComment >= 0) endComment + 3 else html.length
            continue
        }
        if (!isRawTextTag && html.regionMatches(i, closePrefix, 0, closePrefix.length, ignoreCase = true)) {
            var pos = i + closePrefix.length
            while (pos < html.length && html[pos].isHtmlAsciiWhitespace()) pos++
            if (pos < html.length && html[pos] == '>') {
                if (openStack.isNotEmpty()) {
                    val (rawAttrs, contentStart) = openStack.removeLast()
                    result += HtmlElement(
                        rawAttributes = rawAttrs,
                        innerHtml = html.substring(contentStart, i),
                    )
                }
                i = pos + 1
                continue
            }
        }
        val firstNameChar = html.getOrNull(i + 1)
        if (firstNameChar != null && firstNameChar.isLetter()) {
            val nameEnd = readHtmlTagNameEnd(html, i + 1)
            val parsedName = html.substring(i + 1, nameEnd)
            val closeAngleIdx = findTagCloseIndex(html, nameEnd)
            if (closeAngleIdx < 0) break
            val rawAttrs = html.substring(nameEnd, closeAngleIdx)
            val isTarget = parsedName.equals(tagName, ignoreCase = true)
            val isOtherRawText = isSkippedHtmlRawOrRcdataTag(parsedName, tagName)
            when {
                isTarget && isRawTextTag -> {
                    val (endTagStart, endTagExclusiveEnd) = findClosingTagRange(html, tagName, closeAngleIdx + 1) ?: break
                    result += HtmlElement(
                        rawAttributes = rawAttrs,
                        innerHtml = html.substring(closeAngleIdx + 1, endTagStart),
                    )
                    i = endTagExclusiveEnd
                }
                isTarget -> {
                    openStack.addLast(rawAttrs to (closeAngleIdx + 1))
                    i = closeAngleIdx + 1
                }
                parsedName.equals("template", ignoreCase = true) -> {
                    i = skipNestedTemplateRegion(html, closeAngleIdx + 1)
                }
                isOtherRawText -> {
                    val closeRange = findClosingTagRange(html, parsedName, closeAngleIdx + 1)
                    i = closeRange?.second ?: html.length
                }
                else -> {
                    i = closeAngleIdx + 1
                }
            }
            continue
        }
        i++
    }
    return result
}

private fun parseHtmlAttributes(rawAttributes: String): Map<String, String> {
    if (rawAttributes.isEmpty()) return emptyMap()
    val result = LinkedHashMap<String, String>()
    var i = 0
    val length = rawAttributes.length
    while (i < length) {
        while (i < length && (rawAttributes[i].isHtmlAsciiWhitespace() || rawAttributes[i] == '/')) i++
        if (i >= length) break
        val nameStart = i
        while (i < length) {
            val ch = rawAttributes[i]
            if (ch.isHtmlAsciiWhitespace() || ch == '=' || ch == '/' || ch == '>') break
            i++
        }
        val name = rawAttributes.substring(nameStart, i).lowercase(Locale.US)
        while (i < length && rawAttributes[i].isHtmlAsciiWhitespace()) i++
        var value = ""
        if (i < length && rawAttributes[i] == '=') {
            i++
            while (i < length && rawAttributes[i].isHtmlAsciiWhitespace()) i++
            if (i < length) {
                val quote = rawAttributes[i]
                if (quote == '"' || quote == '\'') {
                    i++
                    val valStart = i
                    while (i < length && rawAttributes[i] != quote) i++
                    value = rawAttributes.substring(valStart, i)
                    if (i < length && rawAttributes[i] == quote) i++
                } else {
                    val valStart = i
                    while (i < length && !rawAttributes[i].isHtmlAsciiWhitespace() && rawAttributes[i] != '>') i++
                    value = rawAttributes.substring(valStart, i)
                }
            }
        }
        if (name.isNotEmpty() && name !in result) {
            result[name] = value
        }
    }
    return result
}

private fun splitHtmlClassTokens(rawClass: String?): List<String> {
    if (rawClass.isNullOrEmpty()) return emptyList()
    val trimmed = rawClass.trim { it.isHtmlAsciiWhitespace() }
    if (trimmed.isEmpty()) return emptyList()
    return trimmed.split(htmlAsciiWhitespacePattern)
}

private fun findNtcBodyHtml(blockHtml: String): String? {
    for (element in findHtmlElements(blockHtml, "dd")) {
        val attrs = parseHtmlAttributes(element.rawAttributes)
        val classes = splitHtmlClassTokens(attrs["class"])
        if ("ntc_body" in classes) {
            return element.innerHtml
        }
    }
    return null
}

private val JS_REGEX_PREFIX_KEYWORDS = setOf(
    "return",
    "case",
    "throw",
    "typeof",
    "in",
    "instanceof",
    "new",
    "void",
    "delete",
    "else",
    "do",
)

private val JS_CONTROL_HEADER_KEYWORDS = setOf("if", "while", "for", "with")
private val JS_OBJECT_PREFIX_KEYWORDS = setOf(
    "return",
    "throw",
    "case",
    "yield",
    "await",
    "typeof",
    "void",
    "delete",
    "in",
    "instanceof",
)
private val JS_OBJECT_PREFIX_PUNCTUATION = setOf(
    '=',
    '[',
    ',',
    '!',
    '+',
    '-',
    '*',
    '/',
    '%',
    '&',
    '|',
    '^',
    '~',
    '<',
    '>',
)
private val JS_EXPRESSION_CONTINUATION_CHARS = setOf(
    '+',
    '-',
    '*',
    '/',
    '%',
    '&',
    '|',
    '^',
    '?',
    ':',
    '.',
    '[',
    '(',
    '<',
    '>',
    '=',
)
private val HTML_RAW_OR_RCDATA_TAGS = setOf(
    "script",
    "style",
    "textarea",
    "title",
    "xmp",
    "noembed",
    "noframes",
    "iframe",
)

private val htmlAsciiWhitespacePattern = Regex("""[ \t\n\r\u000C]+""")

private val POST_NOTIFICATION_TYPES = setOf(
    "post",
    "reply",
    "quote",
    "at",
    "pcomment",
    "rate",
    "thread",
    "mypost",
    "activity",
    "poll",
    "reward",
)

private val findPostPattern = Regex("ptid=(\\d+)[^\"'\\s<>]*?pid=(\\d+)", RegexOption.IGNORE_CASE)
private val findPostReversedPattern = Regex("pid=(\\d+)[^\"'\\s<>]*?ptid=(\\d+)", RegexOption.IGNORE_CASE)
private val viewThreadPattern = Regex("(?:mod=viewthread[^\"'\\s<>]*?tid=|\\btid=)(\\d+)", RegexOption.IGNORE_CASE)
private val staticThreadPattern = Regex("thread-(\\d+)-\\d+-\\d+\\.html", RegexOption.IGNORE_CASE)
private val postAnchorPattern = Regex("#pid(\\d+)", RegexOption.IGNORE_CASE)
private val pagerContainerPattern = Regex("<div\\b[^>]*class=\"[^\"]*\\bpg\\b[^\"]*\"[^>]*>[\\s\\S]*?</div>", RegexOption.IGNORE_CASE)

private val noticeDatePattern = Regex("<span\\b[^>]*class=\"[^\"]*xg1[^\"]*\"[^>]*>([\\s\\S]*?)</span>", RegexOption.IGNORE_CASE)
private val unreadMarkerPattern = Regex("class=\"[^\"]*lit[^\"]*\"|style=\"[^\"]*font-weight\\s*:\\s*bold", RegexOption.IGNORE_CASE)
private val authorUidPattern = Regex("space-uid-(\\d+)\\.html|mod=space&(?:amp;)?uid=(\\d+)", RegexOption.IGNORE_CASE)
private val authorNamePattern = Regex("<a\\b[^>]*href=\"[^\"]*(?:space-uid-\\d+\\.html|mod=space&(?:amp;)?uid=\\d+)[^\"]*\"[^>]*>([^<]+)</a>", RegexOption.IGNORE_CASE)
