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
)

internal object AppUpdateChecker {
    private const val TAG = "AppUpdateChecker"
    private const val LATEST_RELEASE_URL =
        "https://api.github.com/repos/TnZzZHlp/Pocket300/releases/latest"

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    suspend fun checkForUpdate(currentVersion: String): AvailableAppUpdate? =
        withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url(LATEST_RELEASE_URL)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "Pocket300/$currentVersion")
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        AppLogger.debug(TAG) { "Update check HTTP ${response.code}" }
                        return@withContext null
                    }
                    val body = response.body.string()
                    val latest = parseGitHubLatestRelease(body) ?: return@withContext null
                    if (isNewerVersion(currentVersion, latest.versionName)) latest else null
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                AppLogger.debug(TAG) { "Update check skipped: ${error.message}" }
                null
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
    )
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
