package com.yamibo.pocket300.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateCheckerTest {
    @Test
    fun parsesStableGitHubRelease() {
        val json = """
            {
              "tag_name": "v1.8.0",
              "html_url": "https://github.com/TnZzZHlp/Pocket300/releases/tag/v1.8.0",
              "draft": false,
              "prerelease": false
            }
        """.trimIndent()
        assertEquals(
            AvailableAppUpdate(
                tagName = "v1.8.0",
                versionName = "1.8.0",
                releaseUrl = "https://github.com/TnZzZHlp/Pocket300/releases/tag/v1.8.0",
                releaseNotes = "",
            ),
            parseGitHubLatestRelease(json),
        )
    }

    @Test
    fun prefersChineseReleaseNotesAndKeepsTheirStructure() {
        val json = """
            {
              "tag_name": "v1.8.0",
              "html_url": "https://example.com/releases/v1.8.0",
              "body": "## What's Changed\r\n- Ignore this section\r\n\r\n### **更新内容**\r\n- **新增**检查更新\r\n* 优化 `Release` 展示\r\n\r\n \r\n#### 修复\r\n- 修复空响应\r\n\r\n### Contributors\r\n- Ignore these too"
            }
        """.trimIndent()

        assertEquals(
            "更新内容\n• 新增检查更新\n• 优化 Release 展示\n\n修复\n• 修复空响应",
            parseGitHubLatestRelease(json)?.releaseNotes,
        )
    }

    @Test
    fun formatsUnsectionedNotesAndDropsFullChangelogLinks() {
        val json = """
            {
              "tag_name": "v1.8.0",
              "html_url": "https://example.com/releases/v1.8.0",
              "body": "\n## What's Changed\n* _Update_ the reader\n\n\n- Fix login\n\n**Full Changelog**: https://example.com/compare/1...2\nFull Changelog: https://example.com/compare/1...2\n"
            }
        """.trimIndent()

        assertEquals(
            "What's Changed\n• Update the reader\n\n• Fix login",
            parseGitHubLatestRelease(json)?.releaseNotes,
        )
    }

    @Test
    fun fallsBackToEmptyNotesForBlankOrNullBody() {
        for (body in listOf("\"\"", "\" \\n\\r\\t \"", "null")) {
            val json = """{"tag_name":"v1.8.0","html_url":"https://example.com","body":$body}"""
            assertEquals("", parseGitHubLatestRelease(json)?.releaseNotes)
        }
    }

    @Test
    fun ignoresDraftPrereleaseAndMalformedPayloads() {
        assertNull(
            parseGitHubLatestRelease(
                """{"tag_name":"v1.8.0","html_url":"https://example.com","draft":true,"prerelease":false}""",
            ),
        )
        assertNull(
            parseGitHubLatestRelease(
                """{"tag_name":"v1.8.0-beta.1","html_url":"https://example.com","draft":false,"prerelease":true}""",
            ),
        )
        assertNull(parseGitHubLatestRelease("not json"))
        assertNull(parseGitHubLatestRelease("""{"tag_name":"nightly","html_url":"https://example.com"}"""))
    }

    @Test
    fun comparesSemanticVersionsAccurately() {
        assertTrue(isNewerVersion("1.7.0", "1.7.1"))
        assertTrue(isNewerVersion("1.7.0", "v1.8.0"))
        assertTrue(isNewerVersion("1.7.0", "2.0.0"))
        assertTrue(isNewerVersion("1.7.0-beta.1", "1.7.0"))
        assertTrue(isNewerVersion("1.7.0-beta.1", "1.7.0-beta.2"))
        assertTrue(isNewerVersion("1.7.0-beta.2", "1.7.0-rc.1"))

        assertFalse(isNewerVersion("1.7.0", "1.7.0"))
        assertFalse(isNewerVersion("1.7.0", "v1.7.0"))
        assertFalse(isNewerVersion("1.7.0", "1.6.9"))
        assertFalse(isNewerVersion("1.7.0", "1.7.0-rc.1"))
        assertFalse(isNewerVersion("invalid", "1.8.0"))
    }
}
