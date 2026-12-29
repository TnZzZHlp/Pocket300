package com.yamibo.pocket300.ui.editor

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yamibo.pocket300.Pocket300Application
import com.yamibo.pocket300.R
import com.yamibo.pocket300.api.ReplyImageException
import com.yamibo.pocket300.api.YamiboPostsApi
import com.yamibo.pocket300.api.YamiboSmiley
import com.yamibo.pocket300.ui.icons.FormatQuote
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class VisualReplyDraft(initialText: String = "", initialPreviews: Map<Int, String> = emptyMap()) {
    var text by mutableStateOf(initialText)
    var previews by mutableStateOf(initialPreviews)

    fun clear() {
        text = ""
        previews = emptyMap()
    }

    companion object {
        val Saver = mapSaver(
            save = { draft: VisualReplyDraft -> draft.previews.mapKeys { it.key.toString() } + ("text" to draft.text) },
            restore = { values ->
                val previews = values.mapNotNull { (id, url) -> id.toIntOrNull()?.let { it to (url as String) } }.toMap()
                VisualReplyDraft(values["text"] as? String ?: "", previews)
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VisualReplyEditor(
    posts: YamiboPostsApi,
    threadId: Int,
    forumId: Int,
    subject: String,
    draft: VisualReplyDraft,
    submitting: Boolean,
    threadClosed: Boolean,
    editorEnabled: Boolean = true,
    quoteBanner: String? = null,
    onClearQuote: (() -> Unit)? = null,
    submitEnabledExtra: Boolean = true,
    headerContent: (@Composable () -> Unit)? = null,
    onDismiss: () -> Unit,
    onSubmit: (String, List<Int>) -> Unit,
) {
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val page = remember { ReplyEditorPage() }
    var sourceMode by rememberSaveable { mutableStateOf(false) }
    var visualEntryText by remember { mutableStateOf(draft.text) }
    var smileysOpen by rememberSaveable { mutableStateOf(false) }
    var linkOpen by rememberSaveable { mutableStateOf(false) }
    var pendingImage by rememberSaveable { mutableStateOf<Uri?>(null) }
    var uploading by remember { mutableStateOf(false) }
    var uploadError by remember { mutableStateOf<Exception?>(null) }
    var syncing by remember { mutableStateOf(false) }
    var smileyGroups by remember { mutableStateOf<List<List<YamiboSmiley>>?>(null) }
    var smileyLoadFailed by remember { mutableStateOf(false) }
    var smileyLoadAttempt by remember { mutableIntStateOf(0) }
    val smileyUrls = remember(smileyGroups) {
        buildMap {
            smileyGroups.orEmpty().forEach { group ->
                group.forEach { smiley ->
                    if (editorHttpUrl(smiley.imageUrl) != null) put(smiley.code, smiley.imageUrl)
                }
            }
        }
    }
    var visualHasContent by remember { mutableStateOf(draft.text.isNotBlank()) }
    val contentSyncJob = remember { arrayOfNulls<Job>(1) }
    var precomputedInitialHtml by remember { mutableStateOf<Pair<String, String>?>(null) }
    val busy = uploading || submitting || syncing
    val editable = forumId > 0 && !threadClosed && editorEnabled && !submitting
    val hasSourceContent by remember(draft) { derivedStateOf(structuralEqualityPolicy()) { draft.text.isNotBlank() } }
    val hasDraftContent = if (sourceMode) hasSourceContent else visualHasContent

    LaunchedEffect(visualEntryText, sourceMode, smileyUrls, draft.previews) {
        if (sourceMode) return@LaunchedEffect
        val sourceText = visualEntryText
        val html = withContext(Dispatchers.Default) {
            BbcodeConverter.bbcodeToHtml(sourceText, smileyUrls, draft.previews)
        }
        precomputedInitialHtml = sourceText to html
    }

    LaunchedEffect(posts, smileyLoadAttempt, threadClosed) {
        if (threadClosed) return@LaunchedEffect
        smileyLoadFailed = false
        try {
            smileyGroups = posts.getSmileyGroups()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            smileyLoadFailed = true
        }
    }

    val pickImage = rememberLauncherForActivityResult(PickVisualMedia()) { pendingImage = it }
    val canUpload = editable && !sourceMode && page.ready && !busy
    LaunchedEffect(pendingImage, canUpload) {
        val uri = pendingImage ?: return@LaunchedEffect
        if (!canUpload) return@LaunchedEffect
        pendingImage = null
        uploading = true
        scope.launch {
            try {
                val permission = posts.getReplyUploadPermission(forumId)
                var file = readReplyImage(context.contentResolver, uri, permission)
                val uploaded = try {
                    posts.uploadReplyImage(permission, file.bytes, file.filename, file.mediaType)
                } catch (error: ReplyImageException) {
                    if (isUnsupportedReplyImageTypeError(error) && file.mediaType != "image/jpeg") {
                        file = readReplyImage(context.contentResolver, uri, permission, forceJpeg = true)
                        posts.uploadReplyImage(permission, file.bytes, file.filename, file.mediaType)
                    } else {
                        throw error
                    }
                }
                val preview = cacheReplyAttachmentPreview(context.cacheDir, file) ?: uploaded.imageUrl
                draft.previews = draft.previews + (uploaded.aid to preview)
                page.insertImage("attachment", uploaded.aid.toString(), preview)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                uploadError = error
            } finally {
                uploading = false
            }
        }
    }
    uploadError?.let { error ->
        val label = replyUploadErrorMessage(error)
        val message = if (label == R.string.reply_editor_upload_rejected) {
            stringResource(label, (error as ReplyImageException).serverCode.orEmpty())
        } else stringResource(label)
        LaunchedEffect(error, message) {
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            uploadError = null
        }
    }

    fun hideKeyboard() {
        page.hideKeyboard()
        keyboard?.hide()
    }

    fun reviewVisualContent(next: (String) -> Unit) {
        if (uploading || submitting || syncing) return
        if (sourceMode || !page.ready) {
            next(draft.text)
        } else {
            syncing = true
            contentSyncJob[0]?.cancel()
            contentSyncJob[0] = null
            page.snapshot { html ->
                scope.launch {
                    try {
                        val converted = if (html == null) {
                            visualEntryText
                        } else {
                            withContext(Dispatchers.Default) { BbcodeConverter.htmlToBbcode(html) }
                        }
                        draft.text = converted
                        visualHasContent = converted.isNotBlank()
                        next(converted)
                    } finally {
                        syncing = false
                    }
                }
            }
        }
    }

    fun dismiss() = reviewVisualContent {
        hideKeyboard()
        onDismiss()
    }

    VisualEditorBackHandler(
        smileysOpen = smileysOpen,
        onCloseSmileys = { smileysOpen = false },
        onHideKeyboard = ::hideKeyboard,
        onDismiss = ::dismiss,
    )

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.statusBarsPadding().displayCutoutPadding().navigationBarsPadding().imePadding()) {
            ReplyEditorHeader(
                subject = subject,
                sourceMode = sourceMode,
                canClose = !busy,
                canToggle = !busy && editable,
                canSubmit = !busy && editable && hasDraftContent && submitEnabledExtra && (sourceMode || page.ready),
                submitting = submitting,
                onClose = ::dismiss,
                onToggle = {
                    reviewVisualContent {
                        hideKeyboard()
                        if (sourceMode) {
                            visualEntryText = draft.text
                            visualHasContent = draft.text.isNotBlank()
                        }
                        sourceMode = !sourceMode
                        smileysOpen = false
                    }
                },
                onSend = {
                    reviewVisualContent { text ->
                        if (text.isNotBlank()) {
                            hideKeyboard()
                            scope.launch {
                                val attachmentIds = withContext(Dispatchers.Default) {
                                    BbcodeConverter.extractAttachmentIds(text)
                                }
                                onSubmit(text, attachmentIds)
                            }
                        }
                    }
                },
            )
            if (headerContent != null) {
                headerContent()
            }
            if (!quoteBanner.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FormatQuote,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = quoteBanner,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 8.dp),
                        )
                        if (onClearQuote != null) {
                            IconButton(
                                onClick = onClearQuote,
                                enabled = !submitting,
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.thread_reply_quote_clear),
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }
            HorizontalDivider()
            when {
                threadClosed -> Box(Modifier.fillMaxWidth().weight(1f).padding(16.dp)) {
                    Text(stringResource(R.string.thread_reply_closed), color = MaterialTheme.colorScheme.error)
                }
                sourceMode -> VisualSourceEditorField(
                    draft = draft,
                    enabled = editable,
                    modifier = Modifier.fillMaxWidth().weight(1f).padding(12.dp),
                )
                else -> {
                    Box(Modifier.fillMaxWidth().weight(1f)) {
                        ReplyEditorWebView(
                            page = page,
                            initialHtml = {
                                val cached = precomputedInitialHtml
                                if (cached != null && cached.first == visualEntryText) cached.second
                                else BbcodeConverter.bbcodeToHtml(visualEntryText, smileyUrls, draft.previews)
                            },
                            onHasContent = { visualHasContent = it },
                            onContent = { html ->
                                contentSyncJob[0]?.cancel()
                                if (html == null) {
                                    draft.text = visualEntryText
                                    visualHasContent = visualEntryText.isNotBlank()
                                } else {
                                    contentSyncJob[0] = scope.launch {
                                        val converted = withContext(Dispatchers.Default) {
                                            BbcodeConverter.htmlToBbcode(html)
                                        }
                                        draft.text = converted
                                        visualHasContent = converted.isNotBlank()
                                    }
                                }
                            },
                            enabled = editable,
                            smileys = smileyUrls,
                            modifier = Modifier.fillMaxSize(),
                        )
                        if (!page.ready && !page.failed) {
                            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface))
                        }
                        if (page.failed) {
                            Surface(Modifier.fillMaxSize()) {
                                Text(stringResource(R.string.reply_editor_visual_failed), Modifier.padding(16.dp))
                            }
                        }
                    }
                }
            }
            if (uploading) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(
                    stringResource(R.string.reply_editor_uploading),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (!sourceMode && !threadClosed) {
                HorizontalDivider()
                ReplyEditorToolbar(
                    page = page,
                    enabled = page.ready && editable && !busy,
                    smileysOpen = smileysOpen,
                    onSmileys = {
                        if (!smileysOpen) hideKeyboard()
                        smileysOpen = !smileysOpen
                    },
                    onLink = { hideKeyboard(); linkOpen = true },
                    onImage = {
                        hideKeyboard()
                        smileysOpen = false
                        pickImage.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
                    },
                )
                if (smileysOpen && editable) {
                    VisualSmileyPanelHost(
                        threadId = threadId,
                        smileyGroups = smileyGroups,
                        smileyLoadFailed = smileyLoadFailed,
                        onRetry = { smileyLoadAttempt++ },
                        onPick = { smiley -> page.insertImage("smiley", smiley.code, smiley.imageUrl) },
                    )
                }
            }
        }
    }
    if (linkOpen && !sourceMode && editable) {
        ReplyLinkDialog(onDismiss = { linkOpen = false }) { url ->
            linkOpen = false
            page.command("link", url)
        }
    }
}

