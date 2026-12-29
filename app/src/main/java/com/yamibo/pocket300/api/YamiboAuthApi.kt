package com.yamibo.pocket300.api

import androidx.compose.runtime.Immutable
import com.yamibo.pocket300.logging.AppLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URI
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Immutable
data class SecurityQuestionOption(val id: Int, val label: String)

val DEFAULT_SECURITY_QUESTIONS: List<SecurityQuestionOption> = listOf(
    SecurityQuestionOption(0, "安全提问(未设置请忽略)"),
    SecurityQuestionOption(1, "母亲的名字"),
    SecurityQuestionOption(2, "爷爷的名字"),
    SecurityQuestionOption(3, "父亲出生的城市"),
    SecurityQuestionOption(4, "您其中一位老师的名字"),
    SecurityQuestionOption(5, "您个人计算机的型号"),
    SecurityQuestionOption(6, "您最喜欢的餐馆名称"),
    SecurityQuestionOption(7, "驾驶执照最后四位数字"),
)

@Immutable
data class YamiboSession(
    val avatarUrl: String,
    val formHash: String,
    val groupId: Int,
    val readAccess: Int,
    val uid: Int,
    val username: String,
)

@Immutable
data class LoginInput(
    val account: String,
    val password: String,
    val securityAnswer: String = "",
    val securityQuestionId: Int = 0,
)

@Immutable
data class YamiboProfileField(val label: String, val value: String)

@Immutable
data class YamiboUserProfile(
    val avatarUrl: String,
    val displayName: String?,
    val fields: List<YamiboProfileField>,
    val profileUrl: String,
    val uid: Int,
)

class YamiboAuthApi(private val client: YamiboClient) {
    val isAuthenticated: StateFlow<Boolean> get() = client.isAuthenticated
    val authScopeKey: StateFlow<String> get() = client.authScopeKey
    internal val authState: StateFlow<YamiboAuthState> get() = client.authState
    internal val currentCachedUid: Int? get() = client.currentCachedUid

    internal fun peekCurrentSession(): YamiboSession? = client.getCurrentCachedSession()

    @Volatile
    private var cachedSecurityQuestions: List<SecurityQuestionOption>? = null
    private val securityQuestionsMutex = Mutex()

    suspend fun login(input: LoginInput): YamiboSession {
        val account = input.account.trim()
        if (account.isEmpty() || input.password.isEmpty()) {
            throw YamiboApiException(YamiboApiErrorCode.SERVER_ERROR, "请输入账号和密码")
        }
        require(input.securityQuestionId in 0..7) {
            "securityQuestionId must be an integer from 0 to 7"
        }

        return client.withExplicitAuthTransaction {
            val response = request(
                parameters = mapOf(
                    "loginfield" to "auto",
                    "loginsubmit" to "yes",
                    "module" to "login",
                ),
                form = mapOf(
                    "answer" to input.securityAnswer,
                    "cookietime" to "2592000",
                    "loginsubmit" to "yes",
                    "password" to input.password,
                    "questionid" to input.securityQuestionId.toString(),
                    "username" to account,
                ),
            )
            val session = parseSession(response) ?: throwResponseError(response)
            AppLogger.info(TAG) { "Login completed successfully" }
            session
        }
    }

    suspend fun getLoginSecurityQuestions(): List<SecurityQuestionOption> {
        cachedSecurityQuestions?.let { return it }
        return securityQuestionsMutex.withLock {
            cachedSecurityQuestions?.let { return@withLock it }
            val response = client.requestPage(
                "/member.php",
                mapOf("action" to "login", "mobile" to "2", "mod" to "logging"),
            )
            val parsed = parseSecurityQuestionsFromLoginPage(response.html)
            if (parsed.isNotEmpty()) {
                cachedSecurityQuestions = parsed
                parsed
            } else {
                DEFAULT_SECURITY_QUESTIONS
            }
        }
    }

