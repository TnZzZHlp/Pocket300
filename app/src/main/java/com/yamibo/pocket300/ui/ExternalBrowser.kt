package com.yamibo.pocket300.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.core.net.toUri
import com.yamibo.pocket300.R
import com.yamibo.pocket300.api.YAMIBO_ORIGIN
import com.yamibo.pocket300.ui.icons.Link
import com.yamibo.pocket300.ui.icons.OpenInNew
import java.net.URI

internal fun threadWebUrl(
    threadId: Int,
    page: Int = 1,
    webUrl: String? = null,
): String {
    if (page > 1) return "$YAMIBO_ORIGIN/thread-$threadId-$page-1.html"
    val candidate = webUrl?.trim().orEmpty()
    if (isSafeExternalHttpUrl(candidate)) return candidate
    return "$YAMIBO_ORIGIN/thread-$threadId-1-1.html"
}

internal fun userProfileWebUrl(uid: Int): String =
    "$YAMIBO_ORIGIN/home.php?mod=space&uid=$uid"

internal fun isSafeExternalHttpUrl(url: String): Boolean {
    if (url.isBlank()) return false
    if (isSimpleHttpUrl(url)) return true
    val uri = runCatching { URI(url) }.getOrNull() ?: return false
    val scheme = uri.scheme?.lowercase() ?: return false
    return (scheme == "https" || scheme == "http") && !uri.host.isNullOrBlank()
}

private fun isSimpleHttpUrl(url: String): Boolean {
    var index = when {
        url.startsWith("https://") -> 8
        url.startsWith("http://") -> 7
        else -> return false
    }
    var labelStart = index
    while (index < url.length) {
        val char = url[index]
        if (char == '/' || char == '?') break
        when {
            char in 'a'..'z' || char in 'A'..'Z' -> Unit
            index == labelStart -> return false
            char == '.' && url[index - 1] != '-' -> labelStart = index + 1
            char !in '0'..'9' && char != '-' -> return false
        }
        index++
    }
    if (index == labelStart || url[index - 1] == '-') return false
    while (index < url.length) {
        when (url[index++]) {
            in 'a'..'z', in 'A'..'Z', in '0'..'9', '/', '-', '_', '.', '~', '?', '&', '=', '+' -> Unit
            else -> return false
        }
    }
    return true
}

internal fun openInExternalBrowser(context: Context, url: String): Boolean {
    if (!isSafeExternalHttpUrl(url)) {
        Toast.makeText(context, R.string.external_browser_unavailable, Toast.LENGTH_SHORT).show()
        return false
    }
    return try {
        val intent = Intent(Intent.ACTION_VIEW, url.toUri()).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, R.string.external_browser_unavailable, Toast.LENGTH_SHORT).show()
        false
    } catch (_: Exception) {
        Toast.makeText(context, R.string.external_browser_unavailable, Toast.LENGTH_SHORT).show()
        false
    }
}

internal fun copyLinkToClipboard(context: Context, url: String, label: String = "URL") {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText(label, url))
    Toast.makeText(context, R.string.action_link_copied, Toast.LENGTH_SHORT).show()
}

internal fun formatSharePayload(title: String?, url: String): String {
    val trimmedTitle = title?.trim().orEmpty()
    val trimmedUrl = url.trim()
    return if (trimmedTitle.isNotEmpty()) "$trimmedTitle\n$trimmedUrl" else trimmedUrl
}

internal fun shareThreadLink(context: Context, title: String?, url: String): Boolean {
    if (!isSafeExternalHttpUrl(url)) {
        Toast.makeText(context, R.string.external_browser_unavailable, Toast.LENGTH_SHORT).show()
        return false
    }
    return try {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            if (!title.isNullOrBlank()) putExtra(Intent.EXTRA_SUBJECT, title.trim())
            putExtra(Intent.EXTRA_TEXT, formatSharePayload(title, url))
        }
        val chooser = Intent.createChooser(sendIntent, context.getString(R.string.action_share)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
        true
    } catch (_: Exception) {
        Toast.makeText(context, R.string.action_share_unavailable, Toast.LENGTH_SHORT).show()
        false
    }
}

@Composable
internal fun ThreadExternalLinkMenuButton(
    url: String = "",
    modifier: Modifier = Modifier,
    shareTitle: String? = null,
    iconSize: Dp? = null,
    enabled: Boolean = true,
    urlProvider: (() -> String)? = null,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(
            onClick = { expanded = true },
            enabled = enabled,
            modifier = modifier,
        ) {
            Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = stringResource(R.string.action_more_options),
                modifier = if (iconSize != null) Modifier.size(iconSize) else Modifier,
            )
        }
        if (expanded) {
            val context = LocalContext.current
            val resolvedUrl = urlProvider?.invoke() ?: url
            DropdownMenu(
                expanded = true,
                onDismissRequest = { expanded = false },
            ) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.action_open_in_browser)) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null) },
                    onClick = {
                        expanded = false
                        openInExternalBrowser(context, resolvedUrl)
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.action_copy_link)) },
                    leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null) },
                    onClick = {
                        expanded = false
                        copyLinkToClipboard(context, resolvedUrl)
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.action_share)) },
                    leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                    onClick = {
                        expanded = false
                        shareThreadLink(context, shareTitle, resolvedUrl)
                    },
                )
            }
        }
    }
}
