package com.yamibo.pocket300.ui.screens

import androidx.compose.material.icons.Icons
import com.yamibo.pocket300.api.YamiboForum
import com.yamibo.pocket300.api.YamiboForumCategory
import com.yamibo.pocket300.api.YamiboForumIndex
import com.yamibo.pocket300.ui.icons.AdminPanelSettings
import com.yamibo.pocket300.ui.icons.AutoStories
import com.yamibo.pocket300.ui.icons.Celebration
import com.yamibo.pocket300.ui.icons.EditNote
import com.yamibo.pocket300.ui.icons.Forum
import com.yamibo.pocket300.ui.icons.Headphones
import com.yamibo.pocket300.ui.icons.LiveTv
import com.yamibo.pocket300.ui.icons.LocalCafe
import com.yamibo.pocket300.ui.icons.MenuBook
import com.yamibo.pocket300.ui.icons.Palette
import com.yamibo.pocket300.ui.icons.ShoppingBag
import com.yamibo.pocket300.ui.icons.SportsEsports
import com.yamibo.pocket300.ui.icons.Theaters
import com.yamibo.pocket300.ui.icons.Translate
import org.junit.Assert.assertEquals
import org.junit.Test

class ForumIndexScreenTest {

    private fun forum(id: Int, name: String) = YamiboForum(
        id = id,
        name = name,
        postCount = 100,
        threadCount = 10,
        todayPostCount = 1,
        description = "",
    )

    @Test
    fun groupsForumCountsInThousandsWithoutLosingZeroes() {
        assertEquals("0", formatCount(0))
        assertEquals("999", formatCount(999))
        assertEquals("1,000", formatCount(1_000))
        assertEquals("10,001", formatCount(10_001))
        assertEquals("100,000", formatCount(100_000))
        assertEquals("1,234,567", formatCount(1_234_567))
        assertEquals("2,147,483,647", formatCount(Int.MAX_VALUE))
    }

    @Test
    fun mapsKnownForumIdsToDedicatedIcons() {
        assertEquals(Icons.Rounded.AdminPanelSettings, forumIconFor(forum(16, "管理版")))
        assertEquals(Icons.AutoMirrored.Rounded.MenuBook, forumIconFor(forum(370, "使用指南")))
        assertEquals(Icons.Rounded.LiveTv, forumIconFor(forum(5, "動漫區")))
    }

    @Test
    fun mapsSimplifiedAndTraditionalForumNamesToDistinctIcons() {
        assertEquals(Icons.Rounded.AutoStories, forumIconFor(forum(101, "中文百合漫画区")))
        assertEquals(Icons.Rounded.AutoStories, forumIconFor(forum(102, "日文百合漫畫區")))
        assertEquals(Icons.Rounded.EditNote, forumIconFor(forum(103, "文学区")))
        assertEquals(Icons.Rounded.EditNote, forumIconFor(forum(104, "原創小說")))
        assertEquals(Icons.Rounded.SportsEsports, forumIconFor(forum(105, "百合遊戲區")))
        assertEquals(Icons.Rounded.Palette, forumIconFor(forum(106, "美图画廊")))
        assertEquals(Icons.Rounded.Theaters, forumIconFor(forum(107, "影視區")))
        assertEquals(Icons.Rounded.Headphones, forumIconFor(forum(108, "音乐与广播剧")))
        assertEquals(Icons.Rounded.Translate, forumIconFor(forum(109, "翻譯資源區")))
        assertEquals(Icons.Rounded.ShoppingBag, forumIconFor(forum(110, "周边交易")))
        assertEquals(Icons.Rounded.Celebration, forumIconFor(forum(111, "周年活动")))
        assertEquals(Icons.Rounded.LocalCafe, forumIconFor(forum(112, "水区闲聊")))
    }

    @Test
    fun selectsByRulePriorityRatherThanKeywordPosition() {
        assertEquals(Icons.Rounded.AutoStories, forumIconFor(forum(101, "汉化动画漫画")))
        assertEquals(Icons.Rounded.SportsEsports, forumIconFor(forum(102, "音乐与GaL")))
        assertEquals(Icons.Rounded.LiveTv, forumIconFor(forum(5, "公告")))
    }

    @Test
    fun fallsBackToDefaultForumIconForUnknownBoard() {
        assertEquals(Icons.Rounded.Forum, forumIconFor(forum(999, "神秘板块")))
    }

    @Test
    fun findsLazyListItemIndexByCategoryAndForumKeyRespectingCollapsedCategories() {
        val index = YamiboForumIndex(
            categories = listOf(
                YamiboForumCategory(14, "庙堂", listOf(forum(16, "管理版"), forum(370, "使用指南"))),
                YamiboForumCategory(2, "江湖", listOf(forum(5, "動漫區"), forum(49, "文學區"))),
            ),
        )

        assertEquals(0, findItemIndexByKey(index, emptySet(), "category-14"))
        assertEquals(2, findItemIndexByKey(index, emptySet(), "370"))
        assertEquals(3, findItemIndexByKey(index, emptySet(), "category-2"))
        assertEquals(5, findItemIndexByKey(index, emptySet(), "49"))
        assertEquals(1, findItemIndexByKey(index, setOf(14), "category-2"))
        assertEquals(3, findItemIndexByKey(index, setOf(14), "49"))
        assertEquals(-1, findItemIndexByKey(index, setOf(14), "16"))
    }
}