    suspend fun getUserProfile(uid: Int, isSelf: Boolean = true): YamiboUserProfile {
        require(uid > 0) { "uid must be a positive integer" }
        if (!isSelf) {
            val mobileResult = request(mapOf("module" to "profile", "uid" to uid.toString()))
            parseMobileProfileError(mobileResult)?.let { throw it }
            val profile = withContext(Dispatchers.Default) { parseMobileProfileResponse(mobileResult, uid) }
            profile?.let { mobileProfile ->
                if (mobileProfile.fields.any { it.label == LAST_VISIT_LABEL } || !client.isAuthenticated.value) {
                    return mobileProfile
                }
                val supplemental = fetchSupplementalHtmlProfile(uid)
                return if (supplemental != null) mergeUserProfiles(mobileProfile, supplemental) else mobileProfile
            }
        }
        val params = buildMap {
            put("do", "profile")
            put("mobile", "2")
            put("mod", "space")
            if (isSelf) put("mycenter", "1")
            put("uid", uid.toString())
        }
        val response = client.requestPage("/home.php", params)
        val htmlProfile = withContext(Dispatchers.Default) {
            parseUserProfilePage(response.html, response.url, uid, requireValidProfile = !isSelf)
        }
        if (isSelf && htmlProfile.fields.none { it.label == LAST_VISIT_LABEL }) {
            val supplemental = fetchSupplementalMobileProfile(uid)
            if (supplemental != null) return mergeUserProfiles(htmlProfile, supplemental)
        }
        return htmlProfile
    }

    private suspend fun fetchSupplementalHtmlProfile(uid: Int): YamiboUserProfile? = try {
        val response = client.requestPage(
            "/home.php",
            mapOf("do" to "profile", "mobile" to "no", "mod" to "space", "uid" to uid.toString()),
        )
        withContext(Dispatchers.Default) {
            parseUserProfilePage(response.html, response.url, uid, requireValidProfile = true)
        }
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        null
    }

    private suspend fun fetchSupplementalMobileProfile(uid: Int): YamiboUserProfile? = try {
        val mobileResult = request(mapOf("module" to "profile", "uid" to uid.toString()))
        if (parseMobileProfileError(mobileResult) != null) null
        else withContext(Dispatchers.Default) { parseMobileProfileResponse(mobileResult, uid) }
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        null
    }

    suspend fun getCurrentSession(forceRefresh: Boolean = false): YamiboSession? {
        if (!forceRefresh) {
            client.getFreshCachedSession(SESSION_CACHE_TTL_MILLIS)?.let { return it.session }
        }
        return client.sessionFetchMutex.withLock {
            if (!forceRefresh) {
                client.getFreshCachedSession(SESSION_CACHE_TTL_MILLIS)?.let { return@withLock it.session }
            }
            val response = request(mapOf("module" to "login"))
            val rawUid = response.variables?.memberUidOrNull()
            val session = parseSession(response)
            when {
                rawUid == 0 -> {
                    if (response.acceptedAuthVersion != null) null else client.getCurrentCachedSession()
                }
                session != null -> {
                    client.getCurrentCachedSession()
                }
                rawUid != null && rawUid > 0 -> {
                    val cached = client.getCurrentCachedSession()
                    if (cached != null && cached.uid == rawUid) {
                        cached
                    } else {
                        invalidResponse("百合会返回了不完整的登录会话信息")
                    }
                }
                else -> invalidResponse("百合会未返回有效的登录会话信息")
            }
        }
    }

    internal suspend fun requireSessionWithFormHash(missingFormHashMessage: String): YamiboSession {
        var session = getCurrentSession(forceRefresh = false)
            ?: throw YamiboApiException(
                YamiboApiErrorCode.SERVER_ERROR,
                "请先登录百合会",
                "not_authenticated",
            )
        if (session.formHash.isBlank()) {
            session = getCurrentSession(forceRefresh = true)
                ?: throw YamiboApiException(
                    YamiboApiErrorCode.SERVER_ERROR,
                    "请先登录百合会",
                    "not_authenticated",
                )
        }
        if (session.formHash.isBlank()) invalidResponse(missingFormHashMessage)
        return session
    }

