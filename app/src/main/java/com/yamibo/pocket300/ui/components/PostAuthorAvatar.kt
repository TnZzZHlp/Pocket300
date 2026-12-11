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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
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
    val colors = MaterialTheme.colorScheme
    val interactiveModifier = if (onClick != null && (author.id ?: 0) > 0) {
        modifier
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
    } else {
        modifier
    }
    if (avatarUrl == null && !useInitials) {
        Icon(
            Icons.Rounded.Person,
            contentDescription = if (onClick != null && (author.id ?: 0) > 0) {
                stringResource(R.string.post_author_avatar, author.name)
            } else {
                null
            },
            modifier = interactiveModifier
                .size(size)
                .background(colors.primaryContainer, CircleShape)
                .padding(size * 0.175f),
            tint = colors.onPrimaryContainer,
        )
        return
    }
    Surface(
        modifier = interactiveModifier.size(size),
        shape = CircleShape,
        color = colors.primaryContainer,
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (useInitials) {
                Text(
                    text = author.name.firstOrNull()?.toString().orEmpty(),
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
            if (avatarUrl != null) {
                AsyncImage(
                    model = rememberPostImageRequest(resolveYamiboAvatarUrl(avatarUrl)),
                    contentDescription = stringResource(R.string.post_author_avatar, author.name),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape),
                )
            }
        }
    }
}
