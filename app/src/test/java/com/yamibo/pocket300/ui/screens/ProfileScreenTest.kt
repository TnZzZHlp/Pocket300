package com.yamibo.pocket300.ui.screens

import com.yamibo.pocket300.api.GUEST_AUTH_SCOPE_KEY
import com.yamibo.pocket300.api.YamiboDailyCheckInState
import com.yamibo.pocket300.api.YamiboDailyCheckInStatus
import com.yamibo.pocket300.api.YamiboProfileField
import com.yamibo.pocket300.api.YamiboSession
import com.yamibo.pocket300.api.YamiboUserProfile
import com.yamibo.pocket300.ui.LoadState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ProfileScreenTest {
    @Test
    fun partitionsUserGroupHighlightMetricsAndRemainingDetails() {
        val partitioned = partitionProfileFields(
            listOf(
                YamiboProfileField("用户组", "百合控"),
                YamiboProfileField("注册时间", "2020-01-01"),
                YamiboProfileField("积分", "1280"),
                YamiboProfileField("主题", "12"),
                YamiboProfileField("回帖", "345"),
                YamiboProfileField("对象", "88"),
                YamiboProfileField("最后访问", "2026-11-29"),
            ),
        )

        assertEquals("百合控", partitioned.userGroup)
        assertEquals(
            listOf(
                YamiboProfileField("积分", "1280"),
                YamiboProfileField("对象", "88"),
                YamiboProfileField("主题", "12"),
                YamiboProfileField("回帖", "345"),
            ),
            partitioned.highlights,
        )
        assertEquals(
            listOf(
                YamiboProfileField("注册时间", "2020-01-01"),
                YamiboProfileField("最后访问", "2026-11-29"),
            ),
            partitioned.details,
        )
    }

    @Test
    fun handlesEmptyOrNonHighlightFieldsGracefully() {
        val partitioned = partitionProfileFields(
            listOf(YamiboProfileField("注册时间", "2020-01-01")),
        )

        assertNull(partitioned.userGroup)
        assertEquals(emptyList<YamiboProfileField>(), partitioned.highlights)
        assertEquals(listOf(YamiboProfileField("注册时间", "2020-01-01")), partitioned.details)
    }

    @Test
    fun preservesLoadedDataWhenRefreshFails() {
        val loaded = LoadState.Ready("cached")
        val failed = LoadState.Failed("network error")
        val updated = LoadState.Ready("fresh")

        assertEquals(loaded, mergeProfileRefresh(loaded, failed))
        assertEquals(updated, mergeProfileRefresh(loaded, updated))
        assertEquals(failed, mergeProfileRefresh(LoadState.Loading, failed))
    }

    @Test
    fun initialSessionReadMasksOtherScopesWithoutMutatingTheCache() {
        val store = ProfileCacheStore()
        val session = YamiboSession("a", "h", 10, 20, 42, "alice")
        assertEquals(LoadState.Loading, store.initialSessionState(GUEST_AUTH_SCOPE_KEY))
        store.saveSession(session)

        assertEquals(LoadState.Loading, store.initialSessionState("uid_43"))
        assertEquals(LoadState.Loading, store.initialSessionState("auth_pending"))
        assertEquals(LoadState.Ready(null), store.initialSessionState(GUEST_AUTH_SCOPE_KEY))
        assertEquals(LoadState.Ready(session), store.initialSessionState("uid_42"))
    }

    @Test
    fun expiresSessionAndProfileCacheAfterTtlAndKeepsCheckedInForSameDay() {
        var now = 10_000L
        var today = LocalDate.of(2026, 11, 30)
        val store = ProfileCacheStore(
            clockMillis = { now },
            dayProvider = { today },
            ttlMillis = 120_000L,
        )
        val session = YamiboSession("a", "h", 10, 20, 42, "alice")
        val profile = YamiboUserProfile("a", "alice", emptyList(), "https://bbs.yamibo.com", 42)

        assertFalse(store.isSessionFresh())
        store.saveSession(session)
        store.saveProfile(42, profile)
        store.saveCheckIn(42, YamiboDailyCheckInStatus(YamiboDailyCheckInState.AVAILABLE))

        assertTrue(store.isSessionFresh())
        assertTrue(store.isProfileFresh(42))
        assertTrue(store.isCheckInFresh(42))

        now += 120_000L
        assertFalse(store.isSessionFresh())
        assertFalse(store.isProfileFresh(42))
        assertFalse(store.isCheckInFresh(42))

        store.saveCheckIn(42, YamiboDailyCheckInStatus(YamiboDailyCheckInState.CHECKED_IN))
        now += 3_600_000L
        assertTrue(store.isCheckInFresh(42))

        today = today.plusDays(1)
        assertFalse(store.isCheckInFresh(42))
    }
}
