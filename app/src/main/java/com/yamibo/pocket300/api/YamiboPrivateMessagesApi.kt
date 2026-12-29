package com.yamibo.pocket300.api

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

@Immutable
data class YamiboPmConversation(
    val plid: Int,
    val peerUid: Int,
    val peerName: String,
    val peerAvatarUrl: String,
    val lastMessage: String,
    val lastDatelineText: String,
    val isUnread: Boolean,
    val messageCount: Int,
)

@Immutable
data class YamiboPmConversationsPage(
    val conversations: List<YamiboPmConversation>,
    val page: Int,
    val hasNextPage: Boolean,
    internal val ownerUid: Int? = null,
)

@Immutable
data class YamiboPmMessage(
    val pmid: Int,
    val plid: Int,
    val authorId: Int,
    val authorName: String,
    val authorAvatarUrl: String,
    val message: String,
    val datelineText: String,
    val isFromSelf: Boolean,
)

@Immutable
data class YamiboPmChatPage(
    val peerUid: Int,
    val currentUid: Int,
    val messages: List<YamiboPmMessage>,
    val page: Int,
    val hasOlderMessages: Boolean,
    internal val ownerUid: Int? = null,
)

data class SendPrivateMessageInput(
    val toUid: Int,
    val message: String,
    val expectedSenderUid: Int? = null,
)

