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
            ),
            parseGitHubLatestRelease(json),
        )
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
