package com.yamibo.pocket300.ui

import androidx.compose.runtime.staticCompositionLocalOf
import com.yamibo.pocket300.data.ReadingHistoryEntry

internal val LocalReadingHistory = staticCompositionLocalOf<Map<Int, ReadingHistoryEntry>> {
    emptyMap()
}

internal const val RESUME_PROMPT_MIN_FLOOR = 4

internal fun lastReadFloor(
    threadId: Int,
    histories: Map<Int, ReadingHistoryEntry>,
): Int? = histories[threadId]?.lastReadFloor

internal fun resolveResumePromptFloor(
    initialFloor: Int,
    initialPostId: Int,
    lastReadFloor: Int?,
): Int? = lastReadFloor?.takeIf {
    initialFloor <= 0 && initialPostId <= 0 && it >= RESUME_PROMPT_MIN_FLOOR
}

internal fun resolveThreadNavigationRoute(
    route: String,
    lastReadFloor: Int?,
    autoResume: Boolean = false,
): String = if (autoResume && lastReadFloor != null && lastReadFloor >= RESUME_PROMPT_MIN_FLOOR) {
    routeWithLastReadFloor(route, lastReadFloor)
} else {
    route
}

internal fun routeWithLastReadFloor(route: String, floor: Int): String {
    val separator = if ('?' in route) '&' else '?'
    return "$route${separator}floor=${floor.coerceAtLeast(1)}"
}