    private suspend fun fetchSessionForLogout(forceRefresh: Boolean): YamiboSession? {
        if (!forceRefresh) {
            client.getFreshCachedSession(SESSION_CACHE_TTL_MILLIS)?.let { return it.session }
        }
        val response = client.requestMobileApi(
            parameters = mapOf("module" to "login"),
            applyAuthMetadata = false,
        )
        val rawUid = response.variables?.memberUidOrNull()
        val parsed = parseSession(response)
        return when {
            rawUid == 0 -> null
            parsed != null -> parsed
            else -> invalidResponse("百合会未返回有效的登录会话信息")
        }
    }

    suspend fun logout() {
        withContext(NonCancellable) {
            client.withExplicitAuthTransaction {
                var session = fetchSessionForLogout(forceRefresh = false)
                if (session == null) {
                    client.updateCachedSession(null, isExplicitAuthAction = true)
                    AppLogger.debug(TAG) { "Logout skipped because no authenticated session exists" }
                    return@withExplicitAuthTransaction
                }
                if (session.formHash.isEmpty()) {
                    session = fetchSessionForLogout(forceRefresh = true)
                    if (session == null) {
                        client.updateCachedSession(null, isExplicitAuthAction = true)
                        AppLogger.debug(TAG) { "Logout skipped because no authenticated session exists" }
                        return@withExplicitAuthTransaction
                    }
                }
                if (session.formHash.isEmpty()) {
                    throw YamiboApiException(
                        YamiboApiErrorCode.INVALID_RESPONSE,
                        "百合会未返回退出登录所需的校验值",
                    )
                }
                val logoutResponse = request(mapOf("hash" to session.formHash, "mlogout" to "1", "module" to "login"))
                if (logoutResponse.variables?.memberUidOrNull() == 0) {
                    AppLogger.info(TAG) { "Logout completed successfully" }
                    return@withExplicitAuthTransaction
                }
                val verifyResponse = client.requestMobileApi(
                    parameters = mapOf("module" to "login"),
                    applyAuthMetadata = false,
                )
                val verifyUid = verifyResponse.variables?.memberUidOrNull()
                when {
                    verifyUid == 0 -> {
                        client.updateCachedSession(null, isExplicitAuthAction = true)
                        AppLogger.info(TAG) { "Logout completed successfully" }
                    }
                    verifyUid != null && verifyUid > 0 -> {
                        throw YamiboApiException(YamiboApiErrorCode.SERVER_ERROR, "退出登录失败")
                    }
                    else -> invalidResponse("百合会未返回有效的退出登录校验结果")
                }
            }
        }
    }

    private suspend fun request(
        parameters: Map<String, String>,
        form: Map<String, String>? = null,
    ): DiscuzResponse = client.requestMobileApi(parameters, form)

    private companion object {
        const val TAG = "Authentication"
        const val SESSION_CACHE_TTL_MILLIS = 120_000L
    }
}

fun parseSession(response: DiscuzResponse): YamiboSession? {
    val variables = response.variables ?: return null
    val uid = variables.memberUidOrNull() ?: return null
    val username = variables.stringOrNull("member_username").orEmpty()
    if (uid <= 0 || username.isEmpty()) return null
    return YamiboSession(
        avatarUrl = variables.stringOrNull("member_avatar").orEmpty(),
        formHash = variables.stringOrNull("formhash").orEmpty(),
        groupId = variables.stringOrNull("groupid")?.toIntOrNull() ?: 0,
        readAccess = variables.stringOrNull("readaccess")?.toIntOrNull() ?: 0,
        uid = uid,
        username = username,
    )
}

