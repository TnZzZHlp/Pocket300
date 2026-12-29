package com.yamibo.pocket300.ui.viewmodels

import androidx.collection.MutableIntSet
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yamibo.pocket300.api.GetThreadPostsInput
import com.yamibo.pocket300.api.POST_RATING_REASON_MAX_LENGTH
import com.yamibo.pocket300.api.YamiboPost
import com.yamibo.pocket300.api.YamiboPostComment
import com.yamibo.pocket300.api.YamiboPostRatingForm
import com.yamibo.pocket300.api.YamiboPostRatingOption
import com.yamibo.pocket300.api.YamiboThreadPostsPage
import com.yamibo.pocket300.api.postRatingReasonLength
import com.yamibo.pocket300.ui.LoadState
import com.yamibo.pocket300.ui.api
import com.yamibo.pocket300.ui.firstPostIndex
import com.yamibo.pocket300.ui.hasIncreasingPostIds
import com.yamibo.pocket300.ui.lowerBoundPostId
import com.yamibo.pocket300.ui.load
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Immutable
internal data class ThreadContent(
    val page: YamiboThreadPostsPage,
    val posts: List<YamiboPost>,
    val isLoadingMore: Boolean = false,
)

internal data class PostRatingTarget(
    val threadId: Int,
    val postId: Int,
    val postNumber: Int,
    val authorName: String,
    val isOriginalPost: Boolean,
)

internal data class PostRatingDialogState(
    val target: PostRatingTarget,
    val formState: LoadState<YamiboPostRatingForm> = LoadState.Loading,
    val scores: Map<Int, Int> = emptyMap(),
    val reason: String = "",
    val sendReasonPm: Boolean = false,
    val submitting: Boolean = false,
)

internal sealed interface PostRatingResult {
    data class Submitted(val refreshSucceeded: Boolean) : PostRatingResult
    data class Failed(val message: String) : PostRatingResult
}

internal class ThreadPostsRequestTracker {
    private var lastInput: GetThreadPostsInput? = null

    fun shouldLoad(input: GetThreadPostsInput): Boolean {
        if (input == lastInput) return false
        lastInput = input
        return true
    }

    fun invalidate() {
        lastInput = null
    }
}

internal class ThreadViewModel : ViewModel() {
    var state: LoadState<ThreadContent> by mutableStateOf(LoadState.Loading)
        private set

    var isRefreshing by mutableStateOf(false)
        private set

    var postRatingDialogState: PostRatingDialogState? by mutableStateOf(null)
        private set

    var postRatingResult: PostRatingResult? by mutableStateOf(null)
        private set

    private val requestTracker = ThreadPostsRequestTracker()
    private var loadJob: Job? = null
    private var postRatingFormJob: Job? = null
    private var postRatingSubmitJob: Job? = null
    private val pendingPostUpdates = mutableMapOf<Int, YamiboPost>()
    private var postRatingFormGeneration = 0
    private var requestGeneration = 0
    private var replaceOnNextLoad = false

    fun loadPosts(input: GetThreadPostsInput) {
        if (!requestTracker.shouldLoad(input)) return
        loadJob?.cancel()
        val generation = ++requestGeneration
        val replaceExisting = replaceOnNextLoad.also { replaceOnNextLoad = false }
        val previous = (state as? LoadState.Ready)?.value
        val refreshing = isRefreshing || replaceExisting
        if (replaceExisting && previous != null) {
            isRefreshing = true
        }
        if (input.page == 1 && !replaceExisting) {
            if (!refreshing || previous == null) state = LoadState.Loading
        } else if (previous != null) {
            state = LoadState.Ready(previous.copy(isLoadingMore = !replaceExisting))
        }
        loadJob = viewModelScope.launch {
            try {
                state = when (
                    val result = load {
                        api.posts.getThreadPosts(input, forceRefresh = refreshing && !replaceExisting)
                    }
                ) {
                    is LoadState.Ready -> {
                        val mergedPosts = mergeLoadedThreadPosts(
                            loaded = result.value.posts,
                            page = input.page,
                            replaceExisting = replaceExisting,
                        ) {
                            (state as? LoadState.Ready)?.value?.posts ?: previous?.posts.orEmpty()
                        }
                        LoadState.Ready(
                            ThreadContent(
                                page = result.value,
                                posts = applyPendingPostUpdates(mergedPosts, pendingPostUpdates),
                            ),
                        )
                    }
                    is LoadState.Failed -> retainThreadContentAfterLoadFailure(
                        previous = previous,
                        failure = result,
                        page = input.page,
                        refreshing = refreshing,
                    )
                    LoadState.Loading -> LoadState.Loading
                }
            } finally {
                if (generation == requestGeneration) isRefreshing = false
            }
        }
    }

