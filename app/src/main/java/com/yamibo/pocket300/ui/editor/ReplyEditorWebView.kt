package com.yamibo.pocket300.ui.editor

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.view.inputmethod.InputMethodManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import com.yamibo.pocket300.R
import com.yamibo.pocket300.api.POCKET300_USER_AGENT
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayInputStream

internal data class ReplyEditorColors(
    val surface: String,
    val ink: String,
    val muted: String,
    val accent: String,
    val panel: String,
    val dark: Boolean,
) {
    fun toJson(): JSONObject = JSONObject(
        mapOf(
            "surface" to surface,
            "ink" to ink,
            "muted" to muted,
            "accent" to accent,
            "panel" to panel,
            "scheme" to if (dark) "dark" else "light",
        ),
    )
}

internal fun applyInitialEditorTheme(html: String, colors: ReplyEditorColors): String {
    val rootRule = formatInitialEditorRootRule(colors)
    return html.replaceFirst(EDITOR_ROOT_STYLE_REGEX, rootRule)
}

private fun formatInitialEditorRootRule(colors: ReplyEditorColors): String {
    val scheme = if (colors.dark) "dark" else "light"
    return ":root { color-scheme: $scheme; --surface: ${colors.surface}; --ink: ${colors.ink}; " +
        "--muted: ${colors.muted}; --accent: ${colors.accent}; --panel: ${colors.panel}; }"
}

private class CachedEditorTemplate(val prefix: String, val suffix: String)

@Volatile
private var cachedEditorTemplate: CachedEditorTemplate? = null

private fun loadThemedEditorTemplate(context: Context, colors: ReplyEditorColors): String {
    val cached = cachedEditorTemplate ?: synchronized(EDITOR_ROOT_STYLE_REGEX) {
        cachedEditorTemplate ?: run {
            val raw = context.assets.open("reply_editor.html").bufferedReader(Charsets.UTF_8).use { it.readText() }
            val match = EDITOR_ROOT_STYLE_REGEX.find(raw)
            val parsed = if (match != null) {
                CachedEditorTemplate(raw.substring(0, match.range.first), raw.substring(match.range.last + 1))
            } else {
                CachedEditorTemplate(raw, "")
            }
            cachedEditorTemplate = parsed
            parsed
        }
    }
    if (cached.suffix.isEmpty()) return cached.prefix
    val rule = formatInitialEditorRootRule(colors)
    return buildString(cached.prefix.length + rule.length + cached.suffix.length) {
        append(cached.prefix)
        append(rule)
        append(cached.suffix)
    }
}

internal data class ReplyFormat(
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strike: Boolean = false,
    val quote: Boolean = false,
    val align: String = "left",
    val list: String = "",
    val color: String = "",
    val size: Int = 3,
)

internal class ReplyEditorPage {
    var ready by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set
    var format by mutableStateOf(ReplyFormat())
        private set
    private var webView: WebView? = null
    private var settings: String? = null
    private var lastColors: ReplyEditorColors? = null
    private var lastHint: String? = null
    private var lastImageLabel: String? = null
    private var lastEnabled: Boolean? = null
    private var lastBackgroundColor: Int? = null
    private var smileys: Map<String, String>? = null

    fun command(name: String, value: String = "") = evaluate("command(${JSONObject.quote(name)},${JSONObject.quote(value)})")

    fun insertImage(kind: String, id: String, url: String) = evaluate(
        "insertImage(${JSONObject.quote(kind)},${JSONObject.quote(id)},${JSONObject.quote(url)})",
    )

    fun snapshot(onResult: (String?) -> Unit) {
        val view = webView ?: return onResult(null)
        if (!ready) return onResult(null)
        view.evaluateJavascript("window.replyEditor.editedHtml()") { result ->
            if (webView === view) onResult(runCatching { JSONTokener(result).nextValue() as? String }.getOrNull())
        }
    }

