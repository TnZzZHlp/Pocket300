package com.yamibo.pocket300.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yamibo.pocket300.R
import com.yamibo.pocket300.ui.icons.ExpandLess
import com.yamibo.pocket300.ui.icons.ExpandMore
import com.yamibo.pocket300.ui.icons.VisibilityOff

@Immutable
internal sealed interface PostContentSegment {
    @Immutable
    data class Html(val html: String) : PostContentSegment

    @Immutable
    data class Spoiler(val title: String, val bodyHtml: String) : PostContentSegment

    @Immutable
    data class Locked(val message: String, val requiresReply: Boolean) : PostContentSegment
}

internal fun parsePostContentSegments(html: String): List<PostContentSegment> {
    if (html.isBlank()) return emptyList()
    if ('<' !in html || (!html.contains("<div", ignoreCase = true) && !html.contains("<details", ignoreCase = true))) {
        return listOf(PostContentSegment.Html(html))
    }
    val segments = mutableListOf<PostContentSegment>()
    var cursor = 0
    while (cursor < html.length) {
        val openMatch = specialBlockOpenPattern.find(html, cursor) ?: break
        val tagName = openMatch.groupValues[1].lowercase()
        val openTag = openMatch.value
        val kind = classifySpecialOpenTag(tagName, openTag)
        if (kind == null) {
            cursor = openMatch.range.last + 1
            continue
        }
        val closeRange = findBalancedCloseTag(html, openMatch.range.last + 1, tagName)
        if (closeRange == null) {
            cursor = openMatch.range.last + 1
            continue
        }
        if (openMatch.range.first > cursor) {
            val prefix = html.substring(cursor, openMatch.range.first)
            if (prefix.isNotBlank()) segments.add(PostContentSegment.Html(prefix))
        }
        val innerHtml = html.substring(openMatch.range.last + 1, closeRange.first)
        when (kind) {
            "locked" -> {
                val msg = stripSpecialBlockHtml(innerHtml)
                if (msg.isNotEmpty()) {
                    segments.add(
                        PostContentSegment.Locked(
                            message = msg,
                            requiresReply = msg.contains("回复") || msg.contains("回覆"),
                        ),
                    )
                }
            }
            "details" -> {
                val summaryMatch = summaryTagPattern.find(innerHtml)
                val title = summaryMatch?.groupValues?.get(1)?.let(::stripSpecialBlockHtml).orEmpty()
                val body = if (summaryMatch != null) {
                    innerHtml.removeRange(summaryMatch.range).trim()
                } else {
                    innerHtml.trim()
                }
                if (body.isNotEmpty()) {
                    segments.add(PostContentSegment.Spoiler(title = title, bodyHtml = body))
                }
            }
            "spoiler" -> {
                val body = innerHtml.trim()
                if (body.isNotEmpty()) {
                    segments.add(PostContentSegment.Spoiler(title = "", bodyHtml = body))
                }
            }
        }
        cursor = closeRange.last + 1
    }
    if (cursor < html.length) {
        val tail = html.substring(cursor)
        if (tail.isNotBlank()) segments.add(PostContentSegment.Html(tail))
    }
    return segments.ifEmpty { listOf(PostContentSegment.Html(html)) }
}

private fun classifySpecialOpenTag(tagName: String, openTag: String): String? = when (tagName) {
    "details" -> "details"
    "div" -> when {
        lockedClassPattern.containsMatchIn(openTag) -> "locked"
        spoilerClassPattern.containsMatchIn(openTag) -> "spoiler"
        else -> null
    }
    else -> null
}

private fun findBalancedCloseTag(html: String, searchFrom: Int, tagName: String): IntRange? {
    val pattern = if (tagName == "div") divTagPattern else detailsTagPattern
    var depth = 1
    var index = searchFrom
    while (index < html.length) {
        val match = pattern.find(html, index) ?: return null
        val isClosing = match.groupValues[1] == "/"
        val isSelfClosing = !isClosing && match.value.endsWith("/>")
        if (isClosing) {
            depth--
            if (depth == 0) return match.range
        } else if (!isSelfClosing) {
            depth++
        }
        index = match.range.last + 1
    }
    return null
}