    fun preparePageJump() {
        replaceOnNextLoad = true
        invalidate()
    }

    fun refresh() {
        isRefreshing = true
        requestGeneration++
        invalidate()
    }

    fun updatePostComments(postId: Int, comments: List<YamiboPostComment>): Boolean {
        val content = (state as? LoadState.Ready)?.value ?: return false
        val updatedPosts = replacePostComments(content.posts, postId, comments)
        if (updatedPosts === content.posts) return false
        state = LoadState.Ready(content.copy(posts = updatedPosts))
        return true
    }

    fun updatePost(post: YamiboPost): Boolean {
        val content = (state as? LoadState.Ready)?.value ?: return false
        val updatedPosts = replacePost(content.posts, post)
        if (updatedPosts === content.posts) return false
        state = LoadState.Ready(content.copy(posts = updatedPosts))
        return true
    }

    fun openPostRating(post: YamiboPost) {
        val current = postRatingDialogState
        if (
            current?.submitting == true ||
            postRatingSubmitJob?.isActive == true ||
            postRatingResult != null
        ) {
            return
        }
        val target = postRatingTarget(post)
        if (current?.target == target) return

        cancelPostRatingFormLoad()
        postRatingDialogState = createPostRatingDialogState(post)
        loadPostRatingForm(target)
    }

    fun retryPostRatingForm() {
        val current = postRatingDialogState ?: return
        if (current.submitting || postRatingFormJob?.isActive == true) return

        postRatingDialogState = current.copy(formState = LoadState.Loading)
        loadPostRatingForm(current.target)
    }

    fun updatePostRatingScore(creditId: Int, score: Int) {
        val current = postRatingDialogState ?: return
        postRatingDialogState = withPostRatingScore(current, creditId, score)
    }

    fun updatePostRatingReason(reason: String) {
        val current = postRatingDialogState ?: return
        postRatingDialogState = withPostRatingReason(current, reason)
    }

    fun updatePostRatingSendReasonPm(sendReasonPm: Boolean) {
        val current = postRatingDialogState ?: return
        postRatingDialogState = withPostRatingSendReasonPm(current, sendReasonPm)
    }

    fun dismissPostRating() {
        val current = postRatingDialogState ?: return
        if (current.submitting) return
        cancelPostRatingFormLoad()
        postRatingDialogState = null
    }

