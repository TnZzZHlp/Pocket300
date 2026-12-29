package com.yamibo.pocket300.api

import androidx.collection.IntObjectMap
import androidx.collection.MutableIntObjectMap
import androidx.collection.emptyIntObjectMap
import androidx.compose.runtime.Immutable
import java.util.Locale
import kotlinx.coroutines.CancellationException

import com.yamibo.pocket300.logging.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import kotlin.math.ceil

data class GetThreadPostsInput(
    val threadId: Int,
    val page: Int = 1,
    val authorId: Int? = null,
)

data class VoteInPollInput(
    val forumId: Int,
    val optionIds: List<Int>,
    val threadId: Int,
)

data class ReplyToThreadInput(
    val forumId: Int,
    val threadId: Int,
    val message: String,
    val attachmentIds: List<Int> = emptyList(),
    val quotePostId: Int? = null,
)

data class CreateThreadInput(
    val forumId: Int,
    val subject: String,
    val message: String,
    val typeId: Int? = null,
    val attachmentIds: List<Int> = emptyList(),
    val expectedAuthorUid: Int? = null,
)

data class YamiboCreateThreadResult(
    val threadId: Int?,
    val pendingModeration: Boolean,
)

data class ForumPostPermission(
    val canPost: Boolean,
    val requireThreadType: Boolean,
    val reason: String? = null,
)

data class EditablePostForm(
    val forumId: Int,
    val threadId: Int,
    val postId: Int,
    val formHash: String,
    val postTime: String,
    val isOriginalPost: Boolean,
    val subject: String,
    val message: String,
    val typeId: Int? = null,
)

data class EditPostInput(
    val forumId: Int,
    val threadId: Int,
    val postId: Int,
    val formHash: String,
    val postTime: String,
    val isOriginalPost: Boolean,
    val subject: String,
    val message: String,
    val typeId: Int? = null,
    val attachmentIds: List<Int> = emptyList(),
)

internal data class DiscuzQuoteMetadata(
    val repPid: String,
    val repPost: String,
    val noticeAuthor: String = "",
    val noticeTrimStr: String = "",
    val noticeAuthorMsg: String = "",
)

data class CommentOnPostInput(
    val forumId: Int,
    val threadId: Int,
    val postId: Int,
    val message: String,
)

data class YamiboReplyResult(
    val pendingModeration: Boolean,
    val postId: Int,
    val threadId: Int,
)

@Immutable
data class YamiboPostAuthor(
    val avatarUrl: String?,
    val id: Int?,
    val name: String,
)

@Immutable
data class YamiboPostComment(
    val author: YamiboPostAuthor,
    val message: String,
)

@Immutable
data class YamiboPostAttachment(
    val isImage: Boolean,
    val url: String,
    val filename: String = "",
    val sizeText: String = "",
    val downloads: Int = 0,
)

@Immutable
data class YamiboPostRating(
    val creditName: String,
    val createdAtText: String,
    val reason: String,
    val score: Int,
    val unit: String,
    val userId: Int,
    val username: String,
)

@Immutable
data class YamiboPostRatingOption(
    val creditId: Int,
    val creditName: String,
    val minScore: Int,
    val maxScore: Int,
    val remainingToday: Int,
)

@Immutable
data class YamiboPostRatingForm(
    val threadId: Int,
    val postId: Int,
    val formHash: String,
    val referer: String,
    val options: List<YamiboPostRatingOption>,
    val reasonSuggestions: List<String>,
    val sendReasonPmByDefault: Boolean,
    val sendReasonPmLocked: Boolean,
)

@Immutable
data class YamiboPost(
    val attachments: List<YamiboPostAttachment>,
    val author: YamiboPostAuthor,
    val comments: List<YamiboPostComment>,
    val createdAtText: String,
    /** Discuz-rendered, untrusted HTML. Render only with a restrictive HTML policy. */
    val html: String,
    val hasAttachment: Boolean,
    val id: Int,
    val isOriginalPost: Boolean,
    val number: Int,
    val position: Int,
    val ratingCount: Int,
    val threadId: Int,
)

@Immutable
data class YamiboPollOption(
    val color: String?,
    val id: Int,
    val percentage: Double,
    val text: String,
    val voteCount: Int,
)

@Immutable
data class YamiboThreadPoll(
    val canVote: Boolean,
    val expiresAt: Long?,
    val maxChoices: Int,
    val multiple: Boolean,
    val options: List<YamiboPollOption>,
    val resultsHiddenUntilVote: Boolean,
    val voterCount: Int,
)

@Immutable
data class YamiboThreadDetails(
    val author: YamiboPostAuthor,
    val forumId: Int,
    val heat: Int,
    val hasAttachment: Boolean,
    val id: Int,
    val isClosed: Boolean,
    val lastPostAtText: String,
    val price: Int,
    val replyCount: Int,
    val subject: String,
    val viewCount: Int,
    val webUrl: String,
)

@Immutable
data class YamiboThreadPostsPagination(
    val hasNextPage: Boolean,
    val page: Int,
    val pageSize: Int,
    val totalPages: Int,
    val totalPosts: Int,
)

@Immutable
data class YamiboThreadPostsPage(
    val canComment: Boolean,
    val pagination: YamiboThreadPostsPagination,
    val poll: YamiboThreadPoll?,
    val posts: List<YamiboPost>,
    val thread: YamiboThreadDetails,
)

class YamiboPostsApi(private val client: YamiboClient) {
    private data class ThreadPostsCacheKey(
        val authVersion: Long,
        val input: GetThreadPostsInput,
    )

    private data class PostRatingsCacheKey(
        val authVersion: Long,
        val threadId: Int,
        val postId: Int,
    )

    private val threadPostsCache = ApiTtlLruCache<ThreadPostsCacheKey, YamiboThreadPostsPage>(
        maxEntries = THREAD_POSTS_CACHE_SIZE,
        ttlMillis = THREAD_POSTS_CACHE_TTL_MILLIS,
        clockMillis = client.clockMillis,
    )

    private val postRatingsCache = ApiTtlLruCache<PostRatingsCacheKey, List<YamiboPostRating>>(
        maxEntries = POST_RATINGS_CACHE_SIZE,
        ttlMillis = POST_RATINGS_CACHE_TTL_MILLIS,
        clockMillis = client.clockMillis,
    )

    private val postPageCache = ApiTtlLruCache<Pair<Int, Int>, Int>(
        maxEntries = POST_PAGE_CACHE_SIZE,
        ttlMillis = POST_PAGE_CACHE_TTL_MILLIS,
        clockMillis = client.clockMillis,
    )

    private val smileyCache = ApiTtlLruCache<Unit, List<List<YamiboSmiley>>>(
        maxEntries = 1,
        ttlMillis = 24 * 60 * 60 * 1_000L,
        clockMillis = client.clockMillis,
    )

    internal suspend fun getSmileyGroups(): List<List<YamiboSmiley>> = smileyCache.getOrFetch(
        lockKey = Unit,
        keyProvider = { Unit },
        forceRefresh = false,
    ) {
        val response = client.requestMobileApi(mapOf("module" to "smiley"))
        parseSmileyGroups(response.variables)
    }

    internal suspend fun getReplyUploadPermission(forumId: Int): ReplyUploadPermission {
        require(forumId > 0)
        val response = client.requestMobileApi(mapOf("module" to "checkpost", "fid" to forumId.toString()))
        return parseReplyUploadPermission(response.variables)
    }

    internal suspend fun uploadReplyImage(
        permission: ReplyUploadPermission,
        bytes: ByteArray,
        filename: String,
        mediaType: String,
    ): YamiboReplyImage {
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("uid", permission.uid.toString())
            .addFormDataPart("hash", permission.hash)
            .addFormDataPart("Filedata", filename, bytes.toRequestBody(mediaType.toMediaType()))
            .build()
        val result = client.requestMobileMultipart(
            mapOf("module" to "forumupload", "operation" to "upload", "type" to "image", "simple" to "2"),
            body,
        )
        return parseReplyImageUpload(result)
    }

    internal suspend fun uploadReplyImage(
        forumId: Int,
        bytes: ByteArray,
        filename: String,
        mediaType: String,
    ): YamiboReplyImage = uploadReplyImage(
        permission = getReplyUploadPermission(forumId),
        bytes = bytes,
        filename = filename,
        mediaType = mediaType,
    )

    suspend fun getThreadPosts(
        input: GetThreadPostsInput,
        forceRefresh: Boolean = false,
    ): YamiboThreadPostsPage {
        require(input.threadId > 0) { "threadId must be a positive integer" }
        require(input.page > 0) { "page must be a positive integer" }
        require(input.authorId == null || input.authorId > 0) { "authorId must be a positive integer" }
        return threadPostsCache.getOrFetch(
            lockKey = input,
            keyProvider = { ThreadPostsCacheKey(client.authVersion, input) },
            forceRefresh = forceRefresh,
        ) {
            val response = client.requestMobileApi(
                threadPostsParameters(input),
            )
            val serverCode = response.message?.code?.takeIf(String::isNotBlank) ?: response.error
            if (serverCode != null) {
                val denied = serverCode in setOf("thread_nonexistence", "viewperm_none_nopermission", "group_nopermission")
                throw YamiboApiException(
                    YamiboApiErrorCode.SERVER_ERROR,
                    if (denied) "主题不存在或当前账号无权访问" else {
                        response.message?.message?.takeIf(String::isNotBlank) ?: "百合会主题服务返回了错误"
                    },
                    serverCode,
                )
            }
            withContext(Dispatchers.Default) {
                parseThreadPosts(
                    response.variables ?: invalidResponse("百合会未返回主题楼层数据"),
                    input.page,
                    input.authorId,
                )
            }
        }
    }

    fun invalidateThreadCache(threadId: Int) {
        threadPostsCache.invalidateWhere { it.input.threadId == threadId }
    }

    suspend fun replyToThread(input: ReplyToThreadInput): YamiboReplyResult {
        require(input.forumId > 0) { "forumId must be a positive integer" }
        require(input.threadId > 0) { "threadId must be a positive integer" }
        input.quotePostId?.let { require(it > 0) { "quotePostId must be a positive integer" } }
        val message = input.message.trim()
        require(message.isNotEmpty()) { "message must not be blank" }

        val session = YamiboAuthApi(client).requireSessionWithFormHash("百合会未返回回帖所需的校验值")
        val quoteMetadata = input.quotePostId?.let { postId ->
            fetchQuoteMetadata(
                forumId = input.forumId,
                threadId = input.threadId,
                postId = postId,
            )
        }

        val response = client.requestMobileApi(
            parameters = replyToThreadParameters(input),
            form = replyToThreadForm(
                formHash = session.formHash,
                message = message,
                attachmentIds = input.attachmentIds,
                quote = quoteMetadata,
            ),
        )
        val result = parseReplyResult(response, input.threadId)
        invalidateThreadCache(input.threadId)
        AppLogger.info(TAG) {
            "Reply submitted for thread ${input.threadId}; quotePostId=${input.quotePostId}; pendingModeration=${result.pendingModeration}"
        }
        return result
    }