@Composable
internal fun PostRichContent(
    html: String,
    threadId: Int,
    attachmentUrls: List<String>,
    onLink: (String) -> Unit,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    localImageUrls: Map<String, String> = emptyMap(),
    allowRemoteImages: Boolean = true,
    onImageClick: ((String) -> Unit)? = null,
    paragraphSpacing: Dp? = null,
    onUnlockReply: (() -> Unit)? = null,
) {
    val segments = remember(html) { parsePostContentSegments(html) }
    if (segments.size == 1 && segments[0] is PostContentSegment.Html) {
        PostHtml(
            html = html,
            threadId = threadId,
            attachmentUrls = attachmentUrls,
            onLink = onLink,
            textStyle = textStyle,
            localImageUrls = localImageUrls,
            allowRemoteImages = allowRemoteImages,
            onImageClick = onImageClick,
            paragraphSpacing = paragraphSpacing,
        )
        return
    }

    // Avoid leaking images that belong inside a collapsed spoiler block into the outer attachment list.
    val visibleAttachmentUrls = remember(segments, attachmentUrls) {
        val spoilerHtml = segments.filterIsInstance<PostContentSegment.Spoiler>().joinToString("\n") { it.bodyHtml }
        if (spoilerHtml.isEmpty()) attachmentUrls
        else attachmentUrls.filterNot { url -> spoilerHtml.contains(url, ignoreCase = true) }
    }

    val lastHtmlIndex = remember(segments) { segments.indexOfLast { it is PostContentSegment.Html } }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        segments.forEachIndexed { index, segment ->
            when (segment) {
                is PostContentSegment.Html -> {
                    PostHtml(
                        html = segment.html,
                        threadId = threadId,
                        attachmentUrls = if (index == lastHtmlIndex) visibleAttachmentUrls else emptyList(),
                        onLink = onLink,
                        textStyle = textStyle,
                        localImageUrls = localImageUrls,
                        allowRemoteImages = allowRemoteImages,
                        onImageClick = onImageClick,
                        paragraphSpacing = paragraphSpacing,
                    )
                }
                is PostContentSegment.Spoiler -> {
                    PostSpoilerBlock(
                        title = segment.title.ifBlank { stringResource(R.string.post_spoiler_default_title) },
                        bodyHtml = segment.bodyHtml,
                        threadId = threadId,
                        onLink = onLink,
                        textStyle = textStyle,
                        localImageUrls = localImageUrls,
                        allowRemoteImages = allowRemoteImages,
                        onImageClick = onImageClick,
                        paragraphSpacing = paragraphSpacing,
                        onUnlockReply = onUnlockReply,
                    )
                }
                is PostContentSegment.Locked -> {
                    PostLockedBlock(
                        message = segment.message,
                        onUnlockReply = if (segment.requiresReply) onUnlockReply else null,
                    )
                }
            }
        }
        if (lastHtmlIndex < 0 && visibleAttachmentUrls.isNotEmpty()) {
            PostHtml(
                html = "",
                threadId = threadId,
                attachmentUrls = visibleAttachmentUrls,
                onLink = onLink,
                textStyle = textStyle,
                localImageUrls = localImageUrls,
                allowRemoteImages = allowRemoteImages,
                onImageClick = onImageClick,
                paragraphSpacing = paragraphSpacing,
            )
        }
    }
}

@Composable
private fun PostSpoilerBlock(
    title: String,
    bodyHtml: String,
    threadId: Int,
    onLink: (String) -> Unit,
    textStyle: TextStyle,
    localImageUrls: Map<String, String>,
    allowRemoteImages: Boolean,
    onImageClick: ((String) -> Unit)?,
    paragraphSpacing: Dp?,
    onUnlockReply: (() -> Unit)?,
) {
    var expanded by remember(bodyHtml) { mutableStateOf(false) }
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.VisibilityOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = stringResource(
                        if (expanded) R.string.post_spoiler_collapse else R.string.post_spoiler_expand,
                    ),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                ) {
                    PostRichContent(
                        html = bodyHtml,
                        threadId = threadId,
                        attachmentUrls = emptyList(),
                        onLink = onLink,
                        textStyle = textStyle,
                        localImageUrls = localImageUrls,
                        allowRemoteImages = allowRemoteImages,
                        onImageClick = onImageClick,
                        paragraphSpacing = paragraphSpacing,
                        onUnlockReply = onUnlockReply,
                    )
                }
            }
        }
    }
}

@Composable
private fun PostLockedBlock(
    message: String,
    onUnlockReply: (() -> Unit)?,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
            )
            if (onUnlockReply != null) {
                TextButton(onClick = onUnlockReply) {
                    Text(stringResource(R.string.post_locked_reply_action))
                }
            }
        }
    }
}

private fun stripSpecialBlockHtml(raw: String): String = raw
    .replace(specialBlockTagPattern, " ")
    .replace("&nbsp;", " ")
    .replace("&amp;", "&")
    .replace("&lt;", "<")
    .replace("&gt;", ">")
    .replace("&quot;", "\"")
    .replace("&#39;", "'")
    .replace(specialBlockWhitespacePattern, " ")
    .trim()

private val divTagPattern = Regex("""<(/?)div(?:\s[^>]*)?>""", RegexOption.IGNORE_CASE)
private val detailsTagPattern = Regex("""<(/?)details(?:\s[^>]*)?>""", RegexOption.IGNORE_CASE)
private val specialBlockTagPattern = Regex("<[^>]+>")
private val specialBlockWhitespacePattern = Regex("\\s+")
private val specialBlockOpenPattern = Regex("""<(div|details)(?:\s[^>]*)?>""", RegexOption.IGNORE_CASE)
private val lockedClassPattern = Regex("""class=["'][^"']*\blocked\b[^"']*["']""", RegexOption.IGNORE_CASE)
private val spoilerClassPattern = Regex(
    """class=["'][^"']*\b(?:spoiler|collapse|showhide_content)\b[^"']*["']""",
    RegexOption.IGNORE_CASE,
)
private val summaryTagPattern = Regex("""<summary\b[^>]*>([\s\S]*?)</summary>""", RegexOption.IGNORE_CASE)