    fun submitPostRating() {
        val current = postRatingDialogState ?: return
        val form = (current.formState as? LoadState.Ready)?.value ?: return
        if (
            postRatingSubmitJob?.isActive == true ||
            postRatingResult != null ||
            !canSubmitPostRating(current)
        ) {
            return
        }

        val target = current.target
        val scores = current.scores
        val reason = current.reason
        val sendReasonPm = current.sendReasonPm
        postRatingDialogState = current.copy(submitting = true)
        postRatingSubmitJob = viewModelScope.launch {
            when (
                val result = load {
                    api.posts.ratePost(
                        form = form,
                        scores = scores,
                        reason = reason,
                        sendReasonPm = sendReasonPm,
                    )
                }
            ) {
                is LoadState.Ready -> {
                    postRatingDialogState = null
                    cancelPostRatingFormLoad()
                    val refreshed = load {
                        api.posts.getPost(target.threadId, target.postId)
                    }
                    val refreshSucceeded = refreshed is LoadState.Ready
                    if (refreshed is LoadState.Ready) {
                        val ratingsCount = if (refreshed.value.ratingCount == 0) {
                            when (
                                val ratings = load {
                                    api.posts.getPostRatings(target.threadId, target.postId)
                                }
                            ) {
                                is LoadState.Ready -> ratings.value.size
                                is LoadState.Failed, LoadState.Loading -> null
                            }
                        } else {
                            null
                        }
                        updateOrDeferPost(
                            withSubmittedPostRating(
                                post = refreshed.value,
                                ratingsCount = ratingsCount,
                            ),
                        )
                    }
                    postRatingResult = PostRatingResult.Submitted(refreshSucceeded)
                }

                is LoadState.Failed -> {
                    postRatingDialogState
                        ?.takeIf { it.target == target && it.submitting }
                        ?.let { postRatingDialogState = it.copy(submitting = false) }
                    postRatingResult = PostRatingResult.Failed(result.message)
                }

                LoadState.Loading -> Unit
            }
        }
    }

    fun consumePostRatingResult(): PostRatingResult? {
        val result = postRatingResult
        postRatingResult = null
        return result
    }

    fun invalidate() {
        loadJob?.cancel()
        requestTracker.invalidate()
    }

    private fun loadPostRatingForm(target: PostRatingTarget) {
        postRatingFormJob?.cancel()
        val generation = ++postRatingFormGeneration
        postRatingFormJob = viewModelScope.launch {
            val result = load {
                api.posts.getPostRatingForm(target.threadId, target.postId)
            }
            val current = postRatingDialogState ?: return@launch
            if (
                generation != postRatingFormGeneration ||
                current.target != target ||
                current.submitting
            ) {
                return@launch
            }
            postRatingDialogState = withPostRatingFormResult(current, result)
        }
    }

    private fun cancelPostRatingFormLoad() {
        postRatingFormGeneration++
        postRatingFormJob?.cancel()
        postRatingFormJob = null
    }

    private fun updateOrDeferPost(post: YamiboPost) {
        pendingPostUpdates[post.id] = post
        if (updatePost(post)) {
            pendingPostUpdates.remove(post.id)
        }
    }
}

internal fun postRatingTarget(post: YamiboPost) = PostRatingTarget(
    threadId = post.threadId,
    postId = post.id,
    postNumber = post.number,
    authorName = post.author.name,
    isOriginalPost = post.isOriginalPost,
)

internal fun createPostRatingDialogState(post: YamiboPost) = PostRatingDialogState(
    target = postRatingTarget(post),
)

internal fun withPostRatingFormResult(
    state: PostRatingDialogState,
    result: LoadState<YamiboPostRatingForm>,
): PostRatingDialogState {
    if (result !is LoadState.Ready) return state.copy(formState = result)

    val initialized = state.scores.isNotEmpty()
    val form = result.value
    return state.copy(
        formState = result,
        scores = form.options.associate { option ->
            val previousScore = state.scores[option.creditId] ?: 0
            option.creditId to if (isAllowedPostRatingScore(option, previousScore)) {
                previousScore
            } else {
                0
            }
        },
        sendReasonPm = when {
            !initialized -> form.sendReasonPmByDefault
            form.sendReasonPmLocked -> form.sendReasonPmByDefault
            else -> state.sendReasonPm
        },
    )
}