    suspend fun checkNewThreadPermission(forumId: Int): ForumPostPermission {
        require(forumId > 0) { "forumId must be a positive integer" }
        val response = client.requestMobileApi(
            mapOf(
                "module" to "checkpost",
                "fid" to forumId.toString(),
            ),
        )
        return parseForumPostPermission(response)
    }

    suspend fun createThread(input: CreateThreadInput): YamiboCreateThreadResult {
        require(input.forumId > 0) { "forumId must be a positive integer" }
        val subject = input.subject.trim()
        val message = input.message.trim()
        require(subject.isNotEmpty()) { "subject must not be blank" }
        require(message.isNotEmpty()) { "message must not be blank" }
        input.typeId?.let { require(it > 0) { "typeId must be a positive integer" } }

        return client.authMutationMutex.withLock {
            val session = YamiboAuthApi(client).requireSessionWithFormHash("百合会未返回发帖所需的校验值")
            if (input.expectedAuthorUid != null && session.uid != input.expectedAuthorUid) {
                throw YamiboApiException(
                    YamiboApiErrorCode.SERVER_ERROR,
                    "登录状态已变化，请重新确认后再发帖",
                    serverCode = "auth_changed",
                )
            }
            val response = client.requestMobileApi(
                parameters = createThreadParameters(input),
                form = createThreadForm(
                    formHash = session.formHash,
                    subject = subject,
                    message = message,
                    typeId = input.typeId,
                    attachmentIds = input.attachmentIds,
                ),
                expectedUid = input.expectedAuthorUid,
            )
            val result = parseCreateThreadResult(response)
            AppLogger.info(TAG) {
                "New thread submitted in forum ${input.forumId}; threadId=${result.threadId}; pendingModeration=${result.pendingModeration}"
            }
            result
        }
    }

    suspend fun getEditablePostForm(
        forumId: Int,
        threadId: Int,
        postId: Int,
        isOriginalPost: Boolean,
    ): EditablePostForm {
        require(forumId > 0) { "forumId must be a positive integer" }
        require(threadId > 0) { "threadId must be a positive integer" }
        require(postId > 0) { "postId must be a positive integer" }
        val response = client.requestPage(
            "/forum.php",
            mapOf(
                "mod" to "post",
                "action" to "edit",
                "fid" to forumId.toString(),
                "tid" to threadId.toString(),
                "pid" to postId.toString(),
                "mobile" to "2",
            ),
        )
        return parseEditablePostForm(
            html = response.html,
            responseUrl = response.url,
            forumId = forumId,
            threadId = threadId,
            postId = postId,
            isOriginalPost = isOriginalPost,
        )
    }

    suspend fun editPost(input: EditPostInput) {
        require(input.forumId > 0) { "forumId must be a positive integer" }
        require(input.threadId > 0) { "threadId must be a positive integer" }
        require(input.postId > 0) { "postId must be a positive integer" }
        require(input.formHash.isNotBlank()) { "formHash must not be blank" }
        val message = input.message.trim()
        require(message.isNotEmpty()) { "message must not be blank" }
        val subject = input.subject.trim()
        if (input.isOriginalPost) {
            require(subject.isNotEmpty()) { "subject must not be blank for original post" }
        }

        val response = client.requestPage(
            path = "/forum.php",
            parameters = mapOf(
                "mod" to "post",
                "action" to "edit",
                "editsubmit" to "yes",
                "fid" to input.forumId.toString(),
                "tid" to input.threadId.toString(),
                "pid" to input.postId.toString(),
                "mobile" to "2",
            ),
            form = buildEditPostForm(input.copy(subject = subject, message = message)),
        )
        validateEditPostResponse(response.html, response.url, input.threadId)
        invalidateThreadCache(input.threadId)
        AppLogger.info(TAG) { "Edited post ${input.postId} in thread ${input.threadId}" }
    }

    private suspend fun fetchQuoteMetadata(
        forumId: Int,
        threadId: Int,
        postId: Int,
    ): DiscuzQuoteMetadata {
        val page = client.requestPage(
            "/forum.php",
            mapOf(
                "mod" to "post",
                "action" to "reply",
                "fid" to forumId.toString(),
                "tid" to threadId.toString(),
                "repquote" to postId.toString(),
                "mobile" to "2",
            ),
        )
        return parseDiscuzQuoteMetadata(page.html, postId)
    }

    suspend fun commentOnPost(input: CommentOnPostInput) {
        require(input.forumId > 0) { "forumId must be a positive integer" }
        require(input.threadId > 0) { "threadId must be a positive integer" }
        require(input.postId > 0) { "postId must be a positive integer" }
        val message = input.message.trim()
        require(message.isNotEmpty()) { "message must not be blank" }
        require(message.length <= POST_COMMENT_MAX_LENGTH) {
            "message must not exceed $POST_COMMENT_MAX_LENGTH characters"
        }

        val session = YamiboAuthApi(client).requireSessionWithFormHash("百合会未返回点评所需的校验值")

        val response = client.requestMobileApi(
            parameters = commentOnPostParameters(input),
            form = commentOnPostForm(session.formHash, message),
        )
        parseCommentResult(response, input.threadId, input.postId)
        invalidateThreadCache(input.threadId)
        AppLogger.info(TAG) { "Comment submitted for thread ${input.threadId}, post ${input.postId}" }
    }

    suspend fun getPostComments(threadId: Int, postId: Int): List<YamiboPostComment> {
        return getPost(threadId, postId).comments
    }

    suspend fun getPost(threadId: Int, postId: Int): YamiboPost {
        require(threadId > 0) { "threadId must be a positive integer" }
        require(postId > 0) { "postId must be a positive integer" }
        val response = client.requestMobileApi(
            targetPostParameters(threadId, postId),
        )
        val serverCode = response.message?.code?.takeIf(String::isNotBlank) ?: response.error
        if (serverCode != null) {
            throw YamiboApiException(
                YamiboApiErrorCode.SERVER_ERROR,
                response.message?.message?.takeIf(String::isNotBlank)
                    ?: "百合会未能刷新楼层",
                serverCode,
            )
        }
        return parsePostForTarget(
            response.variables ?: invalidResponse("百合会未返回目标楼层数据"),
            threadId,
            postId,
        )
    }

    suspend fun voteInPoll(input: VoteInPollInput) {
        require(input.forumId > 0) { "forumId must be a positive integer" }
        require(input.threadId > 0) { "threadId must be a positive integer" }
        require(input.optionIds.isNotEmpty()) { "optionIds must not be empty" }
        require(input.optionIds.all { it > 0 }) { "optionIds must contain positive integers" }
        require(input.optionIds.distinct().size == input.optionIds.size) {
            "optionIds must not contain duplicates"
        }

        val session = YamiboAuthApi(client).requireSessionWithFormHash("百合会未返回投票所需的校验值")

        val response = client.requestPage(
            path = "/forum.php",
            parameters = pollVoteParameters(input),
            formFields = pollVoteForm(session.formHash, input.optionIds),
        )
        requireSuccessfulPollVote(response, input.threadId)
        invalidateThreadCache(input.threadId)
    }

    suspend fun getPostRatings(
        threadId: Int,
        postId: Int,
        forceRefresh: Boolean = false,
    ): List<YamiboPostRating> {
        require(threadId > 0) { "threadId must be a positive integer" }
        require(postId > 0) { "postId must be a positive integer" }
        val operationAuthVersion = client.authVersion
        return postRatingsCache.getOrFetch(
            lockKey = threadId to postId,
            keyProvider = {
                val version = client.authVersion
                if (!client.isAuthVersionValid(operationAuthVersion, allowColdStartContinuation = true)) {
                    throw YamiboApiException(
                        YamiboApiErrorCode.SERVER_ERROR,
                        "登录状态已变化，请重试",
                        serverCode = "auth_changed",
                    )
                }
                PostRatingsCacheKey(version, threadId, postId)
            },
            forceRefresh = forceRefresh,
        ) {
            val response = client.requestPage(
                path = "/forum.php",
                parameters = mapOf(
                    "action" to "viewratings",
                    "mod" to "misc",
                    "pid" to postId.toString(),
                    "tid" to threadId.toString(),
                ),
            )
            withContext(Dispatchers.Default) {
                parsePostRatings(response.html)
            }
        }
    }

    suspend fun getPostRatingForm(threadId: Int, postId: Int): YamiboPostRatingForm {
        require(threadId > 0) { "threadId must be a positive integer" }
        require(postId > 0) { "postId must be a positive integer" }
        val response = client.requestPage(
            path = "/forum.php",
            parameters = postRatingFormParameters(threadId, postId),
        )
        return parsePostRatingForm(response.html, threadId, postId)
    }

    suspend fun ratePost(
        form: YamiboPostRatingForm,
        scores: Map<Int, Int>,
        reason: String,
        sendReasonPm: Boolean,
    ) {
        validatePostRating(form, scores, reason, sendReasonPm)
        val response = client.requestPage(
            path = "/forum.php",
            parameters = postRatingSubmitParameters(),
            form = postRatingSubmitForm(form, scores, reason, sendReasonPm),
        )
        parsePostRatingSubmitResult(
            responseHtml = response.html,
            expectedThreadId = form.threadId,
            expectedPostId = form.postId,
        )
        invalidateThreadCache(form.threadId)
        postRatingsCache.invalidateWhere { it.threadId == form.threadId && it.postId == form.postId }
        AppLogger.info(TAG) {
            "Rating submitted for thread ${form.threadId}, post ${form.postId}"
        }
    }

    suspend fun findPostPage(threadId: Int, postId: Int): Int? {
        require(threadId > 0) { "threadId must be a positive integer" }
        require(postId > 0) { "postId must be a positive integer" }
        val cacheKey = threadId to postId
        postPageCache.peek(cacheKey)?.let { return it }
        val response = client.requestPage(
            path = "/forum.php",
            parameters = mapOf(
                "mod" to "redirect",
                "goto" to "findpost",
                "ptid" to threadId.toString(),
                "pid" to postId.toString(),
            ),
        )
        return parsePostPageUrl(response.url, threadId)?.also { page ->
            postPageCache.put(cacheKey, page)
        }
    }

