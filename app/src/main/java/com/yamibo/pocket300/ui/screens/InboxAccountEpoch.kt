package com.yamibo.pocket300.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember

internal class InboxAccountEpoch(private var scopeKey: String) {
    private var ownerScope: String? = null
    private var epoch = 0

    fun nextEpoch(nextScope: String, visibleOwner: String?): Int {
        val sameAccount = when {
            scopeKey == nextScope -> ownerScope == null || visibleOwner == null || ownerScope == visibleOwner
            scopeKey.startsWith("auth_") && nextScope.startsWith("uid_") -> ownerScope == null || ownerScope == nextScope
            else -> false
        }
        return if (sameAccount) epoch else epoch + 1
    }

    fun commit(nextScope: String, visibleOwner: String?, nextEpoch: Int) {
        // LoadContent keeps its last ready content during a fade, even when the screen is loading.
        if (visibleOwner != null || epoch != nextEpoch) ownerScope = visibleOwner
        scopeKey = nextScope
        epoch = nextEpoch
    }
}

@Composable
internal fun rememberInboxAccountEpoch(authScopeKey: String, visibleOwner: String?): Int {
    val tracker = remember { InboxAccountEpoch(authScopeKey) }
    // Reset the subtree in the switch frame, before the auth reload effect runs.
    val accountEpoch = tracker.nextEpoch(authScopeKey, visibleOwner)
    SideEffect { tracker.commit(authScopeKey, visibleOwner, accountEpoch) }
    return accountEpoch
}
