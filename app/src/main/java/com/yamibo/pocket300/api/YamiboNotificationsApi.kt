package com.yamibo.pocket300.api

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

data class YamiboNotificationTarget(
    val threadId: Int,
    val postId: Int? = null,
)

data class YamiboNotification(
    val id: Int,
    val type: String,
    val isUnread: Boolean,
    val author: YamiboPostAuthor?,
    val message: String,
    val datelineText: String,
    val target: YamiboNotificationTarget?,
)

data class YamiboNotificationsPage(
    val items: List<YamiboNotification>,
    val page: Int,
    val hasNextPage: Boolean,
)

class YamiboNotificationsApi(private val client: YamiboClient) {
    suspend fun getNotifications(
        page: Int = 1,
        category: YamiboNotificationCategory = YamiboNotificationCategory.ALL,
    ): YamiboNotificationsPage {
        require(page >= 1) { "Page must be at least 1" }
        val apiResult = try {
            fetchViaMobileApi(page = page, category = category)
        } catch (error: CancellationException) {
            throw error
        } catch (error: YamiboApiException) {
            if (error.serverCode in LOGIN_REQUIRED_CODES) throw error
            null
        } catch (_: Exception) {
            null
        }
        val result = apiResult ?: fetchViaHtmlPage(page = page, category = category)
        if (page == 1 && category == YamiboNotificationCategory.ALL) {
            client.clearUnreadPromptCount()
        }
        return result
    }

    private suspend fun fetchViaMobileApi(
        page: Int,
        category: YamiboNotificationCategory,
    ): YamiboNotificationsPage? {
        val params = buildMap {
            put("module", "mynotelist")
            put("page", page.toString())
            when (category) {
                YamiboNotificationCategory.ALL -> Unit
                YamiboNotificationCategory.POST -> put("view", "mypost")
                YamiboNotificationCategory.SYSTEM -> put("view", "system")
            }
        }
        val response = client.requestMobileApi(params)
        val serverMessage = response.message
        if (serverMessage != null && serverMessage.code in LOGIN_REQUIRED_CODES) {
            throw YamiboApiException(
                YamiboApiErrorCode.SERVER_ERROR,
                serverMessage.message.ifBlank { "请先登录百合会后查看站内提醒" },
                serverCode = serverMessage.code,
            )
        }
        if (response.error != null) return null
        val variables = response.variables ?: return null
        val rawList = variables.opt("list")
        if (rawList !is JSONArray && rawList !is JSONObject) return null
        return parseMobileNotificationsPage(variables, page, category)
    }

    private suspend fun fetchViaHtmlPage(
        page: Int,
        category: YamiboNotificationCategory,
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
        val response = client.requestPage("home.php", params)
        if (isNotificationLoginPage(response.html, response.url)) {
            throw YamiboApiException(
                YamiboApiErrorCode.SERVER_ERROR,
                "请先登录百合会后查看站内提醒",
                serverCode = "to_login",
            )
        }
        if (!isValidNotificationHtmlPage(response.html)) {
            throw YamiboApiException(
                YamiboApiErrorCode.INVALID_RESPONSE,
                "无法识别站内提醒页面内容",
            )
        }
        return parseHtmlNotificationsPage(response.html, page, category)
    }