    private companion object {
        const val TAG = "Posts"
        const val THREAD_POSTS_CACHE_SIZE = 32
        const val THREAD_POSTS_CACHE_TTL_MILLIS = 45_000L
        const val POST_RATINGS_CACHE_SIZE = 32
        const val POST_RATINGS_CACHE_TTL_MILLIS = 60_000L
        const val POST_PAGE_CACHE_SIZE = 64
        const val POST_PAGE_CACHE_TTL_MILLIS = 600_000L
    }
}

internal fun threadPostsParameters(input: GetThreadPostsInput): Map<String, String> = buildMap {
    put("module", "viewthread")
    put("page", input.page.toString())
    put("tid", input.threadId.toString())
    input.authorId?.let { put("authorid", it.toString()) }
}

internal fun pollVoteParameters(input: VoteInPollInput): Map<String, String> = mapOf(
    "action" to "votepoll",
    "fid" to input.forumId.toString(),
    "mobile" to "2",
    "mod" to "misc",
    "pollsubmit" to "yes",
    "quickforward" to "yes",
    "tid" to input.threadId.toString(),
)

internal fun pollVoteForm(formHash: String, optionIds: List<Int>): List<Pair<String, String>> =
    listOf("formhash" to formHash) + optionIds.map { "pollanswers[]" to it.toString() }

internal fun requireSuccessfulPollVote(response: YamiboPageResponse, expectedThreadId: Int) {
    val url = response.url.toHttpUrlOrNull()
    val queryThreadId = url?.queryParameter("tid")?.toIntOrNull()
    val rewrittenThreadId = url?.encodedPath?.let { path ->
        Regex("(?:^|/)thread-(\\d+)-\\d+(?:-|\\.|/|$)", RegexOption.IGNORE_CASE)
            .find(path)
            ?.groupValues
            ?.get(1)
            ?.toIntOrNull()
    }
    val returnedToThread = (url != null &&
        queryThreadId == expectedThreadId &&
        url.queryParameter("mod").equals("viewthread", ignoreCase = true)) ||
        rewrittenThreadId == expectedThreadId
    if (returnedToThread) return

    val message = Regex(
        """<div\b[^>]*\bid=["']messagetext["'][^>]*>[\s\S]*?<p\b[^>]*>([\s\S]*?)</p>""",
        RegexOption.IGNORE_CASE,
    ).find(response.html)?.groupValues?.get(1)?.let(::ratingHtmlText)
        ?.takeIf(String::isNotBlank)
        ?: "投票未完成，请稍后重试"
    throw YamiboApiException(YamiboApiErrorCode.SERVER_ERROR, message)
}

internal fun replyToThreadParameters(input: ReplyToThreadInput): Map<String, String> = buildMap {
    put("fid", input.forumId.toString())
    put("module", "sendreply")
    put("replysubmit", "yes")
    put("tid", input.threadId.toString())
    input.quotePostId?.let { put("repquote", it.toString()) }
}

internal fun createThreadParameters(input: CreateThreadInput): Map<String, String> = mapOf(
    "fid" to input.forumId.toString(),
    "module" to "newthread",
    "topicsubmit" to "yes",
)

internal fun createThreadForm(
    formHash: String,
    subject: String,
    message: String,
    typeId: Int? = null,
    attachmentIds: List<Int> = emptyList(),
): Map<String, String> = buildMap {
    put("formhash", formHash)
    put("subject", subject)
    put("message", message)
    if (typeId != null && typeId > 0) {
        put("typeid", typeId.toString())
    }
    attachmentIds.filter { it > 0 }.distinct().forEach { aid -> put("attachnew[$aid][description]", "") }
}

internal fun parseForumPostPermission(response: DiscuzResponse): ForumPostPermission {
    if (!response.error.isNullOrBlank()) {
        return ForumPostPermission(canPost = false, requireThreadType = false, reason = response.error)
    }
    val serverMessage = response.message
    if (serverMessage != null && serverMessage.code.isNotBlank() && serverMessage.code != "do_success") {
        return ForumPostPermission(
            canPost = false,
            requireThreadType = false,
            reason = serverMessage.message.ifBlank { "当前无法在此板块发帖" },
        )
    }
    val variables = response.variables
        ?: return ForumPostPermission(canPost = false, requireThreadType = false, reason = "无法确认发帖权限，请重试")
    val allowPerm = variables.optJSONObject("allowperm")
    val allowPostRaw = allowPerm?.opt("allowpost")?.toString()?.trim()?.lowercase()
    val canPost = allowPostRaw in setOf("1", "true")
    val threadTypesObj = variables.optJSONObject("threadtypes")
    val requiredRaw = threadTypesObj?.opt("required")?.toString()?.trim()?.lowercase()
    val requireThreadType = requiredRaw in setOf("1", "true")
    return ForumPostPermission(
        canPost = canPost,
        requireThreadType = requireThreadType,
        reason = if (canPost) null else "当前账号没有在此板块发帖的权限",
    )
}

internal fun parseCreateThreadResult(response: DiscuzResponse): YamiboCreateThreadResult {
    if (!response.error.isNullOrBlank()) {
        throw YamiboApiException(YamiboApiErrorCode.SERVER_ERROR, response.error)
    }
    val serverMessage = response.message
    val code = serverMessage?.code.orEmpty().lowercase()
    val threadId = response.variables?.opt("tid")?.toString()?.trim()?.toIntOrNull()?.takeIf { it > 0 }
    if (code in NEW_THREAD_MOD_CODES) {
        return YamiboCreateThreadResult(threadId = threadId, pendingModeration = true)
    }
    if (code in NEW_THREAD_SUCCESS_CODES) {
        return YamiboCreateThreadResult(threadId = threadId, pendingModeration = false)
    }
    if (serverMessage != null) {
        throw YamiboApiException(
            YamiboApiErrorCode.SERVER_ERROR,
            serverMessage.message.ifBlank { "发表新主题失败" },
            serverCode = serverMessage.code,
        )
    }
    throw YamiboApiException(YamiboApiErrorCode.INVALID_RESPONSE, "未收到服务器发帖确认")
}

private val NEW_THREAD_SUCCESS_CODES = setOf("post_newthread_succeed", "do_success")
private val NEW_THREAD_MOD_CODES = setOf("post_newthread_mod_succeed")

internal fun parseEditablePostForm(
    html: String,
    responseUrl: String,
    forumId: Int,
    threadId: Int,
    postId: Int,
    isOriginalPost: Boolean,
): EditablePostForm {
    if (responseUrl.contains("mod=logging", ignoreCase = true) ||
        html.contains("id=\"loginform\"", ignoreCase = true)
    ) {
        throw YamiboApiException(YamiboApiErrorCode.SERVER_ERROR, "请先登录百合会后再编辑帖子", "to_login")
    }
    val formBlock = discuzEditFormPattern.find(html)?.value ?: run {
        val errorMessage = extractEditPageError(html) ?: "无法加载编辑表单，可能没有编辑权限"
        throw YamiboApiException(YamiboApiErrorCode.SERVER_ERROR, errorMessage)
    }
    var formHash = ""
    var postTime = ""
    var subject = ""
    var inputTypeId: Int? = null
    discuzInputTagPattern.findAll(formBlock).forEach { tagMatch ->
        val attrs = parseHtmlAttributes(tagMatch.value)
        when (attrs["name"]?.lowercase()) {
            "formhash" -> if (formHash.isEmpty()) formHash = decodeSinglePassHtmlEntities(attrs["value"].orEmpty())
            "posttime" -> if (postTime.isEmpty()) postTime = decodeSinglePassHtmlEntities(attrs["value"].orEmpty())
            "subject" -> if (subject.isEmpty()) subject = decodeSinglePassHtmlEntities(attrs["value"].orEmpty())
            "typeid" -> if (inputTypeId == null) inputTypeId = attrs["value"]?.trim()?.toIntOrNull()?.takeIf { it > 0 }
        }
    }
    val selectedTypeId = inputTypeId ?: extractSelectedTypeId(formBlock)
    val messageRaw = discuzMessageTextareaPattern.find(formBlock)?.groupValues?.get(1)
        ?: throw YamiboApiException(YamiboApiErrorCode.INVALID_RESPONSE, "编辑表单缺少正文内容")
    if (formHash.isBlank()) {
        throw YamiboApiException(YamiboApiErrorCode.INVALID_RESPONSE, "编辑表单缺少校验值")
    }
    return EditablePostForm(
        forumId = forumId,
        threadId = threadId,
        postId = postId,
        formHash = formHash,
        postTime = postTime,
        isOriginalPost = isOriginalPost,
        subject = subject,
        message = decodeSinglePassHtmlEntities(messageRaw),
        typeId = selectedTypeId,
    )
}

internal fun buildEditPostForm(input: EditPostInput): Map<String, String> = buildMap {
    put("formhash", input.formHash)
    if (input.postTime.isNotBlank()) put("posttime", input.postTime)
    put("editsubmit", "true")
    put("fid", input.forumId.toString())
    put("tid", input.threadId.toString())
    put("pid", input.postId.toString())
    if (input.isOriginalPost) {
        put("subject", input.subject)
        input.typeId?.takeIf { it > 0 }?.let { put("typeid", it.toString()) }
    }
    put("message", input.message)
    input.attachmentIds.filter { it > 0 }.distinct().forEach { aid -> put("attachnew[$aid][description]", "") }
}

internal fun validateEditPostResponse(html: String, responseUrl: String, threadId: Int) {
    if (responseUrl.contains("mod=logging", ignoreCase = true) ||
        html.contains("id=\"loginform\"", ignoreCase = true)
    ) {
        throw YamiboApiException(YamiboApiErrorCode.SERVER_ERROR, "登录状态已失效，请重新登录", "to_login")
    }
    val hasSuccessHint = html.contains("编辑成功") || html.contains("post_edit_succeed", ignoreCase = true)
    if (hasSuccessHint) return

    val errorText = extractEditPageError(html)
    if (errorText != null) {
        throw YamiboApiException(YamiboApiErrorCode.SERVER_ERROR, errorText)
    }
    val isStillEditUrl = responseUrl.contains("mod=post", ignoreCase = true) &&
        responseUrl.contains("action=edit", ignoreCase = true)
    val redirectedToThread = !isStillEditUrl && (
        Regex("""(?:[?&]tid=$threadId(?:\D|$)|[?&]ptid=$threadId(?:\D|$)|thread-$threadId-)""", RegexOption.IGNORE_CASE)
            .containsMatchIn(responseUrl) &&
            (responseUrl.contains("viewthread", ignoreCase = true) ||
                responseUrl.contains("findpost", ignoreCase = true) ||
                responseUrl.contains("thread-$threadId-", ignoreCase = true))
        )
    if (!redirectedToThread) {
        throw YamiboApiException(YamiboApiErrorCode.INVALID_RESPONSE, "未收到编辑成功确认，请刷新检查")
    }
}