fun parseSecurityQuestionsFromLoginPage(html: String): List<SecurityQuestionOption> {
    val select = Regex(
        """<select\b[^>]*\bname=["']questionid["'][^>]*>([\s\S]*?)</select>""",
        RegexOption.IGNORE_CASE,
    ).find(html)?.groupValues?.get(1) ?: return emptyList()
    return Regex(
        """<option\b[^>]*\bvalue=["']?(\d+)["']?[^>]*>([\s\S]*?)</option>""",
        setOf(RegexOption.IGNORE_CASE),
    ).findAll(select).mapNotNull { match ->
        val id = match.groupValues[1].toIntOrNull() ?: return@mapNotNull null
        val label = decodeHtmlText(match.groupValues[2].replace(HTML_TAG, ""))
        if (id >= 0 && label.isNotEmpty()) SecurityQuestionOption(id, label) else null
    }.toList()
}

fun parseUserProfilePage(
    html: String,
    responseUrl: String,
    uid: Int,
    requireValidProfile: Boolean = false,
): YamiboUserProfile {
    if (isLoginPage(html, responseUrl)) {
        throw YamiboApiException(YamiboApiErrorCode.SERVER_ERROR, "请先登录百合会", "not_authenticated")
    }
    parseProfilePageError(html)?.let { throw it }
    if (requireValidProfile && !matchesRequestedProfileUid(html, responseUrl, uid)) {
        throw YamiboApiException(YamiboApiErrorCode.INVALID_RESPONSE, "无法解析该用户资料")
    }
    val displayName = parseProfileDisplayName(html)
    val fields = parseProfileFields(html)
    if (requireValidProfile && displayName == null && fields.isEmpty()) {
        throw YamiboApiException(YamiboApiErrorCode.INVALID_RESPONSE, "无法解析该用户资料")
    }
    return YamiboUserProfile(
        avatarUrl = parseProfileAvatarUrl(html, uid),
        displayName = displayName,
        fields = fields,
        profileUrl = responseUrl,
        uid = uid,
    )
}

private fun matchesRequestedProfileUid(html: String, responseUrl: String, uid: Int): Boolean {
    val expected = uid.toString()
    val urlUid = extractProfileUidFromUrl(responseUrl)
    if (urlUid != null && urlUid != uid) return false
    val hasExplicitOtherAvatar = Regex(
        """avatar\.php\?[^"']*?\buid=(\d+)""",
        RegexOption.IGNORE_CASE,
    ).findAll(html).mapNotNull { it.groupValues[1].toIntOrNull() }.toSet().let { uids ->
        uids.isNotEmpty() && uid !in uids
    }
    if (hasExplicitOtherAvatar) return false
    if (urlUid == uid) return true
    val staticPath = Regex.escape(URI(yamiboAvatarUrl(uid)).path)
    return Regex("""$staticPath|\bspace-uid-$expected\.html|avatar\.php\?[^"']*?\buid=$expected(?:\D|$)""", RegexOption.IGNORE_CASE)
        .containsMatchIn(html)
}