class YamiboPrivateMessagesApi(
    private val client: YamiboClient,
    private val auth: YamiboAuthApi,
) {
    suspend fun getConversations(page: Int = 1): YamiboPmConversationsPage {
        require(page >= 1) { "Page must be at least 1" }
        val metaSnapshot = client.captureMobileApiMetaSnapshot()
        val response = client.requestMobileApi(
            parameters = mapOf(
                "module" to "mypm",
                "page" to page.toString(),
            ),
            applyAuthMetadata = false,
        )
        if (response.variables?.memberUidOrNull() == 0) {
            // Commit explicit guest/logged-out state before throwing login-required error.
            client.commitMobileApiMetadata(response, metaSnapshot)
        }
        throwIfPmError(response)
        val variables = response.variables
            ?: throw YamiboApiException(YamiboApiErrorCode.INVALID_RESPONSE, "百合会未返回短消息列表")
        val rawList = variables.opt("list")
        val rawEntryCount = when (rawList) {
            is JSONArray -> rawList.length()
            is JSONObject -> rawList.length()
            else -> throw YamiboApiException(YamiboApiErrorCode.INVALID_RESPONSE, "百合会未返回有效的短消息列表")
        }
        val parsed = withContext(Dispatchers.Default) {
            parsePmConversationsPage(variables, page)
        }
        if (rawEntryCount > 0 && parsed.conversations.size < rawEntryCount) {
            throw YamiboApiException(YamiboApiErrorCode.INVALID_RESPONSE, "百合会返回了无法解析的短消息列表")
        }
        val ownerUid = variables.memberUidOrNull()?.takeIf { it > 0 }
            ?: throw YamiboApiException(
                YamiboApiErrorCode.SERVER_ERROR,
                "登录状态已变化，请重试",
                serverCode = "auth_changed",
            )
        val acceptedVersion = withContext(Dispatchers.IO) {
            client.commitMobileApiMetadata(response, metaSnapshot)
        } ?: throw YamiboApiException(
            YamiboApiErrorCode.SERVER_ERROR,
            "登录状态已变化，请重试",
            serverCode = "auth_changed",
        )
        if (
            !client.isAuthVersionValid(metaSnapshot.authVersion, allowColdStartContinuation = true) ||
            !client.isAuthVersionValid(acceptedVersion)
        ) {
            throw YamiboApiException(
                YamiboApiErrorCode.SERVER_ERROR,
                "登录状态已变化，请重试",
                serverCode = "auth_changed",
            )
        }
        if (page == 1 && !parsed.hasNextPage && parsed.conversations.none { it.isUnread }) {
            client.clearUnreadPmCount(
                expectedAuthVersion = metaSnapshot.authVersion,
                allowColdStartContinuation = true,
                expectedUid = ownerUid,
            )
        }
        return parsed.copy(ownerUid = ownerUid)
    }

    suspend fun getMessages(peerUid: Int, page: Int? = null): YamiboPmChatPage {
        require(peerUid > 0) { "peerUid must be positive" }
        if (page != null) require(page >= 1) { "Page must be at least 1" }
        val metaSnapshot = client.captureMobileApiMetaSnapshot()
        val params = buildMap {
            put("module", "mypm")
            put("subop", "view")
            put("touid", peerUid.toString())
            if (page != null) put("page", page.toString())
        }
        val response = client.requestMobileApi(params, applyAuthMetadata = false)
        val rawUid = response.variables?.memberUidOrNull()
        if (rawUid == 0) {
            client.commitMobileApiMetadata(response, metaSnapshot)
        }
        throwIfPmError(response)
        val variables = response.variables
            ?: throw YamiboApiException(YamiboApiErrorCode.INVALID_RESPONSE, "百合会未返回私信对话内容")
        val rawList = variables.opt("list")
        val rawEntryCount = when (rawList) {
            is JSONArray -> rawList.length()
            is JSONObject -> rawList.length()
            else -> throw YamiboApiException(YamiboApiErrorCode.INVALID_RESPONSE, "百合会返回了无效的私信对话格式")
        }
        val parsed = withContext(Dispatchers.Default) {
            parsePmChatPage(variables, peerUid, page)
        }
        if (rawEntryCount > 0 && parsed.messages.size < rawEntryCount) {
            throw YamiboApiException(YamiboApiErrorCode.INVALID_RESPONSE, "百合会返回了无法解析的私信对话内容")
        }
        val ownerUid = variables.memberUidOrNull()?.takeIf { it > 0 }
            ?: throw YamiboApiException(
                YamiboApiErrorCode.SERVER_ERROR,
                "登录状态已变化，请重试",
                serverCode = "auth_changed",
            )
        val acceptedVersion = withContext(Dispatchers.IO) {
            client.commitMobileApiMetadata(response, metaSnapshot)
        } ?: throw YamiboApiException(
            YamiboApiErrorCode.SERVER_ERROR,
            "登录状态已变化，请重试",
            serverCode = "auth_changed",
        )
        if (
            !client.isAuthVersionValid(metaSnapshot.authVersion, allowColdStartContinuation = true) ||
            !client.isAuthVersionValid(acceptedVersion)
        ) {
            throw YamiboApiException(
                YamiboApiErrorCode.SERVER_ERROR,
                "登录状态已变化，请重试",
                serverCode = "auth_changed",
            )
        }
        return parsed.copy(ownerUid = ownerUid)
    }

    suspend fun sendMessage(input: SendPrivateMessageInput) {
        require(input.toUid > 0) { "toUid must be positive" }
        val trimmed = input.message.trim()
        require(trimmed.isNotEmpty()) { "私信内容不能为空" }
        client.authMutationMutex.withLock {
            val session = auth.requireSessionWithFormHash("请先登录百合会后再发送私信")
            if (input.expectedSenderUid != null && session.uid != input.expectedSenderUid) {
                throw YamiboApiException(
                    YamiboApiErrorCode.SERVER_ERROR,
                    "登录状态已变化，请重新确认后再发送私信",
                    serverCode = "auth_changed",
                )
            }
            if (session.uid == input.toUid) {
                throw YamiboApiException(YamiboApiErrorCode.SERVER_ERROR, "不能给自己发送私信")
            }
            val response = client.requestMobileApi(
                parameters = mapOf(
                    "module" to "sendpm",
                    "pmsubmit" to "yes",
                ),
                form = buildSendPmForm(input.copy(message = trimmed), session.formHash),
                expectedUid = input.expectedSenderUid,
            )
            validateSendPmResponse(response)
        }
    }
}

