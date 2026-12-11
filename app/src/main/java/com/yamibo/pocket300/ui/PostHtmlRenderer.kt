package com.yamibo.pocket300.ui

import android.graphics.Typeface
import android.text.Html
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.ImageSpan
import android.text.style.QuoteSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.URLSpan
import android.text.style.UnderlineSpan
import android.util.LruCache
import android.webkit.CookieManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import com.yamibo.pocket300.ui.icons.HideImage
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.yamibo.pocket300.R
import com.yamibo.pocket300.api.POCKET300_USER_AGENT
import com.yamibo.pocket300.api.YAMIBO_ORIGIN
import com.yamibo.pocket300.data.download.downloadablePostImageUrls
import com.yamibo.pocket300.data.download.normalizeThreadImageUrl
import com.yamibo.pocket300.logging.AppLogger

internal sealed interface PostHtmlPart {
    val quoted: Boolean
    data class Text(
        val value: String,
        val url: String? = null,
        override val quoted: Boolean = false,
        val format: PostTextFormat = PostTextFormat(),
    ) : PostHtmlPart
    data class Image(val url: String, override val quoted: Boolean = false) : PostHtmlPart
}

internal data class PostTextFormat(
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strike: Boolean = false,
    val color: Int? = null,
)

private sealed interface PostRenderPart {
    val quoted: Boolean
    data class Inline(val parts: List<PostHtmlPart>, override val quoted: Boolean) : PostRenderPart
    data class Image(val url: String, override val quoted: Boolean) : PostRenderPart
}

private val postHtmlCache = LruCache<String, List<PostHtmlPart>>(64)