    private companion object {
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
    val filtered = allItems.filter { matchesNotificationCategory(it.type, category) }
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
    val rawNote = entry.optString("note", "")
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
    val items = notificationBlockPattern.findAll(html).mapIndexedNotNull { index, match ->
        val block = match.value
        val id = noticeAttrPattern.find(block)?.groupValues?.get(1)?.toIntOrNull() ?: (page * 1000 + index)
        val noteHtml = noticeBodyPattern.find(block)?.groupValues?.get(1) ?: block
        val message = cleanNotificationHtml(noteHtml)
        if (message.isBlank()) return@mapIndexedNotNull null
        val isUnread = unreadMarkerPattern.containsMatchIn(block)
        val authorId = authorUidPattern.find(block)?.let { uidMatch ->
            uidMatch.groupValues[1].ifEmpty { uidMatch.groupValues[2] }.toIntOrNull()
        }?.takeIf { it > 0 }
        val authorName = authorNamePattern.find(block)?.groupValues?.get(1)?.let(::cleanNotificationHtml)
        val author = if (!authorName.isNullOrBlank() || authorId != null) {
            YamiboPostAuthor(
                avatarUrl = authorId?.let { yamiboAvatarUrl(it) },
                id = authorId,
                name = authorName.orEmpty().ifBlank { "UID $authorId" },
            )
        } else {
            null
        }
        val datelineText = noticeDatePattern.find(block)?.groupValues?.get(1)?.let(::cleanNotificationHtml).orEmpty()
        val target = extractNotificationTarget(noteHtml, fromId = null, fromIdType = "")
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

    val pagerBlock = pagerContainerPattern.find(html)?.value.orEmpty()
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
    val unescaped = html.replace("&amp;", "&")
    findPostPattern.find(unescaped)?.let { match ->
        val tid = match.groupValues[1].toIntOrNull()
        val pid = match.groupValues[2].toIntOrNull()
        if (tid != null && tid > 0) return YamiboNotificationTarget(threadId = tid, postId = pid)
    }
    findPostReversedPattern.find(unescaped)?.let { match ->
        val pid = match.groupValues[1].toIntOrNull()
        val tid = match.groupValues[2].toIntOrNull()
        if (tid != null && tid > 0) return YamiboNotificationTarget(threadId = tid, postId = pid)
    }
    viewThreadPattern.find(unescaped)?.let { match ->
        val tid = match.groupValues[1].toIntOrNull()
        val anchorPid = postAnchorPattern.find(unescaped)?.groupValues?.get(1)?.toIntOrNull()
        if (tid != null && tid > 0) return YamiboNotificationTarget(threadId = tid, postId = anchorPid)
    }
    staticThreadPattern.find(unescaped)?.let { match ->
        val tid = match.groupValues[1].toIntOrNull()
        val anchorPid = postAnchorPattern.find(unescaped)?.groupValues?.get(1)?.toIntOrNull()
        if (tid != null && tid > 0) return YamiboNotificationTarget(threadId = tid, postId = anchorPid)
    }
    if (fromId != null && fromId > 0 && fromIdType in setOf("thread", "tid")) {
        return YamiboNotificationTarget(threadId = fromId, postId = null)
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

private fun cleanNotificationHtml(raw: String): String = raw
    .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
    .replace(Regex("<[^>]+>"), "")
    .replace("&nbsp;", " ")
    .replace("&amp;", "&")
    .replace("&lt;", "<")
    .replace("&gt;", ">")
    .replace("&quot;", "\"")
    .replace("&#39;", "'")
    .replace(Regex("[ \\t\\r]+"), " ")
    .replace(Regex("\\n\\s*\\n+"), "\n")
    .trim()

private fun isNotificationLoginPage(html: String, url: String): Boolean =
    url.contains("mod=logging", ignoreCase = true) ||
        html.contains("name=\"login\"", ignoreCase = true) ||
        html.contains("id=\"loginform", ignoreCase = true)

internal fun isValidNotificationHtmlPage(html: String): Boolean =
    html.contains("class=\"nts\"", ignoreCase = true) ||
        html.contains("do=notice", ignoreCase = true) ||
        noticeAttrPattern.containsMatchIn(html)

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

private val notificationBlockPattern = Regex("<dl\\b[^>]*notice=\"\\d+\"[^>]*>[\\s\\S]*?</dl>", RegexOption.IGNORE_CASE)
private val noticeAttrPattern = Regex("notice=\"(\\d+)\"", RegexOption.IGNORE_CASE)
private val noticeBodyPattern = Regex("<dd\\b[^>]*class=\"[^\"]*ntc_body[^\"]*\"[^>]*>([\\s\\S]*?)</dd>", RegexOption.IGNORE_CASE)
private val noticeDatePattern = Regex("<span\\b[^>]*class=\"[^\"]*xg1[^\"]*\"[^>]*>([\\s\\S]*?)</span>", RegexOption.IGNORE_CASE)
private val unreadMarkerPattern = Regex("class=\"[^\"]*lit[^\"]*\"|style=\"[^\"]*font-weight\\s*:\\s*bold", RegexOption.IGNORE_CASE)
private val authorUidPattern = Regex("space-uid-(\\d+)\\.html|mod=space&(?:amp;)?uid=(\\d+)", RegexOption.IGNORE_CASE)
private val authorNamePattern = Regex("<a\\b[^>]*href=\"[^\"]*(?:space-uid-\\d+\\.html|mod=space&(?:amp;)?uid=\\d+)[^\"]*\"[^>]*>([^<]+)</a>", RegexOption.IGNORE_CASE)