internal fun buildSendPmForm(
    input: SendPrivateMessageInput,
    formHash: String,
): Map<String, String> = mapOf(
    "formhash" to formHash,
    "touid" to input.toUid.toString(),
    "message" to input.message,
    "pmsubmit" to "true",
)

internal fun validateSendPmResponse(response: DiscuzResponse) {
    if (!response.error.isNullOrBlank()) {
        throw YamiboApiException(YamiboApiErrorCode.SERVER_ERROR, response.error)
    }
    val serverMessage = response.message
        ?: throw YamiboApiException(YamiboApiErrorCode.INVALID_RESPONSE, "未收到服务器发送确认")
    val code = serverMessage.code.lowercase(Locale.US)
    if (code in SEND_PM_SUCCESS_CODES || code.endsWith("_succeed") || code.endsWith("_success")) {
        return
    }
    throw YamiboApiException(
        YamiboApiErrorCode.SERVER_ERROR,
        serverMessage.message.ifBlank { "发送私信失败" },
        serverCode = serverMessage.code,
    )
}

private fun throwIfPmError(response: DiscuzResponse) {
    if (!response.error.isNullOrBlank()) {
        throw YamiboApiException(YamiboApiErrorCode.SERVER_ERROR, response.error)
    }
    val serverMessage = response.message ?: return
    val code = serverMessage.code.lowercase(Locale.US)
    if (code.isNotEmpty() && code !in PM_OK_CODES) {
        throw YamiboApiException(
            YamiboApiErrorCode.SERVER_ERROR,
            serverMessage.message.ifBlank { "加载短消息失败" },
            serverCode = serverMessage.code,
        )
    }
}

internal fun parsePmConversationsPage(
    variables: JSONObject,
    page: Int,
): YamiboPmConversationsPage {
    val currentUid = variables.opt("member_uid")?.toString()?.trim()?.toIntOrNull() ?: 0
    val entries = jsonEntries(variables.opt("list"))
    val conversations = entries.mapNotNull { entry ->
        val plid = entry.opt("plid")?.toString()?.trim()?.toIntOrNull() ?: 0
        val rawToUid = entry.opt("touid")?.toString()?.trim()?.toIntOrNull() ?: 0
        val rawAuthorId = entry.opt("msgfromid")?.toString()?.trim()?.toIntOrNull()
            ?: entry.opt("authorid")?.toString()?.trim()?.toIntOrNull()
            ?: 0
        val peerUid = when {
            rawToUid > 0 && rawToUid != currentUid -> rawToUid
            rawAuthorId > 0 && rawAuthorId != currentUid -> rawAuthorId
            rawToUid > 0 -> rawToUid
            else -> rawAuthorId
        }
        if (peerUid <= 0) return@mapNotNull null

        val peerName = entry.optString("tousername", "").trim()
            .ifEmpty { entry.optString("msgfrom", "").trim() }
            .ifEmpty { entry.optString("lastauthor", "").trim() }
            .ifEmpty { "UID $peerUid" }

        val rawSummary = entry.optString("lastsummary", "")
            .ifBlank { entry.optString("message", "") }
        val lastMessage = cleanPmHtml(rawSummary)
        val dateline = formatPmDateline(
            entry.opt("lastdateline")?.toString()?.takeIf(String::isNotBlank)
                ?: entry.opt("dateline")?.toString(),
        )
        val isUnread = entry.opt("isnew")?.toString()?.trim() == "1"
        val pmNum = entry.opt("pmnum")?.toString()?.trim()?.toIntOrNull() ?: 0

        YamiboPmConversation(
            plid = if (plid > 0) plid else peerUid,
            peerUid = peerUid,
            peerName = peerName,
            peerAvatarUrl = yamiboAvatarUrl(peerUid),
            lastMessage = lastMessage,
            lastDatelineText = dateline,
            isUnread = isUnread,
            messageCount = pmNum,
        )
    }

    val perPage = variables.opt("perpage")?.toString()?.toIntOrNull()?.takeIf { it > 0 } ?: 15
    val count = variables.opt("count")?.toString()?.toIntOrNull()?.takeIf { it >= 0 }
    val hasNextPage = when {
        count != null -> page * perPage < count
        else -> entries.size >= perPage
    }
    return YamiboPmConversationsPage(
        conversations = conversations,
        page = page,
        hasNextPage = hasNextPage,
    )
}

