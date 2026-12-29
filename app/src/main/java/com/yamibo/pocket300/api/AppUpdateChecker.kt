package com.yamibo.pocket300.api

import com.yamibo.pocket300.logging.AppLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

internal data class AvailableAppUpdate(
    val tagName: String,
    val versionName: String,
    val releaseUrl: String,
    val releaseNotes: String = "",
)

internal sealed interface AppUpdateCheckResult {
    data class UpdateAvailable(val update: AvailableAppUpdate) : AppUpdateCheckResult
    data object UpToDate : AppUpdateCheckResult
    data object Failed : AppUpdateCheckResult
}

internal object AppUpdateChecker {
    private const val TAG = "AppUpdateChecker"
    private const val LATEST_RELEASE_URL =
        "https://api.github.com/repos/TnZzZHlp/Pocket300/releases/latest"

    private val client: OkHttpClient by lazy {
        SharedHttpClients.base.newBuilder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    suspend fun checkForUpdate(currentVersion: String): AvailableAppUpdate? =
        (checkForUpdateResult(currentVersion) as? AppUpdateCheckResult.UpdateAvailable)?.update

    suspend fun checkForUpdateResult(currentVersion: String): AppUpdateCheckResult =
        withContext(Dispatchers.IO) {
            if (parseSemanticVersion(currentVersion) == null) {
                return@withContext AppUpdateCheckResult.Failed
            }
            try {
                val request = Request.Builder()
                    .url(LATEST_RELEASE_URL)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "Pocket300/$currentVersion")
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        AppLogger.debug(TAG) { "Update check HTTP ${response.code}" }
                        return@withContext AppUpdateCheckResult.Failed
                    }
                    val latest = parseGitHubLatestRelease(response.body.string())
                        ?: return@withContext AppUpdateCheckResult.Failed
                    if (isNewerVersion(currentVersion, latest.versionName)) {
                        AppUpdateCheckResult.UpdateAvailable(latest)
                    } else {
                        AppUpdateCheckResult.UpToDate
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                AppLogger.debug(TAG) { "Update check failed: ${error.message}" }
                AppUpdateCheckResult.Failed
            }
        }
}

internal fun parseGitHubLatestRelease(json: String): AvailableAppUpdate? {
    if (json.isBlank()) return null
    val root = runCatching { JSONObject(json) }.getOrNull() ?: return null
    if (root.optBoolean("draft", false) || root.optBoolean("prerelease", false)) {
        return null
    }
    val tagName = root.optString("tag_name").trim()
    val releaseUrl = root.optString("html_url").trim()
    if (tagName.isEmpty() || releaseUrl.isEmpty()) return null
    val versionName = tagName.removePrefix("v").removePrefix("V").trim()
    if (parseSemanticVersion(versionName) == null) return null
    return AvailableAppUpdate(
        tagName = tagName,
        versionName = versionName,
        releaseUrl = releaseUrl,
        releaseNotes = formatReleaseNotes(root.opt("body") as? String ?: ""),
    )
}

private val markdownHeading = Regex("""^(#{1,6})[ \t]+(.+?)(?:[ \t]+#+)?$""")
private val chineseNotesHeading = Regex("""(?:本次)?更新(?:内容|日志|说明)[：:]?""")
private val markdownBullet = Regex("""^[-*][ \t]+""")
private val markdownEmphasis = Regex("""(\*{1,3}|(?<!\w)_{1,3}|~~)(?=\S)(.+?)(?<=\S)\1""")
private val fullChangelog = Regex("""^Full Changelog\s*:\s*https?://.*$""", RegexOption.IGNORE_CASE)

private fun stripInlineMarkdown(text: String): String =
    markdownEmphasis.replace(text, "$2").replace("`", "")

private fun formatReleaseNotes(body: String): String {
    val allLines = body.lineSequence().map(String::trim).toList()
    val preferredLines = buildList<String> {
        var sectionLevel: Int? = null
        for (line in allLines) {
            val heading = markdownHeading.matchEntire(line)
            if (heading != null) {
                val level = heading.groupValues[1].length
                if (level <= (sectionLevel ?: 0)) sectionLevel = null
                if (sectionLevel == null &&
                    chineseNotesHeading.matches(stripInlineMarkdown(heading.groupValues[2]))
                ) {
                    if (isNotEmpty() && last().isNotEmpty()) add("")
                    sectionLevel = level
                }
            }
            if (sectionLevel != null) add(line)
        }
    }

    return buildString {
        var pendingBlankLine = false
        for (line in preferredLines.ifEmpty { allLines }) {
            val heading = markdownHeading.matchEntire(line)?.groupValues?.get(2)
            val formatted = stripInlineMarkdown(heading ?: line.replaceFirst(markdownBullet, "• ")).trim()
            if (fullChangelog.matches(formatted)) continue
            if (formatted.isEmpty()) {
                pendingBlankLine = isNotEmpty()
                continue
            }
            if (isNotEmpty()) append(if (pendingBlankLine) "\n\n" else "\n")
            append(formatted)
            pendingBlankLine = false
        }
    }
}

internal fun isNewerVersion(currentVersion: String, latestVersion: String): Boolean {
    val current = parseSemanticVersion(currentVersion) ?: return false
    val latest = parseSemanticVersion(latestVersion) ?: return false
    return latest > current
}

private data class SemanticVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val prereleaseRank: Int,
    val prereleaseNumber: Int,
) : Comparable<SemanticVersion> {
    override fun compareTo(other: SemanticVersion): Int = compareValuesBy(
        this,
        other,
        SemanticVersion::major,
        SemanticVersion::minor,
        SemanticVersion::patch,
        SemanticVersion::prereleaseRank,
        SemanticVersion::prereleaseNumber,
    )
}

private val SEMVER_REGEX = Regex(
    """^[vV]?(\d+)\.(\d+)\.(\d+)(?:-(alpha|beta|rc)(?:\.(\d+))?)?$""",
    RegexOption.IGNORE_CASE,
)

private fun parseSemanticVersion(raw: String): SemanticVersion? {
    val match = SEMVER_REGEX.matchEntire(raw.trim()) ?: return null
    val major = match.groupValues[1].toIntOrNull() ?: return null
    val minor = match.groupValues[2].toIntOrNull() ?: return null
    val patch = match.groupValues[3].toIntOrNull() ?: return null
    val prereleaseLabel = match.groupValues[4].lowercase()
    val prereleaseRank = when (prereleaseLabel) {
        "" -> 4
        "rc" -> 3
        "beta" -> 2
        "alpha" -> 1
        else -> 0
    }
    val prereleaseNumber = match.groupValues[5].toIntOrNull() ?: 0
    return SemanticVersion(
        major = major,
        minor = minor,
        patch = patch,
        prereleaseRank = prereleaseRank,
        prereleaseNumber = prereleaseNumber,
    )
}