internal fun withPostRatingScore(
    state: PostRatingDialogState,
    creditId: Int,
    score: Int,
): PostRatingDialogState {
    if (state.submitting) return state
    val form = (state.formState as? LoadState.Ready)?.value ?: return state
    val option = form.options.firstOrNull { it.creditId == creditId } ?: return state
    if (!isAllowedPostRatingScore(option, score)) return state
    if (state.scores[creditId] == score) return state
    return state.copy(scores = state.scores + (creditId to score))
}

internal fun withPostRatingReason(
    state: PostRatingDialogState,
    reason: String,
): PostRatingDialogState {
    if (
        state.submitting ||
        postRatingReasonLength(reason) > POST_RATING_REASON_MAX_LENGTH
    ) {
        return state
    }
    if (state.reason == reason) return state
    return state.copy(reason = reason)
}

internal fun withPostRatingSendReasonPm(
    state: PostRatingDialogState,
    sendReasonPm: Boolean,
): PostRatingDialogState {
    if (state.submitting) return state
    val form = (state.formState as? LoadState.Ready)?.value ?: return state
    if (form.sendReasonPmLocked || state.sendReasonPm == sendReasonPm) return state
    return state.copy(sendReasonPm = sendReasonPm)
}

internal fun canSubmitPostRating(state: PostRatingDialogState): Boolean {
    if (
        state.submitting ||
        postRatingReasonLength(state.reason.trim()) > POST_RATING_REASON_MAX_LENGTH
    ) {
        return false
    }
    val form = (state.formState as? LoadState.Ready)?.value ?: return false
    if (form.threadId != state.target.threadId || form.postId != state.target.postId) return false
    if (form.sendReasonPmLocked && state.sendReasonPm != form.sendReasonPmByDefault) return false
    return hasValidPostRatingScores(form, state.scores)
}

internal fun hasValidPostRatingScores(
    form: YamiboPostRatingForm,
    scores: Map<Int, Int>,
): Boolean {
    var matched = 0
    var hasScore = false
    for (i in form.options.indices) {
        val option = form.options[i]
        val score = scores[option.creditId] ?: continue
        if (!isAllowedPostRatingScore(option, score)) return false
        matched++
        if (score != 0) hasScore = true
    }
    return hasScore && matched == scores.size
}

internal fun isAllowedPostRatingScore(
    option: YamiboPostRatingOption,
    score: Int,
): Boolean = score == 0 ||
    (
        score in option.minScore..option.maxScore &&
        kotlin.math.abs(score.toLong()) <= option.remainingToday.toLong()
        )

internal fun withSubmittedPostRating(
    post: YamiboPost,
    ratingsCount: Int?,
): YamiboPost {
    require(ratingsCount == null || ratingsCount >= 0) {
        "ratingsCount must not be negative"
    }
    val correctedCount = maxOf(post.ratingCount, ratingsCount ?: 0, 1)
    return if (correctedCount == post.ratingCount) {
        post
    } else {
        post.copy(ratingCount = correctedCount)
    }
}

internal suspend fun mergeLoadedThreadPosts(
    loaded: List<YamiboPost>,
    page: Int,
    replaceExisting: Boolean,
    currentPosts: () -> List<YamiboPost>,
): List<YamiboPost> {
    val existing = currentPosts()
    if (existing.size + loaded.size < 100) {
        return mergeThreadPosts(existing, loaded, page, replaceExisting)
    }
    val merged = withContext(Dispatchers.Default) {
        mergeThreadPosts(existing, loaded, page, replaceExisting)
    }
    val latest = currentPosts()
    if (latest === existing) return merged

    val edits = latest.filterIndexed { index, post -> post !== existing.getOrNull(index) }
    return replacePosts(merged, edits)
}