private fun extractProfileUidFromUrl(responseUrl: String): Int? {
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

private fun parseProfilePageError(html: String): YamiboApiException? {
    val messageBlock = Regex(
        """<div\b[^>]*id=["']messagetext["'][^>]*>([\s\S]*?)</div>|<div\b[^>]*class=["'][^"']*\balert_error\b[^"']*["'][^>]*>([\s\S]*?)</div>""",
        RegexOption.IGNORE_CASE,
    ).find(html)?.let { match ->
        htmlText(match.groupValues[1].ifEmpty { match.groupValues[2] })
    }?.takeIf(String::isNotEmpty) ?: return null
    return when {
        "登录" in messageBlock ->
            YamiboApiException(YamiboApiErrorCode.SERVER_ERROR, "请先登录百合会", "not_authenticated")
        "不存在" in messageBlock ->
            YamiboApiException(YamiboApiErrorCode.SERVER_ERROR, "该用户不存在", "space_does_not_exist")
        "权限" in messageBlock || "隐私" in messageBlock ->
            YamiboApiException(YamiboApiErrorCode.SERVER_ERROR, "暂无权限查看该用户资料", "nopermission")
        else ->
            YamiboApiException(YamiboApiErrorCode.SERVER_ERROR, messageBlock)
    }
}

internal fun parseMobileProfileError(response: DiscuzResponse): YamiboApiException? {
    val code = response.message?.code?.lowercase().orEmpty()
    return when {
        code == "to_login" || code == "login_before_enter_home" ->
            YamiboApiException(YamiboApiErrorCode.SERVER_ERROR, "请先登录百合会", "not_authenticated")
        code == "space_does_not_exist" ->
            YamiboApiException(YamiboApiErrorCode.SERVER_ERROR, "该用户不存在", code)
        code == "no_privilege_viewspace" || code == "nopermission" ->
            YamiboApiException(YamiboApiErrorCode.SERVER_ERROR, "暂无权限查看该用户资料", code)
        else -> null
    }
}

internal fun parseMobileProfileResponse(response: DiscuzResponse, uid: Int): YamiboUserProfile? {
    val variables = response.variables ?: return null
    val space = variables.optJSONObject("space") ?: return null
    val spaceUid = space.opt("uid")?.toString()?.trim()?.toIntOrNull()
    if (spaceUid == null || spaceUid != uid) return null
    val username = space.stringOrNull("username")?.trim()?.takeIf(String::isNotEmpty)
    val fields = mutableListOf<YamiboProfileField>()
    val seen = mutableSetOf<Pair<String, String>>()
    fun addField(label: String, rawValue: String?) {
        val cleanedLabel = label.trim()
        val cleanedValue = rawValue?.let(::htmlText)?.trim().orEmpty()
        if (cleanedLabel.isEmpty() || cleanedValue.isEmpty() || cleanedValue == "0" && cleanedLabel == "在线时间") return
        if (seen.add(cleanedLabel to cleanedValue)) {
            fields += YamiboProfileField(cleanedLabel, cleanedValue)
        }
    }

    val groupTitle = space.optJSONObject("group")?.stringOrNull("grouptitle")
        ?: space.optJSONObject("admingroup")?.stringOrNull("grouptitle")
    val status = space.optJSONObject("status")
    addField("用户组", groupTitle)
    addField("自定义头衔", space.scalarText("customstatus"))
    addField("积分", space.scalarText("credits"))
    addField("主题", space.scalarText("threads"))
    addField("回帖", space.scalarText("posts"))
    addField("好友", space.scalarText("friends"))

    val extCredits = variables.optJSONObject("extcredits")
    if (extCredits != null) {
        for (index in 1..8) {
            val meta = extCredits.optJSONObject(index.toString()) ?: continue
            val title = meta.stringOrNull("title")?.let(::htmlText)?.takeIf(String::isNotEmpty) ?: continue
            val amount = space.scalarText("extcredits$index") ?: continue
            val unit = meta.stringOrNull("unit")?.let(::htmlText).orEmpty()
            addField(title, if (unit.isNotEmpty()) "$amount $unit" else amount)
        }
    }

    addField("注册时间", formatProfileTimeValue(space.scalarText("regdate")))
    addField(
        LAST_VISIT_LABEL,
        formatProfileTimeValue(space.scalarText("lastvisit"))
            ?: formatProfileTimeValue(status?.scalarText("lastvisit")),
    )
    addField(
        "最后活动",
        formatProfileTimeValue(space.scalarText("lastactivity"))
            ?: formatProfileTimeValue(status?.scalarText("lastactivity")),
    )
    addField(
        "最后发表",
        formatProfileTimeValue(space.scalarText("lastpost"))
            ?: formatProfileTimeValue(status?.scalarText("lastpost")),
    )
    space.scalarText("oltime")?.toIntOrNull()?.takeIf { it > 0 }?.let { hours ->
        addField("在线时间", "$hours 小时")
    }
    addField("个人签名", space.stringOrNull("sightml"))

    if (username == null && fields.isEmpty()) return null
    return YamiboUserProfile(
        avatarUrl = yamiboAvatarUrl(uid),
        displayName = username,
        fields = fields,
        profileUrl = "$YAMIBO_ORIGIN/home.php?mod=space&uid=$uid",
        uid = uid,
    )
}

internal fun formatProfileTimeValue(
    raw: String?,
    zoneId: ZoneId = ZoneId.systemDefault(),
): String? {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isEmpty() || trimmed == "0") return null
    val epochSeconds = trimmed.toLongOrNull()
    if (epochSeconds != null && epochSeconds >= 946_684_800L && epochSeconds <= 4_102_444_800L) {
        return Instant.ofEpochSecond(epochSeconds).atZone(zoneId).format(PROFILE_TIME_FORMATTER)
    }
    return trimmed
}

