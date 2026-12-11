package com.yamibo.pocket300.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yamibo.pocket300.R
import com.yamibo.pocket300.api.YamiboPostAuthor
import com.yamibo.pocket300.api.YamiboProfileField
import com.yamibo.pocket300.api.YamiboUserProfile
import com.yamibo.pocket300.api.yamiboAvatarUrl
import com.yamibo.pocket300.ui.EmptyState
import com.yamibo.pocket300.ui.LoadState
import com.yamibo.pocket300.ui.ScreenScaffold
import com.yamibo.pocket300.ui.ThreadExternalLinkMenuButton
import com.yamibo.pocket300.ui.api
import com.yamibo.pocket300.ui.components.PostAuthorAvatar
import com.yamibo.pocket300.ui.components.SectionLabel
import com.yamibo.pocket300.ui.icons.OpenInNew
import com.yamibo.pocket300.ui.load
import com.yamibo.pocket300.ui.openInExternalBrowser
import com.yamibo.pocket300.ui.theme.pocketCardBorder
import com.yamibo.pocket300.ui.theme.pocketCardColors
import com.yamibo.pocket300.ui.userProfileWebUrl

internal class UserProfileCacheStore(
    private val clockMillis: () -> Long = { System.currentTimeMillis() },
    private val ttlMillis: Long = DEFAULT_TTL_MILLIS,
    private val maxEntries: Int = MAX_ENTRIES,
) {
    private data class Entry(val profile: YamiboUserProfile, val savedAtMillis: Long)

    private val entries = LinkedHashMap<Int, Entry>(16, 0.75f, true)
    private var activeScopeKey: Int = 0

    @Synchronized
    fun setScope(scopeKey: Int) {
        if (activeScopeKey != scopeKey) {
            activeScopeKey = scopeKey
            entries.clear()
        }
    }

    @Synchronized
    fun get(uid: Int): YamiboUserProfile? = entries[uid]?.profile

    @Synchronized
    fun isFresh(uid: Int): Boolean {
        val entry = entries[uid] ?: return false
        return clockMillis() - entry.savedAtMillis < ttlMillis
    }

    @Synchronized
    fun put(uid: Int, profile: YamiboUserProfile) {
        entries[uid] = Entry(profile, clockMillis())
        while (entries.size > maxEntries) {
            val eldestKey = entries.entries.firstOrNull()?.key ?: break
            entries.remove(eldestKey)
        }
    }

    @Synchronized
    fun remove(uid: Int) {
        entries.remove(uid)
    }

    @Synchronized
    fun clear() {
        entries.clear()
    }

    companion object {
        const val DEFAULT_TTL_MILLIS = 120_000L
        const val MAX_ENTRIES = 64
    }
}

internal val SharedUserProfileCache = UserProfileCacheStore()