private fun extractSelectedTypeId(formBlock: String): Int? {
    val selectHtml = discuzTypeIdSelectPattern.find(formBlock)?.groupValues?.get(1) ?: return null
    val selectedOption = discuzSelectedOptionPattern.find(selectHtml) ?: return null
    return selectedOption.groupValues[1].ifEmpty { selectedOption.groupValues[2] }
        .trim()
        .toIntOrNull()
        ?.takeIf { it > 0 }
}

private val discuzTypeIdSelectPattern = Regex(
    """<select\b[^>]*\bname=["']typeid["'][^>]*>([\s\S]*?)</select>""",
    RegexOption.IGNORE_CASE,
)
private val discuzSelectedOptionPattern = Regex(
    """<option\b[^>]*\bselected\b[^>]*\bvalue=["'](\d+)["']|<option\b[^>]*\bvalue=["'](\d+)["'][^>]*\bselected\b""",
    RegexOption.IGNORE_CASE,
)

private fun extractEditPageError(html: String): String? {
    val raw = discuzEditErrorPattern.find(html)?.let { match ->
        match.groupValues[1].ifEmpty { match.groupValues[2] }
    } ?: return null
    val cleaned = raw
        .replace(Regex("<[^>]+>"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .let(::decodeSinglePassHtmlEntities)
    if (cleaned.isBlank() || cleaned.contains("编辑成功")) return null
    return cleaned
}

private val discuzEditFormPattern = Regex(
    """<form\b[^>]*(?:id=["']postform["']|action=["'][^"']*action=edit[^"']*["'])[^>]*>[\s\S]*?</form>""",
    RegexOption.IGNORE_CASE,
)
private val discuzMessageTextareaPattern = Regex(
    """<textarea\b[^>]*\bname=["']message["'][^>]*>([\s\S]*?)</textarea>""",
    RegexOption.IGNORE_CASE,
)
private val discuzEditErrorPattern = Regex(
    """<div\b[^>]*class=["'][^"']*\balert_error\b[^"']*["'][^>]*>([\s\S]*?)</div>|<div\b[^>]*id=["']messagetext["'][^>]*>([\s\S]*?)</div>""",
    RegexOption.IGNORE_CASE,
)

internal fun replyToThreadForm(
    formHash: String,
    message: String,
    attachmentIds: List<Int> = emptyList(),
    quote: DiscuzQuoteMetadata? = null,
): Map<String, String> = buildMap {
    put("formhash", formHash)
    put("message", message)
    if (quote != null) {
        put("reppid", quote.repPid)
        put("reppost", quote.repPost)
        if (quote.noticeAuthor.isNotEmpty()) put("noticeauthor", quote.noticeAuthor)
        if (quote.noticeTrimStr.isNotEmpty()) put("noticetrimstr", quote.noticeTrimStr)
        if (quote.noticeAuthorMsg.isNotEmpty()) put("noticeauthormsg", quote.noticeAuthorMsg)
    }
    attachmentIds.filter { it > 0 }.distinct().forEach { aid -> put("attachnew[$aid][description]", "") }
}

internal fun parseDiscuzQuoteMetadata(html: String, postId: Int): DiscuzQuoteMetadata {
    val formBlock = discuzReplyFormPattern.find(html)?.value
        ?: throw YamiboApiException(
            YamiboApiErrorCode.INVALID_RESPONSE,
            "无法获取引用回复表单，请重试",
        )
    val hiddenFields = mutableMapOf<String, String>()
    discuzInputTagPattern.findAll(formBlock).forEach { tagMatch ->
        val tag = tagMatch.value
        val attrs = parseHtmlAttributes(tag)
        val type = attrs["type"]?.lowercase()
        val name = attrs["name"]?.lowercase() ?: return@forEach
        if (type == "hidden" && name !in hiddenFields) {
            hiddenFields[name] = decodeSinglePassHtmlEntities(attrs["value"].orEmpty())
        }
    }
    val repPid = hiddenFields["reppid"].orEmpty().trim()
    val repPost = hiddenFields["reppost"].orEmpty().trim().ifEmpty { repPid }
    val noticeAuthor = hiddenFields["noticeauthor"].orEmpty()
    val noticeTrimStr = hiddenFields["noticetrimstr"].orEmpty()
    val noticeAuthorMsg = hiddenFields["noticeauthormsg"].orEmpty()
    if (repPid != postId.toString() || (noticeTrimStr.isBlank() && noticeAuthor.isBlank())) {
        throw YamiboApiException(
            YamiboApiErrorCode.INVALID_RESPONSE,
            "引用目标与当前楼层不一致，请重试",
        )
    }
    return DiscuzQuoteMetadata(
        repPid = repPid,
        repPost = repPost,
        noticeAuthor = noticeAuthor,
        noticeTrimStr = noticeTrimStr,
        noticeAuthorMsg = noticeAuthorMsg,
    )
}

private val discuzReplyFormPattern = Regex(
    """<form\b[^>]*(?:id=["']postform["']|action=["'][^"']*action=reply[^"']*["'])[^>]*>[\s\S]*?</form>""",
    RegexOption.IGNORE_CASE,
)
private val discuzInputTagPattern = Regex("""<input\b[^>]*>""", RegexOption.IGNORE_CASE)
private val htmlAttrPattern = Regex("""([a-zA-Z0-9_:-]+)\s*=\s*(?:"([^"]*)"|'([^']*)')""")
private val singlePassEntityPattern = Regex("""&(amp|lt|gt|quot|#39|nbsp);""")

private fun parseHtmlAttributes(tag: String): Map<String, String> = buildMap {
    htmlAttrPattern.findAll(tag).forEach { match ->
        val key = match.groupValues[1].lowercase()
        val value = if (match.groups[2] != null) match.groupValues[2] else match.groupValues[3]
        put(key, value)
    }
}

private fun decodeSinglePassHtmlEntities(raw: String): String =
    singlePassEntityPattern.replace(raw) { match ->
        when (match.groupValues[1]) {
            "amp" -> "&"
            "lt" -> "<"
            "gt" -> ">"
            "quot" -> "\""
            "#39" -> "'"
            "nbsp" -> " "
            else -> match.value
        }
    }

internal const val POST_COMMENT_MAX_LENGTH = 200

internal fun commentOnPostParameters(input: CommentOnPostInput): Map<String, String> = mapOf(
    "comment" to "yes",
    "commentsubmit" to "yes",
    "fid" to input.forumId.toString(),
    "module" to "sendreply",
    "pid" to input.postId.toString(),
    "tid" to input.threadId.toString(),
)

internal fun commentOnPostForm(formHash: String, message: String): Map<String, String> = mapOf(
    "formhash" to formHash,
    "message" to message,
)

internal fun targetPostParameters(threadId: Int, postId: Int): Map<String, String> = mapOf(
    "module" to "viewthread",
    "tid" to threadId.toString(),
    "viewpid" to postId.toString(),
)

const val POST_RATING_REASON_MAX_LENGTH = 40

internal fun postRatingReasonLength(value: String): Int {
    var length = 0
    var index = 0
    while (index < value.length) {
        val codePoint = value.codePointAt(index)
        length += when {
            codePoint == '\t'.code || codePoint == '\n'.code -> 1
            codePoint in 32..126 -> 1
            codePoint >= 128 -> 2
            else -> 0
        }
        index += Character.charCount(codePoint)
    }
    return length
}

internal fun postRatingFormParameters(threadId: Int, postId: Int): Map<String, String> = mapOf(
    "mod" to "misc",
    "action" to "rate",
    "tid" to threadId.toString(),
    "pid" to postId.toString(),
    "inajax" to "1",
    "infloat" to "yes",
    "handlekey" to "rate",
    "ajaxtarget" to "fwin_content_rate",
    "mobile" to "no",
)

internal fun postRatingSubmitParameters(): Map<String, String> = mapOf(
    "mod" to "misc",
    "action" to "rate",
    "ratesubmit" to "yes",
    "inajax" to "1",
    "infloat" to "yes",
    "ajaxtarget" to "return_rate",
    "mobile" to "no",
)

internal fun postRatingSubmitForm(
    form: YamiboPostRatingForm,
    scores: Map<Int, Int>,
    reason: String,
    sendReasonPm: Boolean,
): Map<String, String> = buildMap {
    put("formhash", form.formHash)
    put("tid", form.threadId.toString())
    put("pid", form.postId.toString())
    put("referer", form.referer)
    put("handlekey", "rate")
    put("ratesubmit", "true")
    form.options.forEach { option ->
        put("score${option.creditId}", scores[option.creditId].orEmptyScore())
    }
    put("reason", reason.trim())
    if (sendReasonPm) put("sendreasonpm", "on")
}

private fun Int?.orEmptyScore(): String = (this ?: 0).toString()

internal fun validatePostRating(
    form: YamiboPostRatingForm,
    scores: Map<Int, Int>,
    reason: String,
    sendReasonPm: Boolean,
) {
    require(form.threadId > 0) { "threadId must be a positive integer" }
    require(form.postId > 0) { "postId must be a positive integer" }
    require(form.formHash.isNotBlank()) { "formHash must not be blank" }
    require(form.referer.isNotBlank()) { "referer must not be blank" }
    require(form.options.isNotEmpty()) { "rating options must not be empty" }
    require(form.options.map { it.creditId }.distinct().size == form.options.size) {
        "rating option creditIds must be unique"
    }
    form.options.forEach { option ->
        require(option.creditId > 0) { "creditId must be a positive integer" }
        require(option.creditName.isNotBlank()) { "creditName must not be blank" }
        require(option.minScore <= option.maxScore) { "rating score range must be valid" }
        require(option.remainingToday >= 0) { "remainingToday must not be negative" }
    }
    val knownCreditIds = form.options.mapTo(mutableSetOf()) { it.creditId }
    require(scores.keys.all { it in knownCreditIds }) { "scores contain an unknown creditId" }
    val normalizedReason = reason.trim()
    require(postRatingReasonLength(normalizedReason) <= POST_RATING_REASON_MAX_LENGTH) {
        "reason must not exceed $POST_RATING_REASON_MAX_LENGTH Discuz length units"
    }
    require(!form.sendReasonPmLocked || sendReasonPm == form.sendReasonPmByDefault) {
        "sendReasonPm is locked by the server"
    }

    var hasNonZeroScore = false
    form.options.forEach { option ->
        val score = scores[option.creditId] ?: 0
        if (score == 0) return@forEach
        hasNonZeroScore = true
        require(score in option.minScore..option.maxScore) {
            "score${option.creditId} must be within the allowed range"
        }
        require(kotlin.math.abs(score.toLong()) <= option.remainingToday.toLong()) {
            "score${option.creditId} exceeds the remaining daily allowance"
        }
    }
    require(hasNonZeroScore) { "at least one rating score must be non-zero" }
}

internal fun parsePostRatingForm(
    responseHtml: String,
    expectedThreadId: Int,
    expectedPostId: Int,
): YamiboPostRatingForm {
    val html = unwrapPostRatingAjaxResponse(responseHtml)
    throwPostRatingLoginIfPresent(html)
    val formElement = HTML_FORM.findAll(html).firstOrNull { match ->
        htmlAttribute(match.groupValues[1], "id").equals("rateform", ignoreCase = true)
    } ?: run {
        throwPostRatingServerErrorIfPresent(html)
        invalidResponse("百合会未返回评分表单")
    }
    val formHtml = formElement.groupValues[2]
    val inputs = HTML_INPUT.findAll(formHtml).map { it.value }.toList()
    fun inputValue(name: String): String? = inputs.firstNotNullOfOrNull { input ->
        if (htmlAttribute(input, "name").equals(name, ignoreCase = true)) {
            htmlAttribute(input, "value")?.let(::decodeHtmlAttribute)
        } else {
            null
        }
    }

    val formHash = inputValue("formhash")?.takeIf(String::isNotBlank)
        ?: invalidResponse("百合会评分表单缺少校验值")
    val threadId = inputValue("tid")?.toIntOrNull()?.takeIf { it > 0 }
        ?: invalidResponse("百合会评分表单包含无效的主题 ID")
    val postId = inputValue("pid")?.toIntOrNull()?.takeIf { it > 0 }
        ?: invalidResponse("百合会评分表单包含无效的楼层 ID")
    if (threadId != expectedThreadId || postId != expectedPostId) {
        invalidResponse("百合会评分表单与目标楼层不一致")
    }
    val referer = inputValue("referer")?.takeIf(String::isNotBlank)
        ?: invalidResponse("百合会评分表单缺少来源地址")
    if (!inputValue("handlekey").equals("rate", ignoreCase = true)) {
        invalidResponse("百合会评分表单包含无效的操作标识")
    }

    val options = HTML_TABLE_ROW.findAll(formHtml).mapNotNull { row ->
        parsePostRatingOption(row.groupValues[1])
    }.toList()
    if (options.isEmpty()) invalidResponse("百合会评分表单未返回可用积分")
    if (options.map { it.creditId }.distinct().size != options.size) {
        invalidResponse("百合会评分表单包含重复的积分类型")
    }

    val reasonSuggestions = parsePostRatingReasons(formHtml)
    val sendReasonPmInput = inputs.firstOrNull { input ->
        htmlAttribute(input, "name").equals("sendreasonpm", ignoreCase = true)
    }
    return YamiboPostRatingForm(
        threadId = threadId,
        postId = postId,
        formHash = formHash,
        referer = referer,
        options = options,
        reasonSuggestions = reasonSuggestions,
        sendReasonPmByDefault = sendReasonPmInput?.let { hasHtmlAttribute(it, "checked") } == true,
        sendReasonPmLocked = sendReasonPmInput?.let { hasHtmlAttribute(it, "disabled") } == true,
    )
}

internal fun parsePostRatingSubmitResult(
    responseHtml: String,
    expectedThreadId: Int,
    expectedPostId: Int,
) {
    require(expectedThreadId > 0) { "expectedThreadId must be a positive integer" }
    require(expectedPostId > 0) { "expectedPostId must be a positive integer" }
    val html = unwrapPostRatingAjaxResponse(responseHtml)
    throwPostRatingLoginIfPresent(html)
    throwPostRatingServerErrorIfPresent(html)
    val withoutComments = HTML_COMMENT.replace(html, "")
    val callbackUrl = HTML_SCRIPT_CONTENT.findAll(withoutComments).firstNotNullOfOrNull { script ->
        POST_RATING_SUCCESS_CALLBACK.matchEntire(script.groupValues[1].trim())
            ?.groupValues
            ?.get(1)
    } ?: invalidResponse("百合会未返回可识别的评分结果")
    if (!isExpectedPostRatingCallbackUrl(callbackUrl, expectedThreadId, expectedPostId)) {
        invalidResponse("百合会评分结果与目标楼层不一致")
    }
}

private fun isExpectedPostRatingCallbackUrl(
    rawUrl: String,
    expectedThreadId: Int,
    expectedPostId: Int,
): Boolean {
    val decodedUrl = ratingHtmlText(decodeJavascriptString(rawUrl))
    val parsed = normalizePostUrl(decodedUrl)?.toHttpUrlOrNull() ?: return false
    val yamibo = YAMIBO_ORIGIN.toHttpUrlOrNull() ?: return false
    if (parsed.host != yamibo.host) return false
    val threadId = parsed.queryParameter("tid")?.toIntOrNull()
        ?: Regex("""(?:^|/)thread-(\d+)-""", RegexOption.IGNORE_CASE)
            .find(parsed.encodedPath)
            ?.groupValues
            ?.get(1)
            ?.toIntOrNull()
    val postId = parsed.queryParameter("pid")?.toIntOrNull()
        ?: parsed.queryParameter("viewpid")?.toIntOrNull()
        ?: Regex("""^pid(\d+)$""", RegexOption.IGNORE_CASE)
            .matchEntire(parsed.fragment.orEmpty())
            ?.groupValues
            ?.get(1)
            ?.toIntOrNull()
    return threadId == expectedThreadId && postId == expectedPostId
}

internal fun unwrapPostRatingAjaxResponse(response: String): String {
    val value = response.trim().trimStart('\uFEFF')
    if (!value.startsWith("<?xml", ignoreCase = true) &&
        !value.startsWith("<root", ignoreCase = true)
    ) {
        return response
    }
    val root = Regex(
        """^(?:<\?xml\b[^?]*\?>\s*)?<root\b[^>]*>([\s\S]*?)</root\s*>$""",
        RegexOption.IGNORE_CASE,
    ).matchEntire(value) ?: invalidResponse("百合会返回了无效的 AJAX 评分数据")
    val rootContent = root.groupValues[1]
    val cdata = Regex("""<!\[CDATA\[([\s\S]*?)]]>""").findAll(rootContent).toList()
    if (cdata.isEmpty()) invalidResponse("百合会返回了无效的 AJAX 评分数据")
    val remainder = Regex("""<!\[CDATA\[[\s\S]*?]]>""").replace(rootContent, "")
    if (remainder.isNotBlank()) invalidResponse("百合会返回了无效的 AJAX 评分数据")
    return cdata.joinToString(separator = "") { it.groupValues[1] }
}

private fun parsePostRatingOption(rowHtml: String): YamiboPostRatingOption? {
    val scoreFields = HTML_SCORE_FIELD.findAll(rowHtml).mapNotNull { field ->
        val name = htmlAttribute(field.value, "name") ?: return@mapNotNull null
        val creditId = Regex("""^score(\d+)$""", RegexOption.IGNORE_CASE)
            .matchEntire(name)?.groupValues?.get(1)?.toIntOrNull()
            ?: return@mapNotNull null
        creditId to field.value
    }.toList()
    if (scoreFields.isEmpty()) return null
    if (scoreFields.size != 1) invalidResponse("百合会评分表单包含无效的积分行")
    val creditId = scoreFields.single().first.takeIf { it > 0 }
        ?: invalidResponse("百合会评分表单包含无效的积分 ID")
    val cells = HTML_TABLE_CELL.findAll(rowHtml).map { it.groupValues[1] }.toList()
    if (cells.size < 4) invalidResponse("百合会评分表单包含无效的积分行")
    val creditName = ratingHtmlText(cells[0]).takeIf(String::isNotBlank)
        ?: invalidResponse("百合会评分表单包含无效的积分名称")
    val rangeText = ratingHtmlText(cells[2]).replace('−', '-')
    val range = Regex("""([+-]?\d+)\s*(?:~|～|至)\s*([+-]?\d+)""").find(rangeText)
        ?: invalidResponse("百合会评分表单包含无效的评分范围")
    val minScore = range.groupValues[1].toIntOrNull()
        ?: invalidResponse("百合会评分表单包含无效的评分范围")
    val maxScore = range.groupValues[2].toIntOrNull()
        ?: invalidResponse("百合会评分表单包含无效的评分范围")
    if (minScore > maxScore) invalidResponse("百合会评分表单包含无效的评分范围")
    val remainingText = ratingHtmlText(cells[3])
    val remainingToday = Regex("""[+-]?\d+""").findAll(remainingText).lastOrNull()
        ?.value?.toIntOrNull()?.takeIf { it >= 0 }
        ?: invalidResponse("百合会评分表单包含无效的今日余额")
    return YamiboPostRatingOption(
        creditId = creditId,
        creditName = creditName,
        minScore = minScore,
        maxScore = maxScore,
        remainingToday = remainingToday,
    )
}

private fun parsePostRatingReasons(formHtml: String): List<String> {
    val container = HTML_REASON_CONTAINER.findAll(formHtml).firstOrNull { element ->
        htmlAttribute(element.groupValues[2], "id").equals("reasonselect", ignoreCase = true)
    } ?: return emptyList()
    val tagName = container.groupValues[1]
    val itemPattern = if (tagName.equals("select", ignoreCase = true)) HTML_OPTION else HTML_LIST_ITEM
    return itemPattern.findAll(container.groupValues[3]).mapNotNull { item ->
        if (tagName.equals("select", ignoreCase = true)) {
            val value = htmlAttribute(item.groupValues[1], "value")?.let(::decodeHtmlAttribute)
            value?.takeIf(String::isNotBlank) ?: return@mapNotNull null
        } else {
            ratingHtmlText(item.groupValues[2]).takeIf(String::isNotBlank)
        }
    }.filterNot { reason ->
        Regex("""^[-‐‑‒–—―─\s]+$""").matches(reason)
    }.distinct().toList()
}

private fun throwPostRatingLoginIfPresent(html: String) {
    val containsLoginForm = HTML_FORM.findAll(html).any { form ->
        val id = htmlAttribute(form.groupValues[1], "id").orEmpty()
        id.equals("loginform", ignoreCase = true) ||
            id.startsWith("loginform_", ignoreCase = true)
    }
    if (containsLoginForm) {
        throw YamiboApiException(
            YamiboApiErrorCode.SERVER_ERROR,
            "请先登录百合会",
            "not_authenticated",
        )
    }
}

private fun throwPostRatingServerErrorIfPresent(html: String) {
    val javascriptMessage = Regex(
        """\berrorhandle_rate\s*\(\s*(?:'((?:\\.|[^'\\])*)'|"((?:\\.|[^"\\])*)")""",
        RegexOption.IGNORE_CASE,
    ).find(html)?.groupValues?.drop(1)?.firstOrNull(String::isNotEmpty)
        ?.let(::decodeJavascriptString)
        ?.let(::ratingHtmlText)?.takeIf(String::isNotBlank)
    val htmlMessage = parsePostRatingHtmlError(html)
    val message = javascriptMessage ?: htmlMessage ?: return
    if (
        isPostRatingAuthenticationMessage(message) ||
        POST_RATING_GUEST_GROUP_VALUE.containsMatchIn(html)
    ) {
        throw YamiboApiException(
            YamiboApiErrorCode.SERVER_ERROR,
            "请先登录百合会",
            "not_authenticated",
        )
    }
    throw YamiboApiException(
        YamiboApiErrorCode.SERVER_ERROR,
        message,
        "rate_failed",
    )
}

private fun isPostRatingAuthenticationMessage(message: String): Boolean {
    val normalized = message.lowercase()
    return normalized.contains("游客") ||
        normalized.contains("遊客") ||
        normalized.contains("请先登录") ||
        normalized.contains("請先登錄") ||
        normalized.contains("請先登入") ||
        normalized.contains("not logged in") ||
        normalized.contains("please log in")
}

private fun parsePostRatingHtmlError(html: String): String? {
    val sanitized = HTML_SCRIPT.replace(HTML_STYLE.replace(html, ""), "")
    return HTML_MESSAGE_OPEN.findAll(sanitized).firstNotNullOfOrNull { element ->
        val tagName = element.groupValues[1]
        val attributes = element.groupValues[2]
        val id = htmlAttribute(attributes, "id").orEmpty()
        val classes = htmlAttribute(attributes, "class").orEmpty()
            .split(Regex("""\s+"""))
        val isMessage = id.equals("messagetext", ignoreCase = true) ||
            classes.any { it.equals("alert_error", true) || it.equals("alert_info", true) }
        if (!isMessage) return@firstNotNullOfOrNull null
        val closingTag = Regex("""</${Regex.escape(tagName)}\s*>""", RegexOption.IGNORE_CASE)
            .find(sanitized, element.range.last + 1)
            ?: return@firstNotNullOfOrNull null
        ratingHtmlText(
            sanitized.substring(element.range.last + 1, closingTag.range.first),
        ).takeIf(String::isNotBlank)
    }
}

private fun decodeJavascriptString(value: String): String {
    val unicodeDecoded = Regex("""\\u([\da-f]{4})""", RegexOption.IGNORE_CASE)
        .replace(value) { match ->
            match.groupValues[1].toIntOrNull(16)?.toChar()?.toString() ?: match.value
        }
    val hexDecoded = Regex("""\\x([\da-f]{2})""", RegexOption.IGNORE_CASE)
        .replace(unicodeDecoded) { match ->
            match.groupValues[1].toIntOrNull(16)?.toChar()?.toString() ?: match.value
        }
    return hexDecoded
        .replace("\\n", "\n")
        .replace("\\r", "\r")
        .replace("\\t", "\t")
        .replace("\\/", "/")
        .replace("\\\"", "\"")
        .replace("\\'", "'")
        .replace("\\\\", "\\")
}

private fun decodeHtmlAttribute(value: String): String = ratingHtmlText(value)

private fun htmlAttribute(tag: String, name: String): String? {
    val escapedName = Regex.escape(name)
    val match = Regex(
        """(?:^|\s)$escapedName\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'=<>`]+))""",
        RegexOption.IGNORE_CASE,
    ).find(tag) ?: return null
    return match.groupValues.drop(1).firstOrNull(String::isNotEmpty).orEmpty()
}

private fun hasHtmlAttribute(tag: String, name: String): Boolean =
    Regex(
        """(?:^|\s)${Regex.escape(name)}(?:\s*=\s*(?:"[^"]*"|'[^']*'|[^\s"'=<>`]+)|(?=\s|/?>))""",
        RegexOption.IGNORE_CASE,
    ).containsMatchIn(tag)

private val HTML_FORM = Regex(
    """<form\b([^>]*)>([\s\S]*?)</form\s*>""",
    RegexOption.IGNORE_CASE,
)
private val HTML_INPUT = Regex("""<input\b[^>]*>""", RegexOption.IGNORE_CASE)
private val HTML_SCORE_FIELD = Regex("""<(?:input|select)\b[^>]*>""", RegexOption.IGNORE_CASE)
private val HTML_TABLE_ROW = Regex(
    """<tr\b[^>]*>([\s\S]*?)</tr\s*>""",
    RegexOption.IGNORE_CASE,
)
private val HTML_TABLE_CELL = Regex(
    """<td\b[^>]*>([\s\S]*?)</td\s*>""",
    RegexOption.IGNORE_CASE,
)
private val HTML_REASON_CONTAINER = Regex(
    """<(ul|ol|select)\b([^>]*)>([\s\S]*?)</\1\s*>""",
    RegexOption.IGNORE_CASE,
)
private val HTML_LIST_ITEM = Regex(
    """<li\b([^>]*)>([\s\S]*?)</li\s*>""",
    RegexOption.IGNORE_CASE,
)
private val HTML_OPTION = Regex(
    """<option\b([^>]*)>([\s\S]*?)</option\s*>""",
    RegexOption.IGNORE_CASE,
)
private val HTML_MESSAGE_OPEN = Regex("""<(div|p)\b([^>]*)>""", RegexOption.IGNORE_CASE)
private val HTML_SCRIPT = Regex(
    """<script\b[^>]*>[\s\S]*?</script\s*>""",
    RegexOption.IGNORE_CASE,
)
private val HTML_SCRIPT_CONTENT = Regex(
    """<script\b[^>]*>([\s\S]*?)</script\s*>""",
    RegexOption.IGNORE_CASE,
)
private val HTML_COMMENT = Regex("""<!--[\s\S]*?-->""")
private val POST_RATING_SUCCESS_CALLBACK = Regex(
    """if\s*\(\s*typeof\s+succeedhandle_rate\s*==\s*'function'\s*\)\s*\{\s*succeedhandle_rate\s*\(\s*'((?:\\.|[^'\\])*)'\s*,\s*'(?:\\.|[^'\\])*'\s*,\s*\{\s*\}\s*\)\s*;\s*\}\s*;?""",
    RegexOption.IGNORE_CASE,
)
private val POST_RATING_GUEST_GROUP_VALUE = Regex(
    """['"]grouptitle['"]\s*:\s*['"](?:游客|遊客)['"]""",
    RegexOption.IGNORE_CASE,
)
private val HTML_STYLE = Regex(
    """<style\b[^>]*>[\s\S]*?</style\s*>""",
    RegexOption.IGNORE_CASE,
)

internal fun parseCommentResult(
    response: DiscuzResponse,
    expectedThreadId: Int,
    expectedPostId: Int,
) {
    val serverCode = response.message?.code?.takeIf(String::isNotBlank)
        ?: response.error?.takeIf(String::isNotBlank)
        ?: invalidResponse("百合会未返回点评结果")
    if (serverCode == "comment_add_succeed") {
        val variables = response.variables ?: invalidResponse("百合会未返回点评结果")
        val threadId = variables.stringOrNull("tid")?.toIntOrNull()?.takeIf { it > 0 }
            ?: invalidResponse("百合会返回了无效的点评主题 ID")
        val postId = variables.stringOrNull("pid")?.toIntOrNull()?.takeIf { it > 0 }
            ?: invalidResponse("百合会返回了无效的点评楼层 ID")
        if (threadId != expectedThreadId || postId != expectedPostId) {
            invalidResponse("百合会点评结果与目标楼层不一致")
        }
        return
    }

    val serverMessage = response.message?.message?.takeIf(String::isNotBlank)
    val message = when {
        serverCode == "post_sm_isnull" -> "请输入点评内容"
        serverCode == "postcomment_closed" -> "网站已关闭点评功能"
        serverCode == "postcomment_error" ->
            "无法点评此楼层，可能没有权限、不能点评自己的内容，或楼层不存在"
        serverCode == "thread_closed" ||
            serverCode == "post_thread_closed" ||
            serverCode.startsWith("post_autoclose") -> "主题已关闭，无法点评"
        serverCode == "post_flood_ctrl" ||
            serverCode == "post_flood_ctrl_posts_per_hour" -> "点评过于频繁，请稍后再试"
        serverCode.startsWith("replyperm_login_nopermission") -> "请先登录百合会"
        serverCode == "replyperm_none_nopermission" ||
            serverCode == "post_forum_newreply_nopermission" ||
            serverCode == "group_nopermission" -> "当前账号无权点评这个楼层"
        "seccode" in serverCode || "secqaa" in serverCode ->
            "网站要求进行额外安全验证，请稍后重试"
        else -> serverMessage ?: "点评失败"
    }
    throw YamiboApiException(YamiboApiErrorCode.SERVER_ERROR, message, serverCode)
}

internal fun parsePostForTarget(
    variables: JSONObject,
    expectedThreadId: Int,
    expectedPostId: Int,
): YamiboPost {
    val page = parseThreadPosts(variables)
    if (page.thread.id != expectedThreadId) {
        invalidResponse("百合会返回的楼层主题与目标不一致")
    }
    val post = page.posts.singleOrNull()
        ?: invalidResponse("百合会未返回唯一的目标楼层")
    if (post.id != expectedPostId) {
        invalidResponse("百合会返回的楼层与目标不一致")
    }
    return post
}

internal fun parseReplyResult(
    response: DiscuzResponse,
    expectedThreadId: Int,
): YamiboReplyResult {
    val serverCode = response.message?.code?.takeIf(String::isNotBlank)
        ?: response.error?.takeIf(String::isNotBlank)
    val successCodes = setOf("post_reply_succeed", "post_reply_mod_succeed")
    if (serverCode != null && serverCode !in successCodes) {
        val serverMessage = response.message?.message?.takeIf(String::isNotBlank)
        val message = when {
            serverCode == "post_sm_isnull" -> "请输入回帖内容"
            serverCode == "post_thread_closed" ||
                serverCode.startsWith("post_autoclose") -> "主题已关闭，无法回帖"
            serverCode == "post_flood_ctrl" ||
                serverCode == "post_flood_ctrl_posts_per_hour" -> "回帖过于频繁，请稍后再试"
            serverCode.startsWith("replyperm_login_nopermission") -> "请先登录百合会"
            serverCode == "replyperm_none_nopermission" ||
                serverCode == "post_forum_newreply_nopermission" ||
                serverCode == "group_nopermission" -> "当前账号无权在这个主题回帖"
            "seccode" in serverCode || "secqaa" in serverCode ->
                "网站要求进行额外安全验证，请稍后重试"
            else -> serverMessage ?: "回帖失败"
        }
        throw YamiboApiException(YamiboApiErrorCode.SERVER_ERROR, message, serverCode)
    }

    val variables = response.variables ?: invalidResponse("百合会未返回回帖结果")
    val threadId = variables.stringOrNull("tid")?.toIntOrNull()?.takeIf { it > 0 }
        ?: invalidResponse("百合会返回了无效的回帖主题 ID")
    val postId = variables.stringOrNull("pid")?.toIntOrNull()?.takeIf { it > 0 }
        ?: invalidResponse("百合会返回了无效的回帖楼层 ID")
    if (threadId != expectedThreadId) invalidResponse("百合会回帖结果与主题 ID 不一致")
    return YamiboReplyResult(
        pendingModeration = serverCode == "post_reply_mod_succeed",
        postId = postId,
        threadId = threadId,
    )
}

internal fun parsePostPageUrl(url: String, expectedThreadId: Int): Int? {
    val parsed = url.toHttpUrlOrNull() ?: return null
    val queryThreadId = parsed.queryParameter("tid")?.toIntOrNull()
    val rewritten = Regex("(?:^|/)thread-(\\d+)-(\\d+)(?:-|\\.|/|$)", RegexOption.IGNORE_CASE)
        .find(parsed.encodedPath)
    val threadId = queryThreadId ?: rewritten?.groupValues?.get(1)?.toIntOrNull()
    if (threadId != expectedThreadId) return null
    return parsed.queryParameter("page")?.toIntOrNull()?.takeIf { it > 0 }
        ?: rewritten?.groupValues?.get(2)?.toIntOrNull()?.takeIf { it > 0 }
}

fun parseThreadPosts(
    variables: JSONObject,
    requestedPage: Int = 1,
    authorId: Int? = null,
): YamiboThreadPostsPage {
    require(requestedPage > 0) { "requestedPage must be a positive integer" }
    require(authorId == null || authorId > 0) { "authorId must be a positive integer" }
    val rawPosts = variables.opt("postlist") as? JSONArray ?: invalidResponse("百合会未返回主题楼层数据")
    val thread = parsePostThread(variables.opt("thread"))
    val pageSize = postScalarInt(variables.opt("ppp"), "ppp").takeIf { it > 0 }
        ?: invalidResponse("百合会返回了无效的主题分页数据")
    val comments = parseComments(variables.opt("comments"))
    rawPosts.requireObjects("百合会返回了无效的楼层数据")
    val posts = ArrayList<YamiboPost>(rawPosts.length())
    var hasThreadMismatch = false
    for (index in 0 until rawPosts.length()) {
        val post = parsePost(rawPosts.getJSONObject(index), comments)
        if (authorId == null || post.author.id == authorId) {
            if (post.threadId != thread.id) hasThreadMismatch = true
            posts.add(post)
        }
    }
    if (hasThreadMismatch) invalidResponse("百合会楼层与主题 ID 不一致")
    val totalPosts = thread.replyCount + 1
    val totalPages = ceil(totalPosts.toDouble() / pageSize).toInt()
    return YamiboThreadPostsPage(
        canComment = parsePostCommentPermission(variables.opt("allowpostcomment")),
        pagination = YamiboThreadPostsPagination(
            if (authorId == null) requestedPage < totalPages else posts.size >= pageSize,
            requestedPage,
            pageSize,
            totalPages,
            totalPosts,
        ),
        poll = parsePoll(variables.opt("special_poll")),
        posts = posts,
        thread = thread,
    )
}

private fun parsePostCommentPermission(raw: Any?): Boolean {
    if (raw == null || raw == JSONObject.NULL) return false
    val values = raw as? JSONArray
        ?: invalidResponse("百合会返回了无效的点评权限数据")
    return (0 until values.length()).any { index ->
        postScalarInt(values.opt(index), "allowpostcomment") == 1
    }
}

private fun parsePostThread(raw: Any?): YamiboThreadDetails {
    val value = raw as? JSONObject ?: invalidResponse("百合会未返回有效的主题详情")
    val id = value.postPositive("tid")
    value.postNonNegative("dateline")
    value.postNonNegative("digest")
    value.postString("lastposter")
    value.postNonNegative("maxposition")
    value.postNonNegative("readperm")
    value.postNonNegative("recommend_add")
    value.postNonNegative("special")
    postOptionalPositive(value.opt("typeid"), "typeid")
    return YamiboThreadDetails(
        author = parseSummaryAuthor(value),
        forumId = value.postPositive("fid"),
        heat = value.postNonNegative("heats"),
        hasAttachment = value.postFlag("attachment"),
        id = id,
        isClosed = value.postFlag("closed"),
        lastPostAtText = value.postString("lastpost"),
        price = value.postNonNegative("price"),
        replyCount = value.postNonNegative("replies"),
        subject = value.postString("subject"),
        viewCount = value.postNonNegative("views"),
        webUrl = "$YAMIBO_ORIGIN/forum.php?mod=viewthread&tid=$id&mobile=2",
    )
}

private fun parsePost(value: JSONObject, comments: IntObjectMap<List<YamiboPostComment>>): YamiboPost {
    val id = value.postPositive("pid")
    val position = value.postPositive("position")
    value.postNonNegative("dbdateline")
    value.postNonNegative("replycredit")
    value.postNonNegative("status")
    return YamiboPost(
        attachments = parsePostAttachments(value.opt("attachments") ?: value.opt("attachlist")),
        author = parseFloorAuthor(value),
        comments = comments[id].orEmpty(),
        createdAtText = value.postString("dateline"),
        html = sanitizePostHtml(value.postString("message")),
        hasAttachment = value.postFlag("attachment"),
        id = id,
        isOriginalPost = value.postFlag("first"),
        number = postDisplayNumber(value.opt("number"), position),
        position = position,
        ratingCount = value.postNonNegative("ratetimes"),
        threadId = value.postPositive("tid"),
    )
}

internal fun parsePostRatings(html: String): List<YamiboPostRating> =
    Regex("""<tr\b[^>]*>([\s\S]*?)</tr\s*>""", RegexOption.IGNORE_CASE)
        .findAll(html)
        .mapNotNull { row ->
            val cells = Regex("""<td\b[^>]*>([\s\S]*?)</td\s*>""", RegexOption.IGNORE_CASE)
                .findAll(row.groupValues[1])
                .map { it.groupValues[1] }
                .toList()
            if (cells.size < 4) return@mapNotNull null
            val userId = listOf(
                Regex("""(?:[?&]|&amp;)uid=(\d+)""", RegexOption.IGNORE_CASE),
                Regex("""space-uid-(\d+)(?:\.|-|/|$)""", RegexOption.IGNORE_CASE),
            ).firstNotNullOfOrNull { pattern ->
                pattern.find(cells[1])?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }
            }
                ?: return@mapNotNull null
            val credit = ratingHtmlText(cells[0])
            val creditParts = Regex("""^(.+?)\s+([+-]?\d+)(?:\s+(.*))?$""").matchEntire(credit)
                ?: invalidResponse("百合会返回了无效的评分数据")
            YamiboPostRating(
                creditName = creditParts.groupValues[1],
                createdAtText = ratingHtmlText(cells[2]),
                reason = ratingHtmlText(cells[3]),
                score = creditParts.groupValues[2].toIntOrNull()
                    ?: invalidResponse("百合会返回了无效的评分数据"),
                unit = creditParts.groupValues[3],
                userId = userId,
                username = ratingHtmlText(cells[1]),
            )
        }
        .toList()

private fun ratingHtmlText(value: String): String =
    Regex("""&(?:#(\d+)|#x([\da-f]+)|([a-z]+));""", RegexOption.IGNORE_CASE)
        .replace(value.replace(Regex("""<[^>]*>"""), "")) { match ->
            val codePoint = match.groupValues[1].toIntOrNull()
                ?: match.groupValues[2].toIntOrNull(16)
            if (codePoint != null && Character.isValidCodePoint(codePoint)) {
                String(Character.toChars(codePoint))
            } else {
                when (match.groupValues[3].lowercase()) {
                    "amp" -> "&"
                    "apos" -> "'"
                    "gt" -> ">"
                    "lt" -> "<"
                    "nbsp" -> " "
                    "quot" -> "\""
                    else -> match.value
                }
            }
        }
        .replace(Regex("""\s+"""), " ")
        .trim()

private fun postDisplayNumber(raw: Any?, position: Int): Int {
    val number = when (raw) {
        is Int -> raw
        is Long -> if (raw in 1..Int.MAX_VALUE.toLong()) raw.toInt() else 0
        is String -> raw.decimalOrZero()
        else -> 0
    }
    return if (number > 0) number else position
}

private fun parsePostAttachments(raw: Any?): List<YamiboPostAttachment> {
    if (raw == null || raw == JSONObject.NULL || (raw is JSONArray && raw.length() == 0)) return emptyList()
    return when (raw) {
        is JSONObject -> {
            if (raw.length() == 1) return listOf(parseAttachment(raw.opt(raw.keys().next())))
            val result = ArrayList<YamiboPostAttachment>(raw.length())
            for (key in raw.keys()) result.add(parseAttachment(raw.opt(key)))
            result
        }
        is JSONArray -> List(raw.length()) { parseAttachment(raw.opt(it)) }
        else -> invalidResponse("百合会返回了无效的附件数据")
    }
}

private fun parseAttachment(item: Any?): YamiboPostAttachment {
    val value = item as? JSONObject ?: invalidResponse("百合会返回了无效的附件数据")
    val id = value.postPositive("aid")
    val attachment = value.postString("attachment", "").trim()
    val baseUrl = value.postString("url", "").trim()
    val url = attachmentUrl(id, baseUrl, attachment)
    val filename = when (val name = value.opt("filename")) {
        null, JSONObject.NULL -> attachment.substringAfterLast('/')
        is String -> name
        else -> invalidResponse("百合会主题数据缺少有效的 filename 字段")
    }.trim()
    val sizeText = value.postString("attachsize", "").trim().ifEmpty {
        val rawBytes = value.opt("filesize")?.toString()?.trim()?.toLongOrNull()
        if (rawBytes != null && rawBytes > 0L) formatAttachmentSizeBytes(rawBytes) else ""
    }
    val downloads = value.opt("downloads")?.toString()?.trim()?.toIntOrNull()?.coerceAtLeast(0) ?: 0
    return YamiboPostAttachment(
        isImage = attachmentIsImage(value.opt("isimage"), attachment, baseUrl),
        url = url ?: invalidResponse("百合会返回了无效的附件地址"),
        filename = filename,
        sizeText = sizeText,
        downloads = downloads,
    )
}

private fun attachmentUrl(id: Int, base: String, path: String): String? {
    if (path.startsWith("http://") || path.startsWith("https://")) return path
    if (path.startsWith("//")) return "https:$path"
    if (base.isEmpty()) {
        if (path.isEmpty()) return "$YAMIBO_ORIGIN/forum.php?mod=attachment&aid=$id"
        return "$YAMIBO_ORIGIN/data/attachment/forum/${path.removePrefix("/")}"
    }
    if (path.isEmpty()) return normalizePostUrl(base)
    if (base.startsWith("data/") && base.last() == '/' && base[base.length - 2] != '/' && path[0] != '/') {
        return "$YAMIBO_ORIGIN/$base$path"
    }
    return normalizePostUrl("${base.trimEnd('/')}/${path.removePrefix("/")}")
}

private val postImageExtensions = arrayOf("avif", "bmp", "gif", "jpeg", "jpg", "png", "webp")

private fun formatAttachmentSizeBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.1f MB", mb)
}