private val PROFILE_TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
private const val LAST_VISIT_LABEL = "最后访问"

internal fun mergeUserProfiles(
    primary: YamiboUserProfile,
    supplemental: YamiboUserProfile,
): YamiboUserProfile {
    val existingLabels = primary.fields.mapTo(mutableSetOf()) { it.label.trim() }
    val mergedFields = buildList {
        addAll(primary.fields)
        supplemental.fields.forEach { field ->
            if (field.label.trim() !in existingLabels) {
                existingLabels += field.label.trim()
                add(field)
            }
        }
    }
    return primary.copy(
        displayName = primary.displayName?.takeIf(String::isNotBlank) ?: supplemental.displayName,
        fields = mergedFields,
    )
}

private fun JSONObject.scalarText(key: String): String? =
    opt(key)?.takeUnless { it === JSONObject.NULL }?.toString()?.trim()?.takeIf(String::isNotEmpty)

private fun throwResponseError(response: DiscuzResponse): Nothing {
    val serverCode = response.message?.code?.takeIf(String::isNotEmpty)
        ?: response.error
        ?: "unknown_error"
    val message = when {
        serverCode == "login_invalid" -> "账号或密码错误"
        serverCode == "login_question_empty" -> "请输入安全提问答案"
        serverCode == "login_question_invalid" -> "安全提问答案错误"
        serverCode == "login_strike" -> "登录失败次数过多，请稍后再试"
        serverCode == "login_seccheck2" || "seccode" in serverCode || "secqaa" in serverCode ->
            "网站要求进行额外安全验证"
        else -> "百合会登录服务返回了错误"
    }
    throw YamiboApiException(YamiboApiErrorCode.SERVER_ERROR, message, serverCode)
}

private fun decodeHtmlText(value: String): String = value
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

private fun htmlText(value: String): String = decodeHtmlText(
    value.replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
        .replace(HTML_TAG, "")
        .replace("\r", ""),
).replace(Regex("""[ \t]+\n"""), "\n")
    .replace(Regex("""\n[ \t]+"""), "\n")
    .replace(Regex("""\s+"""), " ")
    .trim()

private fun isLoginPage(html: String, responseUrl: String): Boolean {
    val uriMatch = runCatching {
        val uri = URI(responseUrl)
        uri.path.endsWith("/member.php") && uri.query.orEmpty().split('&').any { it == "mod=logging" }
    }.getOrDefault(false)
    return uriMatch || Regex("""\bpg_logging\b""", RegexOption.IGNORE_CASE).containsMatchIn(html) ||
        Regex("""<form\b[^>]*\bid=["']loginform["']""", RegexOption.IGNORE_CASE).containsMatchIn(html)
}