@Composable
private fun VisualSourceEditorField(
    draft: VisualReplyDraft,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = draft.text,
        onValueChange = { draft.text = it },
        placeholder = { Text(stringResource(R.string.thread_reply_hint)) },
        modifier = modifier,
        enabled = enabled,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VisualEditorBackHandler(
    smileysOpen: Boolean,
    onCloseSmileys: () -> Unit,
    onHideKeyboard: () -> Unit,
    onDismiss: () -> Unit,
) {
    val verificationVisible by Pocket300Application.wafGate.interactiveVerificationVisible.collectAsState()
    val imeVisible = WindowInsets.isImeVisible
    BackHandler(enabled = !verificationVisible) {
        when {
            imeVisible -> onHideKeyboard()
            smileysOpen -> onCloseSmileys()
            else -> onDismiss()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VisualSmileyPanelHost(
    threadId: Int,
    smileyGroups: List<List<YamiboSmiley>>?,
    smileyLoadFailed: Boolean,
    onRetry: () -> Unit,
    onPick: (YamiboSmiley) -> Unit,
) {
    if (!WindowInsets.isImeVisible) {
        ReplySmileyPanel(threadId, smileyGroups, smileyLoadFailed, onRetry, onPick)
    }
}

@Composable
private fun ReplyEditorHeader(
    subject: String,
    sourceMode: Boolean,
    canClose: Boolean,
    canToggle: Boolean,
    canSubmit: Boolean,
    submitting: Boolean,
    onClose: () -> Unit,
    onToggle: () -> Unit,
    onSend: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onClose, enabled = canClose) {
            Icon(Icons.Rounded.Close, stringResource(R.string.thread_composer_close))
        }
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(stringResource(R.string.thread_reply_title), style = MaterialTheme.typography.titleMedium)
            if (subject.isNotBlank()) {
                Text(subject, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        TextButton(onClick = onToggle, enabled = canToggle) {
            Text(stringResource(if (sourceMode) R.string.reply_editor_visual else R.string.reply_editor_source))
        }
        IconButton(onClick = onSend, enabled = canSubmit) {
            if (submitting) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            } else {
                Icon(Icons.AutoMirrored.Rounded.Send, stringResource(R.string.thread_reply_action))
            }
        }
    }
}

@Composable
private fun ReplyLinkDialog(onDismiss: () -> Unit, onInsert: (String) -> Unit) {
    var field by rememberSaveable { mutableStateOf("") }
    val url = editorHttpUrl(field.trim())?.takeUnless { '[' in it || ']' in it }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.reply_editor_link)) },
        text = {
            OutlinedTextField(
                value = field,
                onValueChange = { field = it },
                label = { Text(stringResource(R.string.reply_editor_link_url)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(onClick = { url?.let(onInsert) }, enabled = url != null) {
                Text(stringResource(R.string.reply_editor_insert))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.thread_reply_cancel)) }
        },
    )
}
