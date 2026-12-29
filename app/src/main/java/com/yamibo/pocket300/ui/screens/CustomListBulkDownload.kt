package com.yamibo.pocket300.ui.screens

import com.yamibo.pocket300.data.CustomListThread
import com.yamibo.pocket300.data.download.ThreadDownloadKey
import com.yamibo.pocket300.data.download.ThreadDownloadManager
import com.yamibo.pocket300.data.download.ThreadDownloadPhase
import com.yamibo.pocket300.data.download.ThreadDownloadRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class CustomListBulkDownloadAction {
    SKIP,
    RETRY,
    PREPARE,
}

internal data class CustomListBulkDownloadProgress(
    val completedCount: Int,
    val totalCount: Int,
)

internal data class CustomListBulkDownloadResult(
    val queuedCount: Int,
    val skippedCount: Int,
    val failedThreadIds: Set<Int>,
) {
    val failedCount: Int get() = failedThreadIds.size
}

internal fun customListBulkDownloadAction(
    phase: ThreadDownloadPhase?,
    hasCompletedDownload: Boolean,
): CustomListBulkDownloadAction {
    if (hasCompletedDownload) return CustomListBulkDownloadAction.SKIP
    return when (phase) {
        null -> CustomListBulkDownloadAction.PREPARE
        ThreadDownloadPhase.FAILED -> CustomListBulkDownloadAction.RETRY
        ThreadDownloadPhase.QUEUED,
        ThreadDownloadPhase.FETCHING_PAGES,
        ThreadDownloadPhase.DOWNLOADING_IMAGES,
        ThreadDownloadPhase.COMPLETED,
        -> CustomListBulkDownloadAction.SKIP
    }
}

internal fun selectedCustomListThreadsInDisplayOrder(
    displayedThreads: List<CustomListThread>,
    selectedThreadIds: Set<Int>,
): List<CustomListThread> = displayedThreads.filter { it.threadId in selectedThreadIds }

internal suspend fun enqueueCustomListThreadDownloads(
    threads: List<CustomListThread>,
    manager: ThreadDownloadManager,
    onProgress: (completedCount: Int, totalCount: Int) -> Unit,
    onFailure: (threadId: Int, failure: Exception) -> Unit,
): CustomListBulkDownloadResult = withContext(Dispatchers.Default) {
    manager.awaitInitialized()
    val statuses = manager.statuses.value
    val requests = ArrayList<ThreadDownloadRequest>(threads.size)
    val prepared = enqueueCustomListThreadDownloads(
        threads = threads,
        actionFor = { id ->
            val status = statuses[ThreadDownloadKey(id)]
            customListBulkDownloadAction(status?.phase, status?.completed != null)
        },
        retry = { id -> statuses[ThreadDownloadKey(id)]?.request?.let(requests::add) ?: false },
        enqueueIfMissing = { requests.add(ThreadDownloadRequest.create(it)) },
        onProgress = { _, _ -> },
        onFailure = onFailure,
    )
    onProgress(prepared.skippedCount + prepared.failedThreadIds.size, threads.size)
    val batch = manager.enqueueIfMissing(requests)
    val failed = prepared.failedThreadIds.toMutableSet()
    for ((key, failure) in batch.failures) {
        failed.add(key.threadId)
        onFailure(key.threadId, failure)
    }
    onProgress(threads.size, threads.size)
    CustomListBulkDownloadResult(
        queuedCount = batch.queuedCount,
        skippedCount = prepared.skippedCount + requests.size - batch.queuedCount - batch.failures.size,
        failedThreadIds = failed,
    )
}

internal suspend fun enqueueCustomListThreadDownloads(
    threads: List<CustomListThread>,
    actionFor: (threadId: Int) -> CustomListBulkDownloadAction,
    retry: suspend (threadId: Int) -> Boolean,
    enqueueIfMissing: suspend (thread: CustomListThread) -> Boolean,
    onProgress: (completedCount: Int, totalCount: Int) -> Unit = { _, _ -> },
    onFailure: (threadId: Int, failure: Exception) -> Unit = { _, _ -> },
): CustomListBulkDownloadResult {
    val targets = threads.distinctBy(CustomListThread::threadId)
    var queuedCount = 0
    var skippedCount = 0
    val failedThreadIds = linkedSetOf<Int>()

    targets.forEachIndexed { index, thread ->
        try {
            when (actionFor(thread.threadId)) {
                CustomListBulkDownloadAction.SKIP -> skippedCount++
                CustomListBulkDownloadAction.RETRY -> {
                    val queued = retry(thread.threadId) || enqueueIfMissing(thread)
                    if (queued) queuedCount++ else skippedCount++
                }
                CustomListBulkDownloadAction.PREPARE -> {
                    val queued = enqueueIfMissing(thread)
                    if (queued) queuedCount++ else skippedCount++
                }
            }
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: Exception) {
            failedThreadIds += thread.threadId
            onFailure(thread.threadId, failure)
        } finally {
            onProgress(index + 1, targets.size)
        }
    }

    return CustomListBulkDownloadResult(
        queuedCount = queuedCount,
        skippedCount = skippedCount,
        failedThreadIds = failedThreadIds,
    )
}