private fun parseProfileFields(html: String): List<YamiboProfileField> {
    val patterns = listOf(
        """<li\b[^>]*>\s*<em\b[^>]*>([\s\S]*?)</em>\s*([\s\S]*?)</li>""",
        """<li\b[^>]*>\s*<span\b[^>]*>([\s\S]*?)</span>\s*([\s\S]*?)</li>""",
        """<p\b[^>]*>\s*<em\b[^>]*>([\s\S]*?)</em>\s*([\s\S]*?)</p>""",
        """<tr\b[^>]*>\s*<th\b[^>]*>([\s\S]*?)</th>\s*<td\b[^>]*>([\s\S]*?)</td>\s*</tr>""",
        """<tr\b[^>]*>\s*<td\b[^>]*>([\s\S]*?)</td>\s*<td\b[^>]*>([\s\S]*?)</td>\s*</tr>""",
    )
    val ignored = setOf("首页", "收藏", "消息", "我的", "登录", "确定", "不用了")
    val seen = mutableSetOf<Pair<String, String>>()
    return patterns.flatMap { pattern ->
        Regex(pattern, RegexOption.IGNORE_CASE).findAll(html).mapNotNull { match ->
            val label = htmlText(match.groupValues[1]).replace(Regex("""[：:]\s*$"""), "").trim()
            val value = htmlText(match.groupValues[2])
            val pair = label to value
            if (label.isEmpty() || value.isEmpty() || label == value || label.length > 32 ||
                value.length > 160 || label in ignored || !seen.add(pair)
            ) null else YamiboProfileField(label, value)
        }.toList()
    }
}

private fun parseProfileDisplayName(html: String): String? {
    val patterns = listOf(
        """<div\b[^>]*class=["'][^"']*\b(?:user|profile|space)[^"']*(?:name|info|hd|header)[^"']*["'][^>]*>[\s\S]*?<h[123]\b[^>]*>([\s\S]*?)</h[123]>""",
        """<h[123]\b[^>]*>([\s\S]*?)(?:的个人资料|个人资料)?</h[123]>""",
        """<title>([\s\S]*?)</title>""",
    )
    return patterns.firstNotNullOfOrNull { pattern ->
        val raw = Regex(pattern, RegexOption.IGNORE_CASE).find(html)?.groupValues?.get(1)
            ?: return@firstNotNullOfOrNull null
        htmlText(raw)
            .replace(Regex("""\s*-\s*百合会[\s\S]*$"""), "")
            .replace(Regex("""\s*的个人资料\s*$"""), "")
            .replace(Regex("""^个人资料\s*[-_]\s*"""), "")
            .trim()
            .takeIf { it.isNotEmpty() && it != "登录" }
    }
}

private fun parseProfileAvatarUrl(html: String, uid: Int): String {
    val staticPath = Regex.escape(URI(yamiboAvatarUrl(uid)).path)
    val staticAvatar = Regex(
        """<img\b[^>]*\bsrc=["']([^"']*$staticPath(?:\?[^"']*)?)["'][^>]*>""",
        RegexOption.IGNORE_CASE,
    ).find(html)?.groupValues?.get(1)
    if (staticAvatar != null) return normalizeSiteUrl(staticAvatar)
    val uidPattern = Regex.escape(uid.toString())
    val exact = Regex(
        """<img\b[^>]*\bsrc=["']([^"']*avatar\.php\?[^"']*uid=$uidPattern[^"']*)["'][^>]*>""",
        RegexOption.IGNORE_CASE,
    ).find(html)?.groupValues?.get(1)
    val any = exact ?: Regex(
        """<img\b[^>]*\bsrc=["']([^"']*avatar\.php\?[^"']*)["'][^>]*>""",
        RegexOption.IGNORE_CASE,
    ).find(html)?.groupValues?.get(1)
    return any?.let(::normalizeSiteUrl) ?: "$YAMIBO_ORIGIN/uc_server/avatar.php?uid=$uid&size=small"
}

private fun normalizeSiteUrl(raw: String): String {
    val value = decodeHtmlText(raw.trim())
    if (value.startsWith("//")) return "https:$value"
    return URI("$YAMIBO_ORIGIN/").resolve(value).toString()
}

private val HTML_TAG = Regex("""<[^>]*>""")
