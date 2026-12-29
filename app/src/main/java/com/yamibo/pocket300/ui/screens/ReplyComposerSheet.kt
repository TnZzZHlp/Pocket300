package com.yamibo.pocket300.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yamibo.pocket300.R
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
internal fun ReplyComposerSheet(
    title: String,
    target: String,
    hint: String,
    submitLabel: String,
    submittingLabel: String,
    draft: String,
    submitting: Boolean,
    threadClosed: Boolean,
    onDraftChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onSubmit: () -> Unit,
    maxLength: Int? = null,
) {
    val currentDraft = rememberUpdatedState(draft)
    ReplyComposerSheet(
        title, target, hint, submitLabel, submittingLabel, { currentDraft.value },
        submitting, threadClosed, onDraftChange, onDismiss, onSubmit, maxLength,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReplyComposerSheet(
    title: String,
    target: String,
    hint: String,
    submitLabel: String,
    submittingLabel: String,
    draft: () -> String,
    submitting: Boolean,
    threadClosed: Boolean,
    onDraftChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onSubmit: () -> Unit,
    maxLength: Int? = null,
) {
    val currentSubmitting = rememberUpdatedState(submitting)
    val sheetState = rememberModalBottomSheetState(
        confirmValueChange = { it != SheetValue.Hidden || !currentSubmitting.value },
    )
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }
    val properties = remember(submitting) {
        ModalBottomSheetProperties(
            shouldDismissOnBackPress = false,
            shouldDismissOnClickOutside = !submitting,
        )
    }
    val editorEnabled = !submitting && !threadClosed
    val dismiss: () -> Unit = {
        if (!currentSubmitting.value) {
            scope.launch {
                sheetState.hide()
                if (!sheetState.isVisible) onDismiss()
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!currentSubmitting.value) onDismiss() },
        sheetState = sheetState,
        sheetGesturesEnabled = !submitting,
        properties = properties,
    ) {
        ImeSheetBehavior(sheetState, focusRequester, threadClosed, editorEnabled, dismiss)
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = dismiss, enabled = !submitting) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.thread_composer_close),
                    )
                }
                Text(
                    title,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                ReplySubmitButton(
                    draft, submitting, threadClosed, maxLength, submitLabel, submittingLabel, onSubmit,
                )
            }
            HorizontalDivider()
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    target,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (threadClosed) {
                    Text(
                        stringResource(R.string.thread_reply_closed),
                        color = MaterialTheme.colorScheme.error,
                    )
                } else {
                    ReplyDraftField(draft, onDraftChange, maxLength, focusRequester, editorEnabled, hint)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ImeSheetBehavior(
    sheetState: SheetState,
    focusRequester: FocusRequester,
    threadClosed: Boolean,
    editorEnabled: Boolean,
    dismiss: () -> Unit,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val imeVisible = WindowInsets.isImeVisible
    BackHandler {
        if (imeVisible) keyboard?.hide() else dismiss()
    }
    LaunchedEffect(sheetState, threadClosed) {
        snapshotFlow { sheetState.isVisible }.first { it }
        if (editorEnabled) {
            focusRequester.requestFocus()
            keyboard?.show()
        }
    }
    LaunchedEffect(imeVisible) {
        if (imeVisible) sheetState.expand()
    }
}

@Composable
private fun ReplySubmitButton(
    draft: () -> String,
    submitting: Boolean,
    threadClosed: Boolean,
    maxLength: Int?,
    submitLabel: String,
    submittingLabel: String,
    onSubmit: () -> Unit,
) {
    val validDraft by remember(draft, maxLength) {
        derivedStateOf {
            val text = draft()
            text.isNotBlank() && (maxLength == null || text.length <= maxLength)
        }
    }
    TextButton(onClick = onSubmit, enabled = validDraft && !submitting && !threadClosed) {
        if (submitting) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        } else {
            Icon(
                Icons.AutoMirrored.Rounded.Send,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(if (submitting) submittingLabel else submitLabel)
    }
}

@Composable
private fun ReplyDraftField(
    draftProvider: () -> String,
    onDraftChange: (String) -> Unit,
    maxLength: Int?,
    focusRequester: FocusRequester,
    editorEnabled: Boolean,
    hint: String,
) {
    val draft = draftProvider()
    OutlinedTextField(
        value = draft,
        onValueChange = { proposed ->
            if (maxLength == null || proposed.length <= maxLength) {
                onDraftChange(proposed)
            }
        },
        modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
        enabled = editorEnabled,
        minLines = 3,
        maxLines = 12,
        placeholder = { Text(hint) },
        supportingText = maxLength?.let { limit ->
            {
                Text(
                    stringResource(
                        R.string.thread_comment_character_count,
                        draft.length,
                        limit,
                    ),
                )
            }
        },
    )
}