internal fun mergeThreadPosts(
    existing: List<YamiboPost>,
    loaded: List<YamiboPost>,
    page: Int,
    replaceExisting: Boolean = false,
): List<YamiboPost> {
    require(page > 0) { "page must be a positive integer" }
    if (page == 1 || replaceExisting) return loaded
    if (loaded.isEmpty() && existing.size <= 1) return existing

    if (loaded.hasIncreasingPostIds() && existing.hasIncreasingPostIds()) {
        if (loaded.isEmpty()) return existing
        var index = existing.lowerBoundPostId(loaded[0].id)
        var result: ArrayList<YamiboPost>? = null
        for (i in loaded.indices) {
            val post = loaded[i]
            while (index < existing.size && existing[index].id < post.id) index++
            if (index < existing.size && existing[index].id == post.id) continue
            if (result == null) {
                result = ArrayList(existing.size + loaded.size - i)
                result.addAll(existing)
            }
            result.add(post)
        }
        return result ?: existing
    }

    val capacity = existing.size + loaded.size
    val seenIds = MutableIntSet(capacity)
    fun copyExistingPrefix(count: Int): ArrayList<YamiboPost> {
        val result = ArrayList<YamiboPost>(capacity)
        val iterator = existing.iterator()
        repeat(count) { result.add(iterator.next()) }
        return result
    }

    var merged: ArrayList<YamiboPost>? = null
    for ((index, post) in existing.withIndex()) {
        if (seenIds.add(post.id)) {
            merged?.add(post)
        } else if (merged == null) {
            merged = copyExistingPrefix(index)
        }
    }
    for (post in loaded) {
        if (!seenIds.add(post.id)) continue
        val result = merged ?: copyExistingPrefix(existing.size).also { merged = it }
        result.add(post)
    }
    return merged ?: existing
}

internal fun retainThreadContentAfterLoadFailure(
    previous: ThreadContent?,
    failure: LoadState.Failed,
    page: Int,
    refreshing: Boolean,
): LoadState<ThreadContent> {
    require(page > 0) { "page must be a positive integer" }
    return if (previous != null && (page > 1 || refreshing)) {
        LoadState.Ready(previous.copy(isLoadingMore = false))
    } else {
        failure
    }
}

internal fun replacePost(
    posts: List<YamiboPost>,
    post: YamiboPost,
): List<YamiboPost> {
    val targetIndex = posts.firstPostIndex(post.id)
    if (targetIndex < 0) return posts
    return ArrayList(posts).apply {
        this[targetIndex] = post
    }
}

internal fun applyPendingPostUpdates(
    posts: List<YamiboPost>,
    pendingPostUpdates: MutableMap<Int, YamiboPost>,
): List<YamiboPost> {
    if (pendingPostUpdates.isEmpty()) return posts
    val appliedIds = MutableIntSet()
    val updated = replacePosts(posts) { post ->
        pendingPostUpdates[post.id]?.also { appliedIds.add(post.id) }
    }
    appliedIds.forEach { pendingPostUpdates.remove(it) }
    return updated
}

internal fun replacePosts(
    posts: List<YamiboPost>,
    replacements: List<YamiboPost>,
): List<YamiboPost> {
    if (replacements.isEmpty()) return posts
    val byId = replacements.associateBy(YamiboPost::id)
    return replacePosts(posts) { byId[it.id] }
}

private inline fun replacePosts(
    posts: List<YamiboPost>,
    replacementFor: (YamiboPost) -> YamiboPost?,
): List<YamiboPost> {
    var updated: ArrayList<YamiboPost>? = null
    for ((index, post) in posts.withIndex()) {
        val replacement = replacementFor(post) ?: continue
        if (replacement == post) continue
        if (updated == null) updated = ArrayList(posts)
        updated[index] = replacement
    }
    return updated ?: posts
}

internal fun replacePostComments(
    posts: List<YamiboPost>,
    postId: Int,
    comments: List<YamiboPostComment>,
): List<YamiboPost> {
    require(postId > 0) { "postId must be a positive integer" }
    val targetIndex = posts.firstPostIndex(postId)
    if (targetIndex < 0) return posts
    return ArrayList(posts).apply {
        this[targetIndex] = this[targetIndex].copy(comments = comments)
    }
}
