package com.yamibo.pocket300.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class LocalSearchMatcherTest {
    @Test
    fun directAndPreparedQueriesPreserveUnicodeCaseAndSeparatorRules() {
        val title = "漫画Kelvin İSTANBUL"
        val author = "Σς ſmith \uD801\uDC00"
        for (query in listOf("　漫画\tkelvin istanbul σσ smith　", "\uD801\uDC28", "漫画\u00a0kelvin", "漫画 缺失", "  ")) {
            val expected = query.trim().split(Regex("\\s+")).all {
                title.contains(it, ignoreCase = true) || author.contains(it, ignoreCase = true)
            }
            assertEquals(query, expected, matchesLocalSearch(query, title, author))
            assertEquals(query, expected, LocalSearchMatcher(query).matches(title, author))
        }
    }
}