private fun attachmentIsImage(raw: Any?, attachment: String, baseUrl: String): Boolean {
    if (raw == "1") return true
    if (raw == "0") return false
    val declared = when (raw) {
        is Number -> raw.toInt().takeIf { it >= 0 }?.let { it > 0 }
        is String -> raw.toIntOrNull()?.takeIf { it >= 0 }?.let { it > 0 }
            ?: raw.lowercase().takeIf { it.startsWith("image/") }?.let { true }
        else -> null
    }
    return declared ?: (attachment.hasImageExtension() || baseUrl.hasImageExtension())
}

private fun String.hasImageExtension(): Boolean {
    val end = indexOf('?').let { if (it < 0) length else it }
    val dot = lastIndexOf('.', end - 1)
    if (dot < 0) return false
    for (i in dot + 1 until end) {
        if (this[i] > '\u007f') return substring(dot + 1, end).lowercase() in postImageExtensions
    }
    return postImageExtensions.any { ext ->
        end - dot - 1 == ext.length && regionMatches(dot + 1, ext, 0, ext.length, ignoreCase = true)
    }
}

private fun parseComments(raw: Any?): IntObjectMap<List<YamiboPostComment>> {
    if (raw == null || raw === JSONObject.NULL || (raw is JSONArray && raw.length() == 0)) return emptyIntObjectMap()
    val value = raw as? JSONObject ?: invalidResponse("百合会返回了无效的楼中点评数据")
    val comments = MutableIntObjectMap<List<YamiboPostComment>>(value.length())
    for (rawPostId in value.keys()) {
        val postId = rawPostId.decimalOrZero()
        if (postId <= 0) invalidResponse("百合会返回了无效的楼中点评数据")
        val list = value.opt(rawPostId) as? JSONArray ?: invalidResponse("百合会返回了无效的楼中点评数据")
        list.requireObjects("百合会返回了无效的楼中点评")
        comments[postId] = List(list.length()) { parseComment(list.getJSONObject(it), postId) }
    }
    return comments
}

