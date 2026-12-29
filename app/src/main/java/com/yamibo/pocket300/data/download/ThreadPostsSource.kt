package com.yamibo.pocket300.data.download

import com.yamibo.pocket300.api.GetThreadPostsInput
import com.yamibo.pocket300.api.YAMIBO_ORIGIN
import com.yamibo.pocket300.api.YamiboPost
import com.yamibo.pocket300.api.YamiboPostsApi
import com.yamibo.pocket300.api.YamiboThreadPostsPage

fun interface ThreadPostsSource {
    suspend fun getPage(threadId: Int, page: Int): YamiboThreadPostsPage
}

class YamiboThreadPostsSource(
    private val postsApi: YamiboPostsApi,
) : ThreadPostsSource {
    override suspend fun getPage(threadId: Int, page: Int): YamiboThreadPostsPage =
        postsApi.getThreadPosts(
            GetThreadPostsInput(
                threadId = threadId,
                page = page,
                authorId = null,
            ),
        )
}

/**
 * Extracts every non-smiley image a downloaded thread needs, preserving first reading occurrence.
 * Discuz lazy-image attributes take precedence over placeholder `src` values.
 */
internal fun threadImageUrls(posts: List<YamiboPost>): List<String> = buildList {
    val seen = linkedSetOf<String>()
    posts.forEach { post ->
        downloadablePostImageUrls(
            html = post.html,
            attachmentUrls = post.attachments.filter { it.isImage }.map { it.url },
        ).forEach { url ->
            if (seen.add(url)) add(url)
        }
    }
}

/**
 * Canonical image-key extraction shared by downloading and UI rendering.
 */
internal fun downloadablePostImageUrls(
    html: String,
    attachmentUrls: List<String>,
): List<String> {
    val embedded = html.imageTagSources()
        .mapNotNull(::normalizableRemoteImageUrl)
        .distinct()
    val embeddedSet = embedded.toSet()
    return (embedded + attachmentUrls
        .mapNotNull(::normalizableRemoteImageUrl)
        .filterNot { it in embeddedSet })
        .filterNot(::isThreadSmileyUrl)
        .distinct()
}

private val IMAGE_TAG_PATTERN = Regex("""<img\b[^>]*>""", RegexOption.IGNORE_CASE)
private val IMAGE_SOURCE_ATTRIBUTE_PATTERNS = listOf("zoomfile", "file", "data-src", "data-original", "src").map { name ->
    Regex(
        """(?:^|\s)${Regex.escape(name)}\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))""",
        RegexOption.IGNORE_CASE,
    )
}

private fun String.imageTagSources(): List<String> = IMAGE_TAG_PATTERN.findAll(this)
    .mapNotNull { match ->
        val tag = match.value
        IMAGE_SOURCE_ATTRIBUTE_PATTERNS.firstNotNullOfOrNull { pattern ->
            readHtmlAttribute(tag, pattern)?.takeIf(String::isNotBlank)
        }
    }
    .toList()

private fun readHtmlAttribute(tag: String, pattern: Regex): String? {
    val match = pattern.find(tag) ?: return null
    return match.groupValues.drop(1).firstOrNull(String::isNotEmpty)
}

internal fun normalizeThreadImageUrl(source: String): String {
    val trimmed = source.trim()
    val value = if ("&amp;" in trimmed) trimmed.replace("&amp;", "&") else trimmed
    return rewriteThreadImageUrl(value)
}

internal fun rewriteThreadImageUrl(value: String): String = when {
    value.startsWith("https://", ignoreCase = true) -> value
    value.startsWith('/') -> if (value.startsWith("//")) "https:$value" else "$YAMIBO_ORIGIN$value"
    value.startsWith("http://", ignoreCase = true) ->
        if (value.startsWith("http://bbs.yamibo.com/", ignoreCase = true)) {
            buildString(value.length + 1) { append("https:").append(value, 5, value.length) }
        } else value
    else -> "$YAMIBO_ORIGIN/$value"
}

private fun normalizableRemoteImageUrl(source: String): String? = runCatching {
    normalizeThreadImageUrl(source).also(::requireHttpUrl)
}.getOrNull()

private fun isThreadSmileyUrl(url: String): Boolean =
    url.substringAfter(YAMIBO_ORIGIN)
        .trimStart('/')
        .startsWith("static/image/smiley/", ignoreCase = true)