internal fun parsePmChatPage(
    variables: JSONObject,
    peerUid: Int,
    requestedPage: Int?,
): YamiboPmChatPage {
    val currentUid = variables.opt("member_uid")?.toString()?.trim()?.toIntOrNull() ?: 0
    val actualPage = variables.opt("page")?.toString()?.trim()?.toIntOrNull()?.takeIf { it > 0 }
        ?: requestedPage
        ?: 1
    val entries = jsonEntries(variables.opt("list"))
    val messages = entries.mapIndexedNotNull { index, entry ->
        val pmid = entry.opt("pmid")?.toString()?.trim()?.toIntOrNull() ?: (actualPage * 1000 + index)
        val plid = entry.opt("plid")?.toString()?.trim()?.toIntOrNull() ?: 0
        val authorId = entry.opt("authorid")?.toString()?.trim()?.toIntOrNull()
            ?: entry.opt("msgfromid")?.toString()?.trim()?.toIntOrNull()
            ?: 0
        val authorName = entry.optString("author", "").trim()
            .ifEmpty { entry.optString("msgfrom", "").trim() }
            .ifEmpty { if (authorId > 0) "UID $authorId" else "" }
        val rawMessage = entry.stringOrNull("message") ?: return@mapIndexedNotNull null
        val message = cleanPmHtml(rawMessage)
        if (message.isBlank()) return@mapIndexedNotNull null
        val dateline = formatPmDateline(entry.opt("dateline")?.toString())
        YamiboPmMessage(
            pmid = pmid,
            plid = plid,
            authorId = authorId,
            authorName = authorName,
            authorAvatarUrl = if (authorId > 0) yamiboAvatarUrl(authorId) else "",
            message = message,
            datelineText = dateline,
            isFromSelf = currentUid > 0 && authorId == currentUid,
        )
    }

    return YamiboPmChatPage(
        peerUid = peerUid,
        currentUid = currentUid,
        messages = messages,
        page = actualPage,
        hasOlderMessages = actualPage > 1,
    )
}

private fun jsonEntries(raw: Any?): List<JSONObject> = when (raw) {
    is JSONArray -> (0 until raw.length()).mapNotNull { raw.optJSONObject(it) }
    is JSONObject -> buildList {
        val keys = raw.keys()
        while (keys.hasNext()) {
            raw.optJSONObject(keys.next())?.let(::add)
        }
    }
    else -> emptyList()
}

private fun formatPmDateline(raw: String?): String {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isEmpty()) return ""
    val epochSeconds = trimmed.toLongOrNull()
    if (epochSeconds != null && epochSeconds > 0L) {
        return SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(epochSeconds * 1000L))
    }
    return cleanPmHtml(trimmed)
}

private fun cleanPmHtml(raw: String): String = raw
    .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
    .replace(pmImgTagPattern) { match ->
        val alt = pmImgAltPattern.find(match.value)?.let { m ->
            m.groupValues[1].ifEmpty { m.groupValues[2] }.trim()
        }.orEmpty()
        if (alt.isNotEmpty()) "[$alt]" else "[图片]"
    }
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

private val pmImgTagPattern = Regex("""<img\b[^>]*>""", RegexOption.IGNORE_CASE)
private val pmImgAltPattern = Regex("""\balt\s*=\s*(?:"([^"]*)"|'([^']*)')""", RegexOption.IGNORE_CASE)

private val PM_OK_CODES = setOf("do_success", "succeed")
private val SEND_PM_SUCCESS_CODES = setOf("do_success", "sendpm_success", "message_send_result", "succeed")
