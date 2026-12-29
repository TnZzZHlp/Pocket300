package com.yamibo.pocket300.data

import com.yamibo.pocket300.logging.AppLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive

internal const val CUSTOM_LIST_AUTO_REFRESH_BETWEEN_LISTS_MILLIS = 10_000L
private const val MAX_FOREGROUND_AUTO_REFRESH_CHECK_DELAY_MILLIS = 60_000L
private const val MILLIS_PER_HOUR = 60 * 60 * 1_000L

internal object CustomListRefreshEvents {
    private val mutableRefreshedListIds = MutableSharedFlow<Long>(extraBufferCapacity = 64)
    private val mutableActiveListId = MutableStateFlow<Long?>(null)

    val refreshedListIds = mutableRefreshedListIds.asSharedFlow()
    val activeListId = mutableActiveListId.asStateFlow()

    suspend fun trackRefresh(listId: Long, refresh: suspend () -> Int): Int {
        mutableActiveListId.value = listId
        return try {
            refresh()
        } finally {
            mutableActiveListId.value = null
        }
    }

    fun notifyRefreshed(listId: Long) {
        mutableRefreshedListIds.tryEmit(listId)
    }
}

internal class CustomListAutoRefreshScheduler(
    private val loadLists: suspend () -> List<CustomThreadList>,
    private val refresh: suspend (CustomThreadList) -> Unit,
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val betweenListDelayMillis: Long = CUSTOM_LIST_AUTO_REFRESH_BETWEEN_LISTS_MILLIS,
    private val waitForNextRefresh: suspend (Long) -> Unit = ::delay,
    private val loadSchedules: (suspend () -> List<CustomListAutoRefreshSchedule>)? = null,
    private val loadListById: (suspend (Long) -> CustomThreadList?)? = null,
) {
    suspend fun refreshContinuously() {
        while (currentCoroutineContext().isActive) {
            refreshDueLists()
            waitForNextRefresh(nextRefreshCheckDelay())
        }
    }

    suspend fun refreshAllLists(
        lists: List<CustomThreadList>,
        onProgress: ((index: Int, total: Int, list: CustomThreadList) -> Unit)? = null,
    ): List<CustomThreadList> = refreshLists(lists, onProgress)

    suspend fun refreshDueLists() {
        val now = nowMillis()
        val schedulesLoader = loadSchedules
        val listByIdLoader = loadListById
        val dueLists = if (schedulesLoader != null && listByIdLoader != null) {
            val dueIds = loadSchedulesOrEmpty(schedulesLoader)
                .filter { millisUntilAutoRefresh(it.lastSyncedAt, it.autoRefreshIntervalHours, now) == 0L }
                .map { it.id }
            if (dueIds.isEmpty()) {
                emptyList()
            } else {
                dueIds.mapNotNull { id ->
                    try {
                        listByIdLoader(id)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        AppLogger.error(TAG, error) { "Could not load custom list $id for automatic refresh" }
                        null
                    }
                }
            }
        } else {
            loadListsOrEmpty().filter { it.isAutoRefreshDue(now) }
        }
        AppLogger.debug(TAG) { "Found ${dueLists.size} custom lists due for automatic refresh" }
        refreshLists(dueLists)
    }

    private suspend fun refreshLists(
        lists: List<CustomThreadList>,
        onProgress: ((index: Int, total: Int, list: CustomThreadList) -> Unit)? = null,
    ): List<CustomThreadList> {
        val failedLists = mutableListOf<CustomThreadList>()
        lists.forEachIndexed { index, list ->
            currentCoroutineContext().ensureActive()
            onProgress?.invoke(index + 1, lists.size, list)
            try {
                refresh(list)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                failedLists += list
                AppLogger.warn(TAG, error) {
                    "Automatic refresh failed for custom list ${list.id}; continuing with remaining lists"
                }
                // Continue refreshing the remaining lists.
            }
            if (index < lists.lastIndex) {
                waitForNextRefresh(betweenListDelayMillis)
            }
        }
        return failedLists
    }

    private suspend fun nextRefreshCheckDelay(): Long {
        val now = nowMillis()
        val schedulesLoader = loadSchedules
        val nextDueIn = if (schedulesLoader != null) {
            loadSchedulesOrEmpty(schedulesLoader)
                .minOfOrNull { millisUntilAutoRefresh(it.lastSyncedAt, it.autoRefreshIntervalHours, now) }
                ?: MAX_FOREGROUND_AUTO_REFRESH_CHECK_DELAY_MILLIS
        } else {
            loadListsOrEmpty()
                .minOfOrNull { it.millisUntilAutoRefresh(now) }
                ?: MAX_FOREGROUND_AUTO_REFRESH_CHECK_DELAY_MILLIS
        }
        return nextDueIn.coerceIn(
            betweenListDelayMillis,
            MAX_FOREGROUND_AUTO_REFRESH_CHECK_DELAY_MILLIS,
        )
    }

    private suspend fun loadSchedulesOrEmpty(
        loader: suspend () -> List<CustomListAutoRefreshSchedule>,
    ): List<CustomListAutoRefreshSchedule> = try {
        loader()
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        AppLogger.error(TAG, error) { "Could not load custom list schedules for automatic refresh" }
        emptyList()
    }

    private suspend fun loadListsOrEmpty(): List<CustomThreadList> = try {
        loadLists()
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        AppLogger.error(TAG, error) { "Could not load custom lists for automatic refresh" }
        emptyList()
    }

    private companion object {
        const val TAG = "CustomListRefresh"
    }
}

internal fun CustomThreadList.isAutoRefreshDue(now: Long): Boolean =
    millisUntilAutoRefresh(now) == 0L

internal fun CustomThreadList.millisUntilAutoRefresh(now: Long): Long =
    millisUntilAutoRefresh(lastSyncedAt, autoRefreshIntervalHours, now)

internal fun millisUntilAutoRefresh(
    lastSyncedAt: Long?,
    autoRefreshIntervalHours: Int,
    now: Long,
): Long {
    val lastSynced = lastSyncedAt ?: return 0
    val intervalMillis = autoRefreshIntervalHours.coerceAtLeast(1).toLong() * MILLIS_PER_HOUR
    return (lastSynced + intervalMillis - now).coerceAtLeast(0)
}
