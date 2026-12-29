package com.yamibo.pocket300.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import coil.compose.AsyncImage
import com.yamibo.pocket300.R
import com.yamibo.pocket300.api.YamiboPostAuthor
import com.yamibo.pocket300.api.resolveYamiboAvatarUrl
import com.yamibo.pocket300.ui.rememberPostImageRequest

@Composable
internal fun PostAuthorAvatar(
    author: YamiboPostAuthor,
    size: Dp,
    modifier: Modifier = Modifier,
    allowRemoteImage: Boolean = true,
    useInitials: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    val avatarUrl = author.avatarUrl?.takeIf { allowRemoteImage }
    val resolvedUrl = remember(avatarUrl) { avatarUrl?.let(::resolveYamiboAvatarUrl) }
    val colors = MaterialTheme.colorScheme
    val clickable = onClick != null && (author.id ?: 0) > 0
    val description = if (clickable) stringResource(R.string.post_author_avatar, author.name) else null
    val iconOnly = resolvedUrl == null && !useInitials
    val sized = modifier.size(size)
    val interactiveModifier = when {
        clickable -> sized.clip(CircleShape).clickable(role = Role.Button, onClick = onClick)
        iconOnly -> sized
        else -> sized.clip(CircleShape)
    }
    if (iconOnly) {
        Icon(
            Icons.Rounded.Person,
            contentDescription = description,
            modifier = interactiveModifier
                .background(colors.primaryContainer, CircleShape)
                .padding(size * 0.175f),
            tint = colors.onPrimaryContainer,
        )
        return
    }
    Box(
        modifier = interactiveModifier.background(colors.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        if (resolvedUrl != null) {
            val sizePx = with(LocalDensity.current) { size.roundToPx() }
            var loadFailed by remember(resolvedUrl) { mutableStateOf(false) }
            AsyncImage(
                model = rememberPostImageRequest(resolvedUrl, sizePx = sizePx),
                contentDescription = description,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                onError = { loadFailed = true },
                onSuccess = { loadFailed = false },
            )
            if (!loadFailed) return@Box
        }
        if (useInitials) {
            Text(
                text = author.name.firstOrNull()?.toString().orEmpty(),
                modifier = Modifier.clearAndSetSemantics {
                    if (resolvedUrl == null && description != null) contentDescription = description
                },
                color = colors.onPrimaryContainer,
            )
        } else {
            Icon(
                Icons.Rounded.Person,
                contentDescription = null,
                modifier = Modifier.size(size * 0.65f),
                tint = colors.onPrimaryContainer,
            )
        }
    }
}
