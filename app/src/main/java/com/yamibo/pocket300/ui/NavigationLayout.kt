package com.yamibo.pocket300.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal val LocalBottomBarPadding = compositionLocalOf { 0.dp }

@Stable
internal class BottomBarPaddingState(initial: Dp = 0.dp) {
    var padding by mutableStateOf(initial)
}

internal val LocalBottomBarPaddingState = staticCompositionLocalOf<BottomBarPaddingState?> { null }

@Composable
internal fun tabContentPadding(screenPadding: PaddingValues): PaddingValues {
    val bottomBarPadding = LocalBottomBarPaddingState.current?.padding ?: LocalBottomBarPadding.current
    return remember(screenPadding, bottomBarPadding) {
        screenPadding.withBottomBarPadding(bottomBarPadding)
    }
}

internal fun PaddingValues.withBottomBarPadding(bottomBarPadding: Dp): PaddingValues =
    object : PaddingValues by this {
        override fun calculateBottomPadding(): Dp =
            maxOf(this@withBottomBarPadding.calculateBottomPadding(), bottomBarPadding)
    }

internal fun shouldScrollTabToTopOnClick(currentRoute: String, targetRoute: String): Boolean =
    currentRoute == targetRoute

internal fun isTabVisible(route: String, isAuthenticated: Boolean): Boolean =
    route != "favorites" || isAuthenticated

internal fun shouldRedirectUnauthorizedRoute(
    currentRoute: String,
    isAuthenticated: Boolean,
    hasLocalCustomLists: Boolean,
): Boolean {
    if (isAuthenticated || currentRoute.isEmpty()) return false
    return when {
        currentRoute == "favorites" -> true
        currentRoute == "notifications" -> true
        currentRoute == "pm" || currentRoute.startsWith("pm/") -> true
        currentRoute.startsWith("my-replies/") -> true
        currentRoute.startsWith("search") -> true
        currentRoute == "custom-list/new" -> true
        currentRoute.startsWith("custom-list/") && currentRoute.endsWith("/edit") -> true
        currentRoute.startsWith("ratings/") -> true
        !hasLocalCustomLists && currentRoute.startsWith("custom-list/") -> true
        else -> false
    }
}
