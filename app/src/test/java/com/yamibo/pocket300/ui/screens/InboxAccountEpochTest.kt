package com.yamibo.pocket300.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class InboxAccountEpochTest {
    @Test
    fun keepsEpochWhenContentArrivesBeforeColdStartResolution() {
        val tracker = InboxAccountEpoch("auth_a")
        assertEquals(0, tracker.render("auth_a"))
        assertEquals(0, tracker.render("auth_a", "uid_1"))
        assertEquals(0, tracker.render("uid_1", "uid_1"))
    }

    @Test
    fun keepsEpochWhenSessionResolvesBeforeContentArrives() {
        val tracker = InboxAccountEpoch("auth_a")
        assertEquals(0, tracker.render("uid_1"))
        assertEquals(0, tracker.render("uid_1", "uid_1"))
        assertEquals(0, tracker.render("uid_1"))
    }

    @Test
    fun resetsOnConflictingResolutionEvenDuringLoadingFade() {
        val tracker = InboxAccountEpoch("auth_a")
        assertEquals(0, tracker.render("auth_a", "uid_1"))
        assertEquals(0, tracker.render("auth_a"))
        assertEquals(1, tracker.render("uid_2"))
        assertEquals(1, tracker.render("uid_2", "uid_2"))
    }

    @Test
    fun resetsWhenResponseOwnerChangesUnderSameUnresolvedCookie() {
        val tracker = InboxAccountEpoch("auth_a")
        assertEquals(0, tracker.render("auth_a", "uid_1"))
        assertEquals(1, tracker.render("auth_a", "uid_2"))
        assertEquals(1, tracker.render("uid_2", "uid_2"))
    }

    @Test
    fun incrementsOncePerAccountLogoutLoginAndCookieSwitch() {
        val tracker = InboxAccountEpoch("uid_1")
        assertEquals(0, tracker.render("uid_1", "uid_1"))
        assertEquals(1, tracker.render("uid_2"))
        assertEquals(1, tracker.render("uid_2", "uid_2"))
        assertEquals(2, tracker.render("guest"))
        assertEquals(3, tracker.render("auth_a", "uid_1"))
        assertEquals(4, tracker.render("auth_b"))
        assertEquals(4, tracker.render("uid_2"))
    }

    @Test
    fun discardedCompositionDoesNotAdvanceEpoch() {
        val tracker = InboxAccountEpoch("uid_1")
        assertEquals(1, tracker.nextEpoch("uid_2", null))
        assertEquals(0, tracker.render("uid_1", "uid_1"))
    }

    private fun InboxAccountEpoch.render(scope: String, owner: String? = null): Int {
        val epoch = nextEpoch(scope, owner)
        commit(scope, owner, epoch)
        return epoch
    }
}