private fun parseComment(value: JSONObject, expectedPostId: Int): YamiboPostComment {
    value.postPositive("id")
    value.postString("dateline")
    if (value.postPositive("pid") != expectedPostId) {
        invalidResponse("百合会楼中点评与楼层 ID 不一致")
    }
    value.postPositive("tid")
    return YamiboPostComment(
        author = parseCommentAuthor(value),
        message = value.postString("comment"),
    )
}

private fun parseSummaryAuthor(value: JSONObject): YamiboPostAuthor {
    val id = postOptionalPositive(value.opt("authorid"), "authorid")
    return YamiboPostAuthor(avatarForPostUser(id), id, value.postString("author"))
}

private fun parseFloorAuthor(value: JSONObject): YamiboPostAuthor {
    val id = postOptionalPositive(value.opt("authorid"), "authorid")
    val anonymous = value.postFlag("anonymous")
    value.postString("groupiconid", "")
    postOptionalPositive(value.opt("groupid"), "groupid")
    return YamiboPostAuthor(
        avatarUrl = if (anonymous) null else avatarForPostUser(id),
        id = if (anonymous) null else id,
        name = value.postString("author"),
    )
}

private fun parseCommentAuthor(value: JSONObject): YamiboPostAuthor {
    val id = postOptionalPositive(value.opt("authorid"), "authorid")
    val avatar = normalizePostUrl(value.postString("avatar", "")) ?: avatarForPostUser(id)
    return YamiboPostAuthor(avatar, id, value.postString("author"))
}