private suspend fun loadOtherUserProfile(uid: Int): LoadState<YamiboUserProfile> {
    val result = load { api.auth.getUserProfile(uid, isSelf = false) }
    when (result) {
        is LoadState.Ready -> SharedUserProfileCache.put(uid, result.value)
        is LoadState.Failed -> SharedUserProfileCache.remove(uid)
        LoadState.Loading -> Unit
    }
    return result
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UserProfileBottomSheet(
    author: YamiboPostAuthor,
    offlineOnly: Boolean = false,
    onDismiss: () -> Unit,
    onOpenFullProfile: (YamiboPostAuthor) -> Unit,
) {
    val uid = author.id?.takeIf { it > 0 } ?: return
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var reload by remember(uid) { mutableIntStateOf(0) }
    var state by remember(uid, offlineOnly) {
        mutableStateOf<LoadState<YamiboUserProfile>>(
            SharedUserProfileCache.get(uid)?.let { LoadState.Ready(it) } ?: LoadState.Loading,
        )
    }

    LaunchedEffect(uid, offlineOnly, reload) {
        if (offlineOnly) return@LaunchedEffect
        if (reload == 0 && SharedUserProfileCache.isFresh(uid)) return@LaunchedEffect
        if (state !is LoadState.Ready) state = LoadState.Loading
        val fetched = loadOtherUserProfile(uid)
        state = if (fetched is LoadState.Failed && ("登录" in fetched.message || "权限" in fetched.message)) {
            fetched
        } else {
            mergeProfileRefresh(state, fetched)
        }
    }

    val loaded = (state as? LoadState.Ready)?.value
    val partitioned = remember(loaded?.fields) {
        partitionProfileFields(loaded?.fields.orEmpty())
    }
    val displayAuthor = remember(author, loaded) {
        YamiboPostAuthor(
            avatarUrl = loaded?.avatarUrl?.takeIf(String::isNotBlank) ?: author.avatarUrl ?: yamiboAvatarUrl(uid),
            id = uid,
            name = loaded?.displayName?.takeIf(String::isNotBlank) ?: author.name,
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            UserProfileHeaderRow(
                author = displayAuthor,
                uid = uid,
                userGroup = partitioned.userGroup,
                avatarSize = 56.dp,
                allowRemoteImage = !offlineOnly,
            )

            when {
                offlineOnly -> {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Text(
                            text = stringResource(R.string.user_profile_offline_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                        )
                    }
                }

                state is LoadState.Loading -> {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                    }
                }

                state is LoadState.Failed -> {
                    val failure = state as LoadState.Failed
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = failure.message.ifBlank { stringResource(R.string.user_profile_unavailable) },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { reload++ }) {
                                Text(stringResource(R.string.action_retry))
                            }
                        }
                    }
                }

                state is LoadState.Ready -> {
                    if (partitioned.highlights.isNotEmpty()) {
                        UserProfileHighlightsRow(partitioned.highlights)
                    }
                    val previewDetails = remember(partitioned.details) { partitioned.details.take(4) }
                    if (previewDetails.isNotEmpty()) {
                        UserProfileFieldsCard(previewDetails)
                    } else if (partitioned.highlights.isEmpty()) {
                        Text(
                            text = stringResource(R.string.user_profile_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        if (openInExternalBrowser(context, loaded?.profileUrl ?: userProfileWebUrl(uid))) {
                            onDismiss()
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        stringResource(R.string.action_open_in_browser),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Button(
                    onClick = {
                        onDismiss()
                        onOpenFullProfile(displayAuthor)
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        stringResource(R.string.user_profile_open_full),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
internal fun UserProfileScreen(
    uid: Int,
    initialName: String = "",
    initialAvatarUrl: String = "",
    offlineOnly: Boolean = false,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var reload by remember(uid) { mutableIntStateOf(0) }
    var isRefreshing by remember(uid) { mutableStateOf(false) }
    var state by remember(uid, offlineOnly) {
        mutableStateOf<LoadState<YamiboUserProfile>>(
            if (offlineOnly) {
                SharedUserProfileCache.get(uid)?.let { LoadState.Ready(it) } ?: LoadState.Loading
            } else {
                SharedUserProfileCache.get(uid)?.let { LoadState.Ready(it) } ?: LoadState.Loading
            },
        )
    }

    LaunchedEffect(uid, offlineOnly, reload) {
        if (offlineOnly) {
            isRefreshing = false
            return@LaunchedEffect
        }
        val forceRefresh = reload > 0
        if (!forceRefresh && SharedUserProfileCache.isFresh(uid)) {
            isRefreshing = false
            return@LaunchedEffect
        }
        if (state !is LoadState.Ready) state = LoadState.Loading
        try {
            val fetched = loadOtherUserProfile(uid)
            state = if (fetched is LoadState.Failed && ("登录" in fetched.message || "权限" in fetched.message)) {
                fetched
            } else {
                mergeProfileRefresh(state, fetched)
            }
        } finally {
            isRefreshing = false
        }
    }

    val loaded = (state as? LoadState.Ready)?.value
    val partitioned = remember(loaded?.fields) {
        partitionProfileFields(loaded?.fields.orEmpty())
    }
    val displayName = loaded?.displayName?.takeIf(String::isNotBlank)
        ?: initialName.takeIf(String::isNotBlank)
        ?: stringResource(R.string.user_profile_uid, uid)
    val displayAuthor = remember(uid, displayName, initialAvatarUrl, loaded) {
        YamiboPostAuthor(
            avatarUrl = loaded?.avatarUrl?.takeIf(String::isNotBlank)
                ?: initialAvatarUrl.takeIf(String::isNotBlank)
                ?: yamiboAvatarUrl(uid),
            id = uid,
            name = displayName,
        )
    }
    val profileWebUrl = loaded?.profileUrl?.takeIf(String::isNotBlank) ?: userProfileWebUrl(uid)

    ScreenScaffold(
        title = displayName,
        onBack = onBack,
        onRefresh = if (offlineOnly) {
            null
        } else {
            {
                isRefreshing = true
                reload++
            }
        },
        isRefreshing = !offlineOnly && isRefreshing,
        actions = {
            ThreadExternalLinkMenuButton(url = profileWebUrl)
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 720.dp),
                    shape = RoundedCornerShape(24.dp),
                    colors = pocketCardColors(),
                    border = pocketCardBorder(),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        UserProfileHeaderRow(
                            author = displayAuthor,
                            uid = uid,
                            userGroup = partitioned.userGroup,
                            avatarSize = 64.dp,
                            allowRemoteImage = !offlineOnly,
                        )
                        if (partitioned.highlights.isNotEmpty()) {
                            UserProfileHighlightsRow(partitioned.highlights)
                        }
                        OutlinedButton(
                            onClick = { openInExternalBrowser(context, profileWebUrl) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.user_profile_open_in_browser))
                        }
                    }
                }
            }

            if (offlineOnly) {
                item {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 720.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Text(
                            text = stringResource(R.string.user_profile_offline_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            } else when (val current = state) {
                LoadState.Loading -> item {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }

                is LoadState.Failed -> item {
                    EmptyState(
                        title = stringResource(R.string.user_profile_unavailable),
                        message = current.message,
                        onRetry = {
                            state = LoadState.Loading
                            reload++
                        },
                    )
                }

                is LoadState.Ready -> {
                    if (partitioned.details.isNotEmpty()) {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .widthIn(max = 720.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                SectionLabel(stringResource(R.string.user_profile_details_heading))
                                UserProfileFieldsCard(partitioned.details)
                            }
                        }
                    } else if (partitioned.highlights.isEmpty()) {
                        item {
                            EmptyState(
                                title = stringResource(R.string.user_profile_empty),
                                message = "",
                            )
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun UserProfileHeaderRow(
    author: YamiboPostAuthor,
    uid: Int,
    userGroup: String?,
    avatarSize: androidx.compose.ui.unit.Dp,
    allowRemoteImage: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        PostAuthorAvatar(
            author = author,
            size = avatarSize,
            allowRemoteImage = allowRemoteImage,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = author.name.ifBlank { stringResource(R.string.user_profile_uid, uid) },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                userGroup?.let { group ->
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ) {
                        Text(
                            text = group,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            Text(
                text = stringResource(R.string.user_profile_uid, uid),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun UserProfileHighlightsRow(highlights: List<YamiboProfileField>) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        highlights.forEach { field ->
            Surface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = field.value,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = field.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun UserProfileFieldsCard(fields: List<YamiboProfileField>) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = pocketCardColors(),
        border = pocketCardBorder(),
    ) {
        Column(Modifier.fillMaxWidth()) {
            fields.forEachIndexed { index, field ->
                if (index > 0) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Text(
                        text = field.label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.widthIn(min = 72.dp, max = 112.dp),
                    )
                    Text(
                        text = field.value,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