    fun hideKeyboard() {
        val view = webView ?: return
        view.context.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(view.windowToken, 0)
    }

    fun update(
        colors: ReplyEditorColors,
        colorsJson: JSONObject,
        hint: String,
        imageLabel: String,
        enabled: Boolean,
        urls: Map<String, String>,
    ) {
        if (colors != lastColors || hint != lastHint || imageLabel != lastImageLabel || enabled != lastEnabled) {
            lastColors = colors
            lastHint = hint
            lastImageLabel = imageLabel
            lastEnabled = enabled
            val configuration = "window.replyEditor.setTheme($colorsJson);" +
                "window.replyEditor.configure(${JSONObject.quote(hint)},${JSONObject.quote(imageLabel)},$enabled);"
            if (ready && configuration != settings) webView?.evaluateJavascript(configuration, null)
            settings = configuration
        }
        if (ready && urls != smileys && urls.isNotEmpty()) evaluate("hydrateSmilies(${JSONObject(urls)})")
        smileys = urls
    }

    fun updateBackgroundColor(view: WebView, backgroundColor: Int) {
        if (lastBackgroundColor != backgroundColor) {
            lastBackgroundColor = backgroundColor
            view.setBackgroundColor(backgroundColor)
        }
    }

    private fun evaluate(script: String) {
        if (ready) webView?.evaluateJavascript("window.replyEditor.$script", null)
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun create(
        context: Context,
        backgroundColor: Int,
        initialColors: ReplyEditorColors,
        initialHtml: () -> String,
        onContent: (String?) -> Unit,
        onHasContent: (Boolean) -> Unit = {},
    ): WebView {
        ready = false
        failed = false
        format = ReplyFormat()
        lastBackgroundColor = backgroundColor
        return WebView(context).also { view ->
            webView = view
            view.setBackgroundColor(backgroundColor)
            view.settings.apply {
                javaScriptEnabled = true
                allowFileAccess = false
                allowContentAccess = false
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                javaScriptCanOpenWindowsAutomatically = false
                userAgentString = POCKET300_USER_AGENT
            }
            view.addJavascriptInterface(Bridge(view, onContent, onHasContent), BRIDGE_NAME)
            view.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true

                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? = when {
                    request.isForMainFrame && request.url == editorUri -> {
                        val themedHtml = loadThemedEditorTemplate(context, initialColors)
                        WebResourceResponse("text/html", "UTF-8", ByteArrayInputStream(themedHtml.toByteArray(Charsets.UTF_8)))
                    }
                    !request.isForMainFrame && request.method == "GET" &&
                        request.url.scheme == "https" && request.url.authority == EDITOR_HOST ->
                        replyAttachmentPreview(context.cacheDir, request.url.path)
                            ?: WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(byteArrayOf()))
                    request.isForMainFrame || request.url.scheme != "https" || request.url.host == EDITOR_HOST ->
                        WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(byteArrayOf()))
                    else -> null
                }

                override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                    if (url != EDITOR_URL) view.stopLoading()
                }

                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                    if (webView === view && request.isForMainFrame) failed = true
                }

                override fun onPageFinished(view: WebView, url: String?) {
                    if (webView !== view || url != EDITOR_URL || ready || failed) return
                    val html = JSONObject.quote(initialHtml())
                    val appliedSettings = settings
                    val initScript = buildString {
                        append("window.replyEditor.load(").append(html).append(");")
                        if (appliedSettings != null) append(appliedSettings)
                        append("true;")
                    }
                    view.evaluateJavascript(initScript) {
                        if (webView === view) {
                            if (it == "true") {
                                val latestSettings = settings
                                if (latestSettings != null && latestSettings != appliedSettings) {
                                    view.evaluateJavascript(latestSettings, null)
                                }
                                ready = true
                                smileys?.takeIf { urls -> urls.isNotEmpty() }?.let { urls ->
                                    evaluate("hydrateSmilies(${JSONObject(urls)})")
                                }
                            } else failed = true
                        }
                    }
                }
            }
            view.loadUrl(EDITOR_URL)
        }
    }

    fun release(view: WebView) {
        view.removeJavascriptInterface(BRIDGE_NAME)
        view.stopLoading()
        view.destroy()
        if (webView === view) {
            webView = null
            ready = false
            failed = false
        }
    }

    private inner class Bridge(
        private val view: WebView,
        private val onContent: (String?) -> Unit,
        private val onHasContent: (Boolean) -> Unit,
    ) {
        @JavascriptInterface
        fun hasContentChanged(hasContent: Boolean) {
            view.post { if (webView === view) onHasContent(hasContent) }
        }

        @JavascriptInterface
        fun contentChanged(html: String, original: Boolean) {
            view.post { if (webView === view) onContent(html.takeUnless { original }) }
        }

        @JavascriptInterface
        fun formatChanged(json: String) {
            val data = runCatching { JSONObject(json) }.getOrNull() ?: return
            view.post {
                if (webView === view) format = ReplyFormat(
                    bold = data.optBoolean("bold"),
                    italic = data.optBoolean("italic"),
                    underline = data.optBoolean("underline"),
                    strike = data.optBoolean("strike"),
                    quote = data.optBoolean("quote"),
                    align = data.optString("align", "left"),
                    list = data.optString("list"),
                    color = data.optString("color"),
                    size = data.optInt("size", 3),
                )
            }
        }
    }
}