private fun parsePoll(raw: Any?): YamiboThreadPoll? {
    if (raw == null || raw == JSONObject.NULL || (raw is JSONArray && raw.length() == 0)) return null
    val value = raw as? JSONObject ?: invalidResponse("百合会返回了无效的投票数据")
    val options = value.opt("polloptions") as? JSONObject ?: invalidResponse("百合会返回了无效的投票数据")
    val expiration = when (val expirationRaw = value.opt("expirations")) {
        null, JSONObject.NULL, "" -> 0L
        else -> postScalarLong(expirationRaw, "expirations")
    }
    if (expiration !in 0..Long.MAX_VALUE / 1_000) invalidResponse("百合会投票数据包含无效的截止时间")
    return YamiboThreadPoll(
        canVote = value.postFlag("allowvote"),
        expiresAt = expiration.takeIf { it > 0 }?.times(1_000),
        maxChoices = value.postPositive("maxchoices"),
        multiple = value.postFlag("multiple"),
        options = buildList(options.length()) {
            for (key in options.keys()) {
                val option = options.opt(key) as? JSONObject ?: invalidResponse("百合会返回了无效的投票选项")
                add(YamiboPollOption(
                    color = parsePollColor(option.opt("color")),
                    id = option.postPositive("polloptionid"),
                    percentage = postDouble(option.opt("percent"), "percent").also {
                        if (it !in 0.0..100.0) invalidResponse("百合会投票数据包含无效的 percent 字段")
                    },
                    text = option.postString("polloption"),
                    voteCount = option.postNonNegative("votes"),
                ))
            }
        },
        resultsHiddenUntilVote = value.postFlag("visiblepoll"),
        voterCount = value.postNonNegative("voterscount"),
    )
}