@Composable
internal fun PostHtml(
    html: String,
    threadId: Int,
    attachmentUrls: List<String>,
    onLink: (String) -> Unit,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    localImageUrls: Map<String, String> = emptyMap(),
    allowRemoteImages: Boolean = true,
    onImageClick: ((String) -> Unit)? = null,
    paragraphSpacing: Dp? = null,
    selectable: Boolean = true,
) {
    val parts = remember(html, attachmentUrls) { postHtmlParts(html, attachmentUrls) }
    val renderParts = remember(parts) { groupPostHtmlParts(parts) }
    val retryState = remember(renderParts, threadId, localImageUrls, allowRemoteImages) {
        ImageCascadeRetryState()
    }
    val imageCount = remember(renderParts) {
        renderParts.count { it is PostRenderPart.Image }
    }
    val body: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(paragraphSpacing ?: 8.dp)) {
            var imageNumber = 0
            var nextImageIndex = 0
            renderParts.forEach { part ->
                val url = if (part is PostRenderPart.Image) {
                    imageNumber++
                    remember(part.url, localImageUrls, allowRemoteImages) {
                        resolvePostImageSource(part.url, localImageUrls, allowRemoteImages)
                    }
                } else {
                    null
                }
                val partImageNumber = imageNumber
                val imageIndex = if (url != null) nextImageIndex++ else -1
                PostPartContainer(quoted = part.quoted) {
                    when (part) {
                        is PostRenderPart.Inline -> PostInlineHtml(
                            parts = part.parts,
                            threadId = threadId,
                            onLink = onLink,
                            style = if (part.quoted) {
                                textStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else {
                                textStyle
                            },
                            localImageUrls = localImageUrls,
                            allowRemoteImages = allowRemoteImages,
                            paragraphSpacing = paragraphSpacing,
                        )
                        is PostRenderPart.Image -> {
                            if (url == null) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Icon(
                                            Icons.Rounded.HideImage,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Text(
                                            stringResource(R.string.reader_offline_image_unavailable),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            } else {
                                if (retryState.isFailed(imageIndex)) {
                                    Surface(
                                        onClick = { retryState.retryFrom(imageIndex) },
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            Icon(
                                                Icons.Rounded.Refresh,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Text(
                                                "${stringResource(R.string.reader_image_load_error)} · ${stringResource(R.string.thread_image_tap_to_retry)}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onErrorContainer,
                                            )
                                        }
                                    }
                                } else {
                                    AsyncImage(
                                        model = rememberPostImageRequest(url, threadId, retryState.retryCount(imageIndex)),
                                        contentDescription = stringResource(
                                            R.string.reader_image_description,
                                            partImageNumber,
                                            imageCount,
                                        ),
                                        contentScale = ContentScale.FillWidth,
                                        onLoading = { retryState.markLoading(imageIndex) },
                                        onSuccess = { retryState.markLoaded(imageIndex) },
                                        onError = { retryState.markFailed(imageIndex) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                            .let { mod ->
                                                if (onImageClick != null) {
                                                    mod.clickable { onImageClick(part.url) }
                                                } else {
                                                    mod
                                                }
                                            },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (selectable) SelectionContainer(content = body) else body()
}

@Composable
private fun PostPartContainer(quoted: Boolean, content: @Composable () -> Unit) {
    if (!quoted) {
        content()
        return
    }
    val accent = MaterialTheme.colorScheme.primary
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp, topEnd = 12.dp, bottomEnd = 12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .drawBehind {
                val stroke = 3.dp.toPx()
                drawLine(accent, Offset(stroke / 2, 0f), Offset(stroke / 2, size.height), stroke)
            }
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        content()
    }
}

internal fun postImageUrls(html: String, attachmentUrls: List<String>): List<String> =
    downloadablePostImageUrls(html, attachmentUrls)

private fun postHtmlParts(html: String, attachmentUrls: List<String>): List<PostHtmlPart> {
    val htmlParts = postHtmlCache.get(html) ?: parsePostHtml(html).also { postHtmlCache.put(html, it) }
    val embeddedUrls = htmlParts.filterIsInstance<PostHtmlPart.Image>()
        .map { normalizePostImageUrl(it.url) }
        .toSet()
    return htmlParts + attachmentUrls
        .filterNot { normalizePostImageUrl(it) in embeddedUrls }
        .map { PostHtmlPart.Image(it) }
}

private fun groupPostHtmlParts(parts: List<PostHtmlPart>): List<PostRenderPart> {
    val result = mutableListOf<PostRenderPart>()
    val inline = mutableListOf<PostHtmlPart>()
    fun flushInline() {
        if (inline.isNotEmpty()) result += PostRenderPart.Inline(inline.toList(), inline.first().quoted)
        inline.clear()
    }
    parts.forEach { part ->
        if (inline.isNotEmpty() && inline.first().quoted != part.quoted) flushInline()
        if (part is PostHtmlPart.Image && !isSmileyImage(part.url)) {
            flushInline()
            result += PostRenderPart.Image(part.url, part.quoted)
        } else {
            inline += part
        }
    }
    flushInline()
    return result
}

@Composable
private fun PostInlineHtml(
    parts: List<PostHtmlPart>,
    threadId: Int,
    onLink: (String) -> Unit,
    style: TextStyle,
    localImageUrls: Map<String, String>,
    allowRemoteImages: Boolean,
    paragraphSpacing: Dp?,
) {
    val scheme = MaterialTheme.colorScheme
    val smileyLabel = stringResource(R.string.post_smiley_description)
    val text = buildAnnotatedString {
        parts.forEachIndexed { index, part ->
            when (part) {
                is PostHtmlPart.Text -> {
                    val url = part.url
                    val background = if (part.quoted) scheme.surfaceContainerLow else scheme.surface
                    val color = part.format.color?.let { readablePostColor(Color(it), background, scheme.onSurface) }
                        ?: if (url != null) scheme.primary else Color.Unspecified
                    withStyle(part.format.spanStyle(color, linked = url != null)) {
                        if (url != null) {
                            pushLink(LinkAnnotation.Url(url, linkInteractionListener = { onLink(url) }))
                        }
                        append(part.value)
                        if (url != null) pop()
                    }
                }
                is PostHtmlPart.Image -> appendInlineContent("smiley-$index", smileyLabel)
            }
        }
    }
    val inlineContent = buildMap {
        parts.forEachIndexed { index, part ->
            if (part is PostHtmlPart.Image) {
                val resolved = resolvePostImageSource(
                    part.url,
                    localImageUrls,
                    allowRemoteImages,
                ) ?: return@forEachIndexed
                put(
                    "smiley-$index",
                    InlineTextContent(
                        Placeholder(
                            width = style.lineHeight,
                            height = style.lineHeight,
                            placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter,
                        ),
                    ) {
                        AsyncImage(
                            model = rememberPostImageRequest(
                                resolved,
                                threadId,
                            ),

                            contentDescription = smileyLabel,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
                    },
                )
            }
        }
    }
    if (paragraphSpacing == null || '\n' !in text.text) {
        Text(text = text, inlineContent = inlineContent, style = style)
    } else {
        val paragraphs = remember(text) { text.readerParagraphBlocks() }
        Column(verticalArrangement = Arrangement.spacedBy(paragraphSpacing)) {
            paragraphs.forEachIndexed { index, paragraph ->
                val extraGap = if (index > 0 && paragraph.blankLinesBefore > 0) {
                    paragraphSpacing * paragraph.blankLinesBefore
                } else {
                    0.dp
                }
                Text(
                    text = paragraph.text,
                    inlineContent = inlineContent,
                    style = style,
                    modifier = if (extraGap > 0.dp) Modifier.padding(top = extraGap) else Modifier,
                )
            }
        }
    }
}

internal fun PostTextFormat.spanStyle(color: Color, linked: Boolean): SpanStyle {
    val decorations = buildList {
        if (underline || linked) add(TextDecoration.Underline)
        if (strike) add(TextDecoration.LineThrough)
    }
    return SpanStyle(
        color = color,
        fontWeight = FontWeight.Bold.takeIf { bold },
        fontStyle = FontStyle.Italic.takeIf { italic },
        textDecoration = decorations.takeIf { it.isNotEmpty() }?.let(TextDecoration::combine),
    )
}

private fun readablePostColor(color: Color, background: Color, onBackground: Color): Color {
    val backgroundLuminance = background.luminance()
    fun contrast(foreground: Color): Float {
        val foregroundLuminance = foreground.luminance()
        return (maxOf(foregroundLuminance, backgroundLuminance) + 0.05f) /
            (minOf(foregroundLuminance, backgroundLuminance) + 0.05f)
    }
    if (contrast(color) >= 4.5f) return color
    var lower = 0f
    var upper = 1f
    repeat(7) {
        val blend = (lower + upper) / 2
        if (contrast(lerp(color, onBackground, blend)) >= 4.5f) upper = blend else lower = blend
    }
    return lerp(color, onBackground, upper)
}

internal data class ReaderParagraph(
    val text: AnnotatedString,
    val blankLinesBefore: Int = 0,
)

private const val MAX_READER_EXTRA_BLANK_LINES = 2

internal fun AnnotatedString.readerParagraphBlocks(): List<ReaderParagraph> = buildList {
    var lineStart = 0
    var pendingBlankLines = 0
    fun consumeLine(start: Int, end: Int) {
        val lineText = text.substring(start, end)
        if (lineText.isBlank()) {
            if (isNotEmpty()) pendingBlankLines++
        } else {
            val extraBlankLines = if (isEmpty()) 0 else pendingBlankLines.coerceAtMost(MAX_READER_EXTRA_BLANK_LINES)
            add(ReaderParagraph(subSequence(start, end), blankLinesBefore = extraBlankLines))
            pendingBlankLines = 0
        }
    }
    for (index in text.indices) {
        if (text[index] == '\n') {
            consumeLine(lineStart, index)
            lineStart = index + 1
        }
    }
    if (lineStart < length) {
        consumeLine(lineStart, length)
    }
}

internal fun AnnotatedString.readerParagraphs(): List<AnnotatedString> =
    readerParagraphBlocks().map(ReaderParagraph::text)

@Composable
internal fun rememberPostImageRequest(
    url: String,
    threadId: Int? = null,
    retryKey: Int = 0,
): ImageRequest {
    val context = LocalContext.current
    val userAgent = POCKET300_USER_AGENT
    return remember(url, threadId, userAgent, retryKey) {
        ImageRequest.Builder(context)
            .data(url)
            .crossfade(false)
            .apply {
                if (retryKey > 0) setParameter("retry", retryKey, memoryCacheKey = null)
                if (url.startsWith("http://") || url.startsWith("https://")) {
                    val cookie = CookieManager.getInstance().getCookie(url)
                    if (!cookie.isNullOrBlank()) addHeader("Cookie", cookie)
                    addHeader("Referer", threadId?.let { "$YAMIBO_ORIGIN/forum.php?mod=viewthread&tid=$it" } ?: "$YAMIBO_ORIGIN/")
                    addHeader("User-Agent", userAgent)
                }
            }
            .build()
            .also {
                AppLogger.verbose("PostImage") {
                    "Prepared image request with User-Agent: $userAgent"
                }
            }
    }
}

private fun isSmileyImage(source: String): Boolean = normalizePostImageUrl(source)
    .substringAfter(YAMIBO_ORIGIN)
    .trimStart('/')
    .startsWith("static/image/smiley/", ignoreCase = true)

@Suppress("DEPRECATION")
internal fun parsePostHtml(html: String): List<PostHtmlPart> {
    val sanitized = sanitizePostHtml(html)
    val normalized = normalizePostHtmlForParsing(resolveDiscuzImageSources(sanitized))
    val spanned = Html.fromHtml(normalized, Html.FROM_HTML_MODE_LEGACY) as Spanned
    val images = spanned.getSpans(0, spanned.length, ImageSpan::class.java)
        .sortedBy(spanned::getSpanStart)
    val parts = mutableListOf<PostHtmlPart>()
    var cursor = 0
    var trimLeadingBlockBoundary = true
    images.forEach { image ->
        val source = image.source?.takeIf(String::isNotBlank)
        val isBlockImage = source != null && !isSmileyImage(source)
        addPostText(
            parts = parts,
            spanned = spanned,
            start = cursor,
            end = spanned.getSpanStart(image),
            trimStart = trimLeadingBlockBoundary,
            trimEnd = isBlockImage,
        )
        if (source != null) {
            parts += PostHtmlPart.Image(source, isQuoted(spanned, spanned.getSpanStart(image), spanned.getSpanEnd(image)))
        }
        cursor = spanned.getSpanEnd(image)
        trimLeadingBlockBoundary = isBlockImage
    }
    addPostText(
        parts = parts,
        spanned = spanned,
        start = cursor,
        end = spanned.length,
        trimStart = trimLeadingBlockBoundary,
        trimEnd = true,
    )
    return parts
}

private val blockBreakTags = setOf(
    "br", "p", "div", "blockquote", "tr", "li", "ul", "ol", "table",
    "h1", "h2", "h3", "h4", "h5", "h6", "hr", "section", "article", "header", "footer",
)
private val unsupportedBlockClosingTags = setOf("tr", "section", "article", "header", "footer")

internal fun normalizePostHtmlForParsing(html: String): String {
    if (html.isEmpty()) return html
    val input = html.replace("\r\n", "\n").replace('\r', '\n')
    val out = StringBuilder(input.length + 32)
    var index = 0
    var preDepth = 0
    var skipNextNewline = false
    var atLineStart = true
    while (index < input.length) {
        val ch = input[index]
        if (ch == '<') {
            val closeIndex = findHtmlTagClose(input, index)
            if (closeIndex > index) {
                val tag = input.substring(index, closeIndex + 1)
                val parsed = parseHtmlTagInfo(tag)
                if (parsed != null) {
                    val (name, isClosing) = parsed
                    if (name == "pre") {
                        if (isClosing) {
                            if (preDepth > 0) preDepth--
                        } else {
                            preDepth++
                        }
                    }
                    when {
                        name == "hr" && !isClosing -> {
                            out.append("<br />")
                            skipNextNewline = true
                            atLineStart = true
                        }
                        isClosing && name in unsupportedBlockClosingTags -> {
                            out.append(tag).append("<br />")
                            skipNextNewline = true
                            atLineStart = true
                        }
                        isClosing && name == "td" -> {
                            out.append(tag).append(' ')
                            skipNextNewline = false
                            atLineStart = false
                        }
                        else -> {
                            out.append(tag)
                            if (name in blockBreakTags) {
                                skipNextNewline = true
                                atLineStart = true
                            }
                        }
                    }
                } else {
                    out.append(tag)
                }
                index = closeIndex + 1
                continue
            }
        }
        if (preDepth == 0 && ch == '\n') {
            if (skipNextNewline) {
                skipNextNewline = false
            } else {
                out.append("<br />")
            }
            atLineStart = true
            index++
            continue
        }
        if (preDepth == 0 && atLineStart && ch == ' ') {
            var spaceEnd = index
            while (spaceEnd < input.length && input[spaceEnd] == ' ') spaceEnd++
            val spaceCount = spaceEnd - index
            val nextChar = input.getOrNull(spaceEnd)
            val followedByText = nextChar != null && nextChar != '<' && nextChar != '\n'
            if (spaceCount >= 2 && followedByText) {
                repeat(spaceCount) { out.append("&nbsp;") }
                skipNextNewline = false
                atLineStart = false
            } else {
                out.append(input, index, spaceEnd)
                if (followedByText) {
                    skipNextNewline = false
                    atLineStart = false
                }
            }
            index = spaceEnd
            continue
        }
        out.append(ch)
        skipNextNewline = false
        if (ch != '\t') atLineStart = false
        index++
    }
    return out.toString()
}

private fun findHtmlTagClose(html: String, openIndex: Int): Int {
    var quote: Char? = null
    for (i in openIndex + 1 until html.length) {
        val c = html[i]
        if (quote != null) {
            if (c == quote) quote = null
        } else {
            when (c) {
                '"', '\'' -> quote = c
                '>' -> return i
                '<' -> return -1
            }
        }
    }
    return -1
}

private fun parseHtmlTagInfo(tag: String): Pair<String, Boolean>? {
    if (tag.length < 3 || tag[0] != '<' || tag.last() != '>') return null
    var pos = 1
    while (pos < tag.length - 1 && tag[pos].isWhitespace()) pos++
    if (pos >= tag.length - 1) return null
    val isClosing = tag[pos] == '/'
    if (isClosing) {
        pos++
        while (pos < tag.length - 1 && tag[pos].isWhitespace()) pos++
    }
    val nameStart = pos
    while (pos < tag.length - 1 && (tag[pos].isLetterOrDigit() || tag[pos] == '-' || tag[pos] == ':')) {
        pos++
    }
    if (pos == nameStart) return null
    return tag.substring(nameStart, pos).lowercase() to isClosing
}

private val nonContentHtmlRegexOptions = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
private val nonContentHtmlBlocks = listOf("style", "script", "noscript").map { tag ->
    tag to Regex("""<$tag\b[^>]*+>.*?</$tag>""", nonContentHtmlRegexOptions)
}
private val htmlComment = Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL)
private val unclosedNonContentHtmlBlock = Regex(
    """<(?:style|script|noscript)\b[^>]*+>.*$""",
    nonContentHtmlRegexOptions,
)

internal fun sanitizePostHtml(html: String): String {
    var result = html
    for ((tag, pattern) in nonContentHtmlBlocks) {
        if (result.mayContainHtmlTag(tag)) result = pattern.replace(result, "")
    }
    if ("<!--" in result) result = htmlComment.replace(result, "")
    if (nonContentHtmlBlocks.any { (tag, _) -> result.mayContainHtmlTag(tag) }) {
        result = unclosedNonContentHtmlBlock.replace(result, "")
    }
    return result
}

private fun String.mayContainHtmlTag(prefix: String): Boolean {
    var opening = indexOf('<')
    while (opening >= 0) {
        for (index in prefix.indices) {
            val offset = opening + 1 + index
            if (offset >= length) return false
            val char = this[offset]
            if (char > '\u007F') return true
            if ((char.code or 0x20) != prefix[index].code) break
            if (index == prefix.lastIndex) return true
        }
        opening = indexOf('<', opening + 1)
    }
    return false
}

private val unicodeDecimalHtmlEntity = Regex("""\d{1,7};""").toPattern()
private val namedHtmlEntitiesByInitial = mapOf(
    "amp" to "&",
    "lt" to "<",
    "gt" to ">",
    "quot" to "\"",
    "apos" to "'",
    "nbsp" to " ",
    "ensp" to " ",
    "emsp" to "\u3000",
    "thinsp" to " ",
    "mdash" to "—",
    "ndash" to "–",
    "hellip" to "…",
    "ldquo" to "“",
    "rdquo" to "”",
    "lsquo" to "‘",
    "rsquo" to "’",
    "middot" to "·",
    "bull" to "•",
    "times" to "×",
    "divide" to "÷",
    "copy" to "©",
    "reg" to "®",
    "trade" to "™",
    "laquo" to "«",
    "raquo" to "»",
    "hearts" to "♥",
    "star" to "☆",
).entries.groupBy { it.key[0] }

private fun parseDecimalHtmlEntity(text: String, start: Int, end: Int): Int {
    var value = 0
    for (index in start until end) {
        val digit = Character.digit(text[index], 10)
        if (digit < 0) return -1
        value = value * 10 + digit
    }
    return value
}

internal fun decodePostHtmlEntities(text: String): String {
    var current = text
    repeat(2) {
        current = decodePostHtmlEntityPass(current) ?: return current
    }
    return current
}

private fun decodePostHtmlEntityPass(text: String): String? {
    var amp = text.indexOf('&')
    var cursor = 0
    var output: StringBuilder? = null
    while (amp >= 0 && amp < text.length - 2) {
        var end = amp + 1
        var codePoint = -1
        val replacement = if (text[end] == '#') {
            end++
            val hex = text[end] == 'x' || text[end] == 'X'
            if (hex) end++
            val start = end
            val maxDigits = if (hex) 6 else 7
            val radix = if (hex) 16 else 10
            var value = 0
            while (end < text.length && end - start < maxDigits) {
                val char = text[end]
                val lower = char.code or 0x20
                val digit = when {
                    char in '0'..'9' -> char - '0'
                    hex && lower in 'a'.code..'f'.code -> lower - 'a'.code + 10
                    else -> break
                }
                value = value * radix + digit
                end++
            }
            if (!hex && end < text.length && text[end] > '\u007F') {
                val matcher = unicodeDecimalHtmlEntity.matcher(text).region(start, text.length)
                if (matcher.lookingAt()) {
                    end = matcher.end() - 1
                    value = parseDecimalHtmlEntity(text, start, end)
                }
            }
            if (end > start && value > 0 && Character.isValidCodePoint(value)) codePoint = value
            null
        } else {
            val start = end
            val initial = (text[start].code or 0x20).toChar()
            val candidates = namedHtmlEntitiesByInitial[initial]
            if (candidates != null) {
                while (end < text.length && end - start < 16) {
                    val char = text[end]
                    if ((char.code or 0x20) !in 'a'.code..'z'.code && char !in '0'..'9') break
                    end++
                }
            }
            if (candidates != null && end < text.length && text[end] == ';') {
                val length = end - start
                candidates.firstOrNull { (name, _) ->
                    name.length == length && text.regionMatches(start, name, 0, length, ignoreCase = true)
                }?.value
            } else {
                null
            }
        }
        if (end < text.length && text[end] == ';' && (codePoint >= 0 || replacement != null)) {
            val builder = output ?: StringBuilder(text.length).also { output = it }
            builder.append(text, cursor, amp)
            when {
                codePoint == 0xA0 -> builder.append(' ')
                codePoint >= 0 -> builder.appendCodePoint(codePoint)
                else -> builder.append(replacement)
            }
            cursor = end + 1
        }
        amp = text.indexOf('&', maxOf(amp + 1, cursor))
    }
    return output?.append(text, cursor, text.length)?.toString()
}

private val imageTagPattern = Regex("""<img\b[^>]*+>""", RegexOption.IGNORE_CASE)
private val sourceAttributePattern = Regex(
    """\bsrc\s*=\s*(?:"[^"]*"|'[^']*'|[^\s>]+)""",
    RegexOption.IGNORE_CASE,
)
private val discuzImageSourceAttributePatterns = listOf("zoomfile", "file", "data-src", "data-original").map { name ->
    Regex(
        """(?:^|\s)${Regex.escape(name)}\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))""",
        RegexOption.IGNORE_CASE,
    )
}

private fun resolveDiscuzImageSources(html: String): String = imageTagPattern.replace(html) { match ->
    val tag = match.value
    val source = discuzImageSourceAttributePatterns
        .firstNotNullOfOrNull { readHtmlAttribute(tag, it) }
        ?.takeIf { it.isNotBlank() }
        ?: return@replace tag
    val resolvedSource = "src=\"${source.replace("\"", "&quot;")}\""
    if (sourceAttributePattern.containsMatchIn(tag)) {
        sourceAttributePattern.replaceFirst(tag, resolvedSource)
    } else {
        tag.replaceFirst("<img", "<img $resolvedSource", ignoreCase = true)
    }
}

private fun readHtmlAttribute(tag: String, pattern: Regex): String? {
    val match = pattern.find(tag) ?: return null
    val g1 = match.groups[1]?.value
    if (!g1.isNullOrEmpty()) return g1
    val g2 = match.groups[2]?.value
    if (!g2.isNullOrEmpty()) return g2
    val g3 = match.groups[3]?.value
    return g3?.takeIf(String::isNotEmpty)
}

internal fun trimLeadingBlankLines(text: String): String {
    var lineStart = 0
    while (lineStart < text.length) {
        val newlineIndex = text.indexOf('\n', lineStart)
        if (newlineIndex < 0) {
            return if (text.substring(lineStart).isBlank()) "" else text.substring(lineStart)
        }
        if (!text.substring(lineStart, newlineIndex).isBlank()) {
            return text.substring(lineStart)
        }
        lineStart = newlineIndex + 1
    }
    return ""
}

private fun addPostText(
    parts: MutableList<PostHtmlPart>,
    spanned: Spanned,
    start: Int,
    end: Int,
    trimStart: Boolean,
    trimEnd: Boolean,
) {
    if (start >= end) return
    val boundaries = buildSet {
        add(start)
        add(end)
        val spans = spanned.getSpans(start, end, Any::class.java).filter { span ->
            span is URLSpan || span is QuoteSpan || span is StyleSpan || span is UnderlineSpan ||
                span is StrikethroughSpan || span is ForegroundColorSpan
        }
        spans.forEach { span ->
            add(spanned.getSpanStart(span).coerceIn(start, end))
            add(spanned.getSpanEnd(span).coerceIn(start, end))
        }
    }.sorted()
    boundaries.zipWithNext().forEach { (from, to) ->
        var text = decodePostHtmlEntities(
            spanned.subSequence(from, to).toString().replace('\uFFFC'.toString(), ""),
        )
        if (trimStart && from == start) text = trimLeadingBlankLines(text)
        if (trimEnd && to == end) text = text.trimEnd()
        if (text.isNotEmpty()) {
            val url = spanned.getSpans(from, to, URLSpan::class.java).firstOrNull { span ->
                spanned.getSpanStart(span) < to && spanned.getSpanEnd(span) > from
            }?.url?.let(::decodePostHtmlEntities)
            val typeface = spanned.textSpans<StyleSpan>(from, to).fold(0) { style, span -> style or span.style }
            val color = spanned.textSpans<ForegroundColorSpan>(from, to)
                .minByOrNull { spanned.getSpanEnd(it) - spanned.getSpanStart(it) }?.foregroundColor
            val format = PostTextFormat(
                bold = typeface and Typeface.BOLD != 0,
                italic = typeface and Typeface.ITALIC != 0,
                underline = spanned.textSpans<UnderlineSpan>(from, to).isNotEmpty(),
                strike = spanned.textSpans<StrikethroughSpan>(from, to).isNotEmpty(),
                color = color,
            )
            parts += PostHtmlPart.Text(text, url, isQuoted(spanned, from, to), format)
        }
    }
}

private inline fun <reified T> Spanned.textSpans(start: Int, end: Int): List<T> =
    getSpans(start, end, T::class.java).filter { getSpanStart(it) < end && getSpanEnd(it) > start }

private fun isQuoted(spanned: Spanned, start: Int, end: Int): Boolean =
    spanned.textSpans<QuoteSpan>(start, end).isNotEmpty()

internal fun normalizePostImageUrl(source: String): String {
    val trimmed = source.trim()
    val value = if ("&amp;" in trimmed) trimmed.replace("&amp;", "&") else trimmed
    return when {
        value.startsWith("file:", ignoreCase = true) ||
            value.startsWith("content:", ignoreCase = true) ||
            value.startsWith("android.resource:", ignoreCase = true) -> value
        else -> {
            val remoteValue = if (value === trimmed || "&amp;" !in value) value else value.replace("&amp;", "&")
            com.yamibo.pocket300.data.download.rewriteThreadImageUrl(remoteValue)
        }
    }
}

internal fun resolvePostImageSource(
    source: String,
    localImageUrls: Map<String, String>,
    allowRemoteImages: Boolean,
): String? {
    val normalized = normalizePostImageUrl(source)
    return localImageUrls[normalized]
        ?: localImageUrls[source]
        ?: normalized.takeIf { allowRemoteImages || !it.isRemotePostImageUrl() }
}

private fun String.isRemotePostImageUrl(): Boolean =
    startsWith("http://", ignoreCase = true) || startsWith("https://", ignoreCase = true)

@Suppress("DEPRECATION")
internal fun plainText(html: String): String =
    decodePostHtmlEntities(
        Html.fromHtml(sanitizePostHtml(html), Html.FROM_HTML_MODE_LEGACY).toString(),
    ).trim()