private const val EDITOR_HOST = "reply-editor.pocket300.invalid"
internal const val REPLY_EDITOR_ORIGIN = "https://$EDITOR_HOST"
private const val EDITOR_URL = "$REPLY_EDITOR_ORIGIN/reply_editor.html"
private val editorUri by lazy { EDITOR_URL.toUri() }
private const val BRIDGE_NAME = "ReplyEditor"
private val EDITOR_ROOT_STYLE_REGEX = Regex(""":root\s*\{[^}]*\}""")

@Composable
internal fun ReplyEditorWebView(
    page: ReplyEditorPage,
    initialHtml: () -> String,
    onContent: (String?) -> Unit,
    onHasContent: (Boolean) -> Unit = {},
    enabled: Boolean,
    smileys: Map<String, String>,
    modifier: Modifier = Modifier,
) {
    val currentInitialHtml = rememberUpdatedState(initialHtml)
    val currentOnContent = rememberUpdatedState(onContent)
    val currentOnHasContent = rememberUpdatedState(onHasContent)
    val scheme = MaterialTheme.colorScheme
    val editorColors = remember(scheme) {
        ReplyEditorColors(
            surface = scheme.surface.cssColor(),
            ink = scheme.onSurface.cssColor(),
            muted = scheme.onSurfaceVariant.cssColor(),
            accent = scheme.primary.cssColor(),
            panel = scheme.surfaceContainerLow.cssColor(),
            dark = scheme.surface.luminance() < 0.5f,
        )
    }
    val colorsJson = remember(editorColors) { editorColors.toJson() }
    val surfaceArgb = scheme.surface.toArgb()
    val hint = stringResource(R.string.thread_reply_hint)
    val imageLabel = stringResource(R.string.reply_editor_attachment)
    AndroidView(
        modifier = modifier,
        factory = { context ->
            page.create(
                context = context,
                backgroundColor = surfaceArgb,
                initialColors = editorColors,
                initialHtml = { currentInitialHtml.value() },
                onContent = { currentOnContent.value(it) },
                onHasContent = { currentOnHasContent.value(it) },
            )
        },
        update = { view ->
            page.updateBackgroundColor(view, surfaceArgb)
            page.update(editorColors, colorsJson, hint, imageLabel, enabled, smileys)
        },
        onRelease = page::release,
    )
}

private fun Color.cssColor(): String = "#" + (toArgb() and 0xffffff).toString(16).padStart(6, '0')