private fun parsePollColor(raw: Any?): String? {
    if (raw == null || raw == JSONObject.NULL || raw == "") return null
    val value = raw as? String ?: invalidResponse("百合会投票数据包含无效的颜色字段")
    if (value.length != 6 || value.any { it !in '0'..'9' && it !in 'a'..'f' && it !in 'A'..'F' }) {
        invalidResponse("百合会投票数据包含无效的颜色字段")
    }
    return "#$value"
}

private fun normalizePostUrl(raw: String): String? {
    val value = raw.trim()
    if (value.isEmpty()) return null
    return when {
        value.startsWith("//") -> "https:$value"
        value.startsWith('/') -> "$YAMIBO_ORIGIN$value"
        value.startsWith("http://") || value.startsWith("https://") -> value
        else -> "$YAMIBO_ORIGIN/$value"
    }
}

private fun avatarForPostUser(id: Int?) = id?.let { "$YAMIBO_ORIGIN/uc_server/avatar.php?uid=$it&size=small" }

private fun JSONObject.postString(key: String, fallback: String? = null): String {
    val raw = opt(key)
    if (raw is String) return raw
    if ((raw == null || raw === JSONObject.NULL) && fallback != null) return fallback
    invalidResponse("百合会主题数据缺少有效的 $key 字段")
}

private fun JSONObject.postNonNegative(key: String): Int {
    val raw = opt(key)
    if (raw == null || raw === JSONObject.NULL || raw is String && raw.isEmpty()) return 0
    val value = postScalarInt(raw, key)
    if (value < 0) invalidPostInteger(key)
    return value
}

private fun JSONObject.postPositive(key: String): Int {
    val value = postScalarInt(opt(key), key)
    if (value <= 0) invalidPostInteger(key)
    return value
}

private fun JSONObject.postFlag(key: String) = postNonNegative(key) > 0

private fun invalidPostInteger(key: String): Nothing = invalidResponse("百合会主题数据包含无效的 $key 字段")

private fun postScalarInt(raw: Any?, field: String): Int = when (raw) {
    is String -> {
        val value = raw.unsignedDecimalOrNegative()
        if (value >= 0) value else raw.toIntOrNull() ?: invalidPostInteger(field)
    }
    is Int -> raw
    is Long -> if (raw in Int.MIN_VALUE..Int.MAX_VALUE) raw.toInt() else invalidPostInteger(field)
    else -> invalidPostInteger(field)
}

private fun postScalarLong(raw: Any?, field: String): Long = when (raw) {
    is Int -> raw.toLong()
    is Long -> raw
    is String -> raw.toLongOrNull()
    else -> null
} ?: invalidResponse("百合会主题数据包含无效的 $field 字段")

private fun postDouble(raw: Any?, field: String): Double = when (raw) {
    is Number -> raw.toDouble()
    is String -> raw.toDoubleOrNull()
    else -> null
}?.takeIf(Double::isFinite) ?: invalidResponse("百合会投票数据包含无效的 $field 字段")

private fun postOptionalPositive(raw: Any?, field: String): Int? {
    if (raw == null || raw === JSONObject.NULL || raw is String && (raw.isEmpty() || raw == "0") || raw == 0) return null
    val value = postScalarInt(raw, field)
    if (value <= 0) invalidResponse("百合会主题数据包含无效的 $field 字段")
    return value
}

private fun JSONArray.requireObjects(error: String) {
    for (i in 0 until length()) if (opt(i) !is JSONObject) invalidResponse(error)
}
