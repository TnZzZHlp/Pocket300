package com.yamibo.pocket300.ui.screens

import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Notifications
import com.yamibo.pocket300.ui.icons.Logout
import com.yamibo.pocket300.ui.icons.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import com.yamibo.pocket300.ui.icons.DownloadForOffline
import com.yamibo.pocket300.ui.icons.EditNote
import com.yamibo.pocket300.ui.icons.Forum
import com.yamibo.pocket300.ui.icons.History
import com.yamibo.pocket300.ui.icons.Visibility
import com.yamibo.pocket300.ui.icons.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import java.time.LocalDate
import com.yamibo.pocket300.R
import com.yamibo.pocket300.api.GUEST_AUTH_SCOPE_KEY
import com.yamibo.pocket300.api.DEFAULT_SECURITY_QUESTIONS
import com.yamibo.pocket300.api.LoginInput
import com.yamibo.pocket300.api.SecurityQuestionOption
import com.yamibo.pocket300.api.YamiboDailyCheckInState
import com.yamibo.pocket300.api.YamiboDailyCheckInStatus
import com.yamibo.pocket300.api.YamiboProfileField
import com.yamibo.pocket300.api.YamiboSession
import com.yamibo.pocket300.api.YamiboUserProfile
import com.yamibo.pocket300.api.resolveYamiboAvatarUrl
import com.yamibo.pocket300.logging.AppLogger
import com.yamibo.pocket300.ui.ContentFadeInDurationMillis
import com.yamibo.pocket300.ui.ContentFadeOutDurationMillis
import com.yamibo.pocket300.ui.EmptyState
import com.yamibo.pocket300.ui.LoadState
import com.yamibo.pocket300.ui.Loading
import com.yamibo.pocket300.ui.rememberDownloadedThreadCount
import com.yamibo.pocket300.ui.rememberReadingHistoryCount
import com.yamibo.pocket300.ui.ScreenScaffold
import com.yamibo.pocket300.ui.tabContentPadding
import com.yamibo.pocket300.ui.api
import com.yamibo.pocket300.ui.components.SectionLabel
import com.yamibo.pocket300.ui.components.rememberSkeletonPulseAlpha
import com.yamibo.pocket300.ui.load
import com.yamibo.pocket300.ui.rememberPostImageRequest
import com.yamibo.pocket300.ui.theme.pocketCardBorder
import com.yamibo.pocket300.ui.theme.pocketCardColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

internal data class PartitionedProfileFields(
    val userGroup: String?,
    val highlights: List<YamiboProfileField>,
    val details: List<YamiboProfileField>,
)

private val USER_GROUP_LABELS = setOf("用户组", "管理组", "头衔")
private val HIGHLIGHT_LABEL_PRIORITY = listOf("积分", "对象", "主题", "回帖", "帖子", "好友", "威望", "金钱")
private const val MAX_HIGHLIGHT_METRICS = 4

internal fun partitionProfileFields(fields: List<YamiboProfileField>): PartitionedProfileFields {
    var userGroup: String? = null
    val groupIndices = mutableSetOf<Int>()
    fields.forEachIndexed { index, field ->
        if (userGroup == null && field.label.trim() in USER_GROUP_LABELS && field.value.isNotBlank()) {
            userGroup = field.value.trim()
            groupIndices += index
        }
    }

    val highlightEntries = mutableListOf<Pair<Int, YamiboProfileField>>()
    val usedIndices = groupIndices.toMutableSet()
    for (preferredLabel in HIGHLIGHT_LABEL_PRIORITY) {
        if (highlightEntries.size >= MAX_HIGHLIGHT_METRICS) break
        val matchIndex = fields.indexOfFirst { field ->
            val label = field.label.trim()
            (label == preferredLabel || label.startsWith(preferredLabel)) && field.value.isNotBlank()
        }
        if (matchIndex >= 0 && usedIndices.add(matchIndex)) {
            highlightEntries += matchIndex to fields[matchIndex]
        }
    }

    val details = fields.filterIndexed { index, _ -> index !in usedIndices }
    return PartitionedProfileFields(
        userGroup = userGroup,
        highlights = highlightEntries.map { it.second },
        details = details,
    )
}

internal fun <T> mergeProfileRefresh(
    previous: LoadState<T>,
    refreshed: LoadState<T>,
): LoadState<T> = when {
    refreshed is LoadState.Ready -> refreshed
    previous is LoadState.Ready && refreshed is LoadState.Failed -> previous
    else -> refreshed
}

internal class ProfileCacheStore(
    private val clockMillis: () -> Long = { System.currentTimeMillis() },
    private val dayProvider: () -> LocalDate = { LocalDate.now() },
    private val ttlMillis: Long = PROFILE_CACHE_TTL_MILLIS,
) {
    private var session: YamiboSession? = null
    private var hasLoadedSession: Boolean = false
    private var sessionLoadedAtMillis: Long = 0L
    private var profileUid: Int? = null
    private var profile: YamiboUserProfile? = null
    private var profileLoadedAtMillis: Long = 0L
    private var checkInUid: Int? = null
    private var checkIn: YamiboDailyCheckInStatus? = null
    private var checkInLoadedAtMillis: Long = 0L
    private var checkInDay: LocalDate? = null

    fun initialSessionState(): LoadState<YamiboSession?> =
        if (hasLoadedSession) LoadState.Ready(session) else LoadState.Loading

    fun initialProfileState(uid: Int): LoadState<YamiboUserProfile> =
        profile?.takeIf { profileUid == uid }?.let { LoadState.Ready(it) } ?: LoadState.Loading

    fun initialCheckInState(uid: Int): LoadState<YamiboDailyCheckInStatus> =
        checkIn?.takeIf { checkInUid == uid }?.let { LoadState.Ready(it) } ?: LoadState.Loading

    fun isSessionFresh(): Boolean =
        hasLoadedSession && clockMillis() - sessionLoadedAtMillis < ttlMillis

    fun isProfileFresh(uid: Int): Boolean =
        profileUid == uid && profile != null && clockMillis() - profileLoadedAtMillis < ttlMillis

    fun isCheckInFresh(uid: Int): Boolean {
        val cached = checkIn?.takeIf { checkInUid == uid } ?: return false
        return if (cached.state == YamiboDailyCheckInState.CHECKED_IN) {
            checkInDay == dayProvider()
        } else {
            clockMillis() - checkInLoadedAtMillis < ttlMillis
        }
    }

    fun saveSession(value: YamiboSession?) {
        hasLoadedSession = true
        sessionLoadedAtMillis = clockMillis()
        if (session?.uid != value?.uid) {
            profile = null
            profileUid = null
            profileLoadedAtMillis = 0L
            checkIn = null
            checkInUid = null
            checkInLoadedAtMillis = 0L
            checkInDay = null
        }
        session = value
    }

    fun saveProfile(uid: Int, value: YamiboUserProfile) {
        profileUid = uid
        profile = value
        profileLoadedAtMillis = clockMillis()
    }

    fun saveCheckIn(uid: Int, value: YamiboDailyCheckInStatus) {
        checkInUid = uid
        checkIn = value
        checkInLoadedAtMillis = clockMillis()
        checkInDay = dayProvider()
    }

    fun matchesAuthScope(authScopeKey: String): Boolean {
        if (!hasLoadedSession) return false
        return when {
            authScopeKey == GUEST_AUTH_SCOPE_KEY -> session == null
            authScopeKey.startsWith("uid_") -> session != null && "uid_${session!!.uid}" == authScopeKey
            else -> false
        }
    }

    fun clear() {
        session = null
        hasLoadedSession = true
        sessionLoadedAtMillis = clockMillis()
        profileUid = null
        profile = null
        profileLoadedAtMillis = 0L
        checkInUid = null
        checkIn = null
        checkInLoadedAtMillis = 0L
        checkInDay = null
    }

    fun invalidate() {
        session = null
        hasLoadedSession = false
        sessionLoadedAtMillis = 0L
        profileUid = null
        profile = null
        profileLoadedAtMillis = 0L
        checkInUid = null
        checkIn = null
        checkInLoadedAtMillis = 0L
        checkInDay = null
    }

    companion object {
        const val PROFILE_CACHE_TTL_MILLIS = 120_000L
    }
}

private val ProfileScreenCache = ProfileCacheStore()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProfileScreen(
    scrollToTopTrigger: Int = 0,
    unreadNotificationsCount: Int = 0,
    unreadPmCount: Int = 0,
    onAuthStateChanged: () -> Unit,
    onDownloads: () -> Unit,
    onHistory: () -> Unit,
    onNotifications: () -> Unit = {},
    onPrivateMessages: () -> Unit = {},
    onMyThreads: (YamiboSession) -> Unit = {},
    onMyReplies: (YamiboSession) -> Unit = {},
    onSettings: () -> Unit,
) {
    val authScopeKey by api.auth.authScopeKey.collectAsState()
    var sessionState: LoadState<YamiboSession?> by remember {
        val initial = ProfileScreenCache.initialSessionState()
        val mismatchedCache = initial is LoadState.Ready && !ProfileScreenCache.matchesAuthScope(authScopeKey)
        mutableStateOf(
            if (mismatchedCache) {
                if (authScopeKey == GUEST_AUTH_SCOPE_KEY) {
                    ProfileScreenCache.clear()
                    LoadState.Ready(null)
                } else {
                    ProfileScreenCache.invalidate()
                    LoadState.Loading
                }
            } else {
                initial
            },
        )
    }
    var sessionReload by remember { mutableIntStateOf(0) }
    var forceSessionRefresh by remember { mutableStateOf(false) }
    var summaryRefreshToken by remember { mutableIntStateOf(0) }
    var isRefreshing by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val downloadCount = rememberDownloadedThreadCount()
    val historyCount = rememberReadingHistoryCount()
    val isLoggedIn = (sessionState as? LoadState.Ready)?.value != null

    LaunchedEffect(authScopeKey) {
        val currentSession = (sessionState as? LoadState.Ready)?.value
        if (authScopeKey == GUEST_AUTH_SCOPE_KEY) {
            if (currentSession != null || !ProfileScreenCache.matchesAuthScope(authScopeKey)) {
                isRefreshing = false
                ProfileScreenCache.clear()
                sessionState = LoadState.Ready(null)
            }
        } else if (authScopeKey.startsWith("uid_")) {
            val needsReload = sessionState is LoadState.Failed ||
                (sessionState is LoadState.Ready && (currentSession == null || "uid_${currentSession.uid}" != authScopeKey))
            if (needsReload) {
                isRefreshing = false
                ProfileScreenCache.invalidate()
                sessionState = LoadState.Loading
                forceSessionRefresh = false
                sessionReload++
            }
        } else if (authScopeKey.startsWith("auth_")) {
            val needsReload = currentSession != null ||
                !ProfileScreenCache.matchesAuthScope(authScopeKey) ||
                sessionState is LoadState.Failed
            if (needsReload) {
                isRefreshing = false
                ProfileScreenCache.invalidate()
                sessionState = LoadState.Loading
                forceSessionRefresh = true
                sessionReload++
            }
        }
    }

    LaunchedEffect(sessionReload) {
        if (sessionReload == 0 && ProfileScreenCache.isSessionFresh() && ProfileScreenCache.matchesAuthScope(authScopeKey)) {
            return@LaunchedEffect
        }
        val shouldForceRefresh = forceSessionRefresh
        forceSessionRefresh = false
        val result = load { api.auth.getCurrentSession(forceRefresh = shouldForceRefresh) }
        if (result is LoadState.Ready) {
            ProfileScreenCache.saveSession(result.value)
            sessionState = mergeProfileRefresh(sessionState, result)
        } else if (result is LoadState.Failed) {
            val cached = api.auth.peekCurrentSession()
            val latestScope = api.auth.authScopeKey.value
            if (cached != null && latestScope == "uid_${cached.uid}") {
                ProfileScreenCache.saveSession(cached)
                sessionState = LoadState.Ready(cached)
            } else {
                sessionState = mergeProfileRefresh(sessionState, result)
            }
        }
    }
    LaunchedEffect(scrollToTopTrigger) {
        if (scrollToTopTrigger > 0) listState.animateScrollToItem(0)
    }

    ScreenScaffold(
        stringResource(R.string.profile_title),
        onRefresh = if (isLoggedIn) {
            {
                isRefreshing = true
                summaryRefreshToken++
            }
        } else {
            null
        },
        isRefreshing = isRefreshing,
        onSettings = onSettings,
        onTopBarDoubleClick = { coroutineScope.launch { listState.animateScrollToItem(0) } },
    ) { screenPadding ->
        val padding = tabContentPadding(screenPadding)
        when (val current = sessionState) {
            LoadState.Loading -> ProfileLocalActionsPanel(
                modifier = Modifier.padding(padding),
                downloadCount = downloadCount,
                historyCount = historyCount,
                onDownloads = onDownloads,
                onHistory = onHistory,
            ) {
                Loading()
            }

            is LoadState.Failed -> ProfileLocalActionsPanel(
                modifier = Modifier.padding(padding),
                downloadCount = downloadCount,
                historyCount = historyCount,
                onDownloads = onDownloads,
                onHistory = onHistory,
            ) {
                EmptyState(
                    stringResource(R.string.profile_auth_status_unavailable),
                    current.message,
                    onRetry = {
                        sessionState = LoadState.Loading
                        forceSessionRefresh = true
                        sessionReload++
                    },
                )
            }

            is LoadState.Ready -> if (current.value == null) {
                LoginPanel(
                    modifier = Modifier.padding(padding),
                    downloadCount = downloadCount,
                    historyCount = historyCount,
                    onDownloads = onDownloads,
                    onHistory = onHistory,
                    listState = listState,
                ) {
                    ProfileScreenCache.saveSession(it)
                    sessionState = LoadState.Ready(it)
                    onAuthStateChanged()
                }
            } else if (authScopeKey != "uid_${current.value.uid}") {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            } else {
                ProfileSummary(
                    session = current.value,
                    modifier = Modifier.padding(padding),
                    downloadCount = downloadCount,
                    historyCount = historyCount,
                    unreadNotificationsCount = unreadNotificationsCount,
                    unreadPmCount = unreadPmCount,
                    refreshToken = summaryRefreshToken,
                    onRefreshFinished = { isRefreshing = false },
                    onDownloads = onDownloads,
                    onHistory = onHistory,
                    onNotifications = onNotifications,
                    onPrivateMessages = onPrivateMessages,
                    onMyThreads = { onMyThreads(current.value) },
                    onMyReplies = { onMyReplies(current.value) },
                    onLoggedOut = {
                        isRefreshing = false
                        ProfileScreenCache.clear()
                        sessionState = LoadState.Ready(null)
                        onAuthStateChanged()
                    },
                    listState = listState,
                )
            }
        }
    }
}

@Composable
private fun ProfileLocalActionsPanel(
    modifier: Modifier,
    downloadCount: Int,
    historyCount: Int,
    onDownloads: () -> Unit,
    onHistory: () -> Unit,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ProfileLocalLibraryCard(
            downloadCount = downloadCount,
            historyCount = historyCount,
            onDownloads = onDownloads,
            onHistory = onHistory,
        )
        Box(Modifier.fillMaxWidth().weight(1f)) {
            content()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LoginPanel(
    modifier: Modifier,
    downloadCount: Int,
    historyCount: Int,
    onDownloads: () -> Unit,
    onHistory: () -> Unit,
    listState: LazyListState,
    onLoggedIn: (YamiboSession) -> Unit,
) {
    var account by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var answer by rememberSaveable { mutableStateOf("") }
    var passwordVisible by rememberSaveable { mutableStateOf(false) }
    var answerVisible by rememberSaveable { mutableStateOf(false) }
    var selectedQuestion by rememberSaveable { mutableStateOf(0) }
    var questions by remember {
        mutableStateOf<List<SecurityQuestionOption>>(
            DEFAULT_SECURITY_QUESTIONS
        )
    }
    var expanded by remember { mutableStateOf(false) }
    var pendingLoginInput by remember { mutableStateOf<LoginInput?>(null) }
    val submitting = pendingLoginInput != null
    var error by remember { mutableStateOf<String?>(null) }
    val canSubmit = account.isNotBlank() && password.isNotBlank() && !submitting

    fun triggerSubmit() {
        if (canSubmit) {
            pendingLoginInput = LoginInput(account, password, answer, selectedQuestion)
            expanded = false
            error = null
        }
    }

    LaunchedEffect(Unit) {
        questions = runCatching { api.auth.getLoginSecurityQuestions() }.getOrElse { failure ->
            if (failure is CancellationException) throw failure
            AppLogger.warn(TAG, failure) {
                "Could not load login security questions; using built-in defaults"
            }
            DEFAULT_SECURITY_QUESTIONS
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            ProfileLocalLibraryCard(
                downloadCount = downloadCount,
                historyCount = historyCount,
                onDownloads = onDownloads,
                onHistory = onHistory,
            )
        }
        item {
            Card(
                Modifier
                    .fillMaxWidth()
                    .widthIn(max = 720.dp),
                shape = MaterialTheme.shapes.extraLarge,
                colors = pocketCardColors(),
                border = pocketCardBorder(),
            ) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Surface(
                            Modifier.size(44.dp),
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    "百",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                stringResource(R.string.profile_login_heading),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                stringResource(R.string.profile_login_subtitle),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    OutlinedTextField(
                        value = account,
                        onValueChange = { account = it; error = null },
                        enabled = !submitting,
                        label = { Text(stringResource(R.string.profile_account_label)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it; error = null },
                        enabled = !submitting,
                        label = { Text(stringResource(R.string.profile_password_label)) },
                        singleLine = true,
                        visualTransformation = if (passwordVisible) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        trailingIcon = {
                            IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                Icon(
                                    imageVector = if (passwordVisible) {
                                        Icons.Rounded.VisibilityOff
                                    } else {
                                        Icons.Rounded.Visibility
                                    },
                                    contentDescription = stringResource(
                                        if (passwordVisible) R.string.profile_hide_password
                                        else R.string.profile_show_password,
                                    ),
                                )
                            }
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = if (selectedQuestion == 0) ImeAction.Done else ImeAction.Next,
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = { if (selectedQuestion == 0) triggerSubmit() },
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    ExposedDropdownMenuBox(
                        expanded = expanded,
                        onExpandedChange = { if (!submitting) expanded = it },
                    ) {
                        OutlinedTextField(
                            value = questions.firstOrNull { it.id == selectedQuestion }?.label.orEmpty(),
                            onValueChange = {},
                            readOnly = true,
                            enabled = !submitting,
                            label = { Text(stringResource(R.string.profile_security_question_label)) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                            modifier = Modifier
                                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                                .fillMaxWidth(),
                        )
                        ExposedDropdownMenu(
                            expanded = expanded,
                            onDismissRequest = { expanded = false },
                        ) {
                            questions.forEach { question ->
                                DropdownMenuItem(
                                    text = { Text(question.label) },
                                    onClick = {
                                        selectedQuestion = question.id
                                        if (question.id == 0) answer = ""
                                        expanded = false
                                    },
                                )
                            }
                        }
                    }
                    if (selectedQuestion != 0) {
                        OutlinedTextField(
                            value = answer,
                            onValueChange = { answer = it; error = null },
                            enabled = !submitting,
                            label = { Text(stringResource(R.string.profile_security_answer_label)) },
                            singleLine = true,
                            visualTransformation = if (answerVisible) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            trailingIcon = {
                                IconButton(onClick = { answerVisible = !answerVisible }) {
                                    Icon(
                                        imageVector = if (answerVisible) {
                                            Icons.Rounded.VisibilityOff
                                        } else {
                                            Icons.Rounded.Visibility
                                        },
                                        contentDescription = stringResource(
                                            if (answerVisible) R.string.profile_hide_password
                                            else R.string.profile_show_password,
                                        ),
                                    )
                                }
                            },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done,
                            ),
                            keyboardActions = KeyboardActions(onDone = { triggerSubmit() }),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    Button(
                        onClick = ::triggerSubmit,
                        enabled = canSubmit,
                        contentPadding = PaddingValues(vertical = 14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (submitting) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.size(10.dp))
                        }
                        Text(
                            stringResource(
                                if (submitting) R.string.profile_logging_in
                                else R.string.profile_login_action,
                            ),
                        )
                    }
                }
            }
        }
    }
    LaunchedEffect(pendingLoginInput) {
        val input = pendingLoginInput ?: return@LaunchedEffect
        when (val result = load { api.auth.login(input) }) {
            is LoadState.Ready -> onLoggedIn(result.value)
            is LoadState.Failed -> error = result.message
            LoadState.Loading -> Unit
        }
        pendingLoginInput = null
    }
}

private enum class ProfileDetailsPhase { LOADING, READY, FAILED }

@Composable
private fun ProfileSummary(
    session: YamiboSession,
    modifier: Modifier,
    downloadCount: Int,
    historyCount: Int,
    unreadNotificationsCount: Int,
    unreadPmCount: Int,
    refreshToken: Int,
    onRefreshFinished: () -> Unit,
    onDownloads: () -> Unit,
    onHistory: () -> Unit,
    onNotifications: () -> Unit,
    onPrivateMessages: () -> Unit,
    onMyThreads: () -> Unit,
    onMyReplies: () -> Unit,
    onLoggedOut: () -> Unit,
    listState: LazyListState,
) {
    val context = LocalContext.current
    var profile: LoadState<YamiboUserProfile> by remember(session.uid) {
        mutableStateOf(ProfileScreenCache.initialProfileState(session.uid))
    }
    var profileReload by remember(session.uid) { mutableIntStateOf(0) }
    var checkInReload by remember(session.uid) { mutableIntStateOf(0) }
    var checkIn: LoadState<YamiboDailyCheckInStatus> by remember(session.uid) {
        mutableStateOf(ProfileScreenCache.initialCheckInState(session.uid))
    }
    var checkingIn by remember { mutableStateOf(false) }
    var logoutConfirmVisible by rememberSaveable { mutableStateOf(false) }
    var loggingOut by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val logoutFailedMessage = stringResource(R.string.profile_logout_failed)
    val checkInSuccessMessage = stringResource(R.string.profile_daily_check_in_success)

    LaunchedEffect(session.uid, refreshToken) {
        val forceRefresh = refreshToken > 0
        val shouldFetchProfile = forceRefresh || !ProfileScreenCache.isProfileFresh(session.uid)
        val shouldFetchCheckIn = forceRefresh || !ProfileScreenCache.isCheckInFresh(session.uid)
        if (!shouldFetchProfile && !shouldFetchCheckIn) {
            onRefreshFinished()
            return@LaunchedEffect
        }
        try {
            coroutineScope {
                val profileDeferred = if (shouldFetchProfile) {
                    async { load { api.auth.getUserProfile(session.uid) } }
                } else {
                    null
                }
                val checkInDeferred = if (shouldFetchCheckIn) {
                    async { load { api.dailyCheckIn.getStatus(forceRefresh = forceRefresh) } }
                } else {
                    null
                }
                profileDeferred?.await()?.let { fetchedProfile ->
                    if (fetchedProfile is LoadState.Ready) {
                        ProfileScreenCache.saveProfile(session.uid, fetchedProfile.value)
                    }
                    profile = mergeProfileRefresh(profile, fetchedProfile)
                }
                checkInDeferred?.await()?.let { fetchedCheckIn ->
                    if (fetchedCheckIn is LoadState.Ready) {
                        ProfileScreenCache.saveCheckIn(session.uid, fetchedCheckIn.value)
                    }
                    checkIn = mergeProfileRefresh(checkIn, fetchedCheckIn)
                }
            }
        } finally {
            onRefreshFinished()
        }
    }
    LaunchedEffect(session.uid, profileReload) {
        if (profileReload > 0) {
            if (profile !is LoadState.Ready) profile = LoadState.Loading
            val fetched = load { api.auth.getUserProfile(session.uid) }
            if (fetched is LoadState.Ready) {
                ProfileScreenCache.saveProfile(session.uid, fetched.value)
            }
            profile = mergeProfileRefresh(profile, fetched)
        }
    }
    LaunchedEffect(session.uid, checkInReload) {
        if (checkInReload > 0) {
            checkIn = LoadState.Loading
            val fetched = load { api.dailyCheckIn.getStatus(forceRefresh = true) }
            if (fetched is LoadState.Ready) {
                ProfileScreenCache.saveCheckIn(session.uid, fetched.value)
            }
            checkIn = fetched
        }
    }

    val loadedProfile = (profile as? LoadState.Ready)?.value
    val partitioned = remember(loadedProfile?.fields) {
        partitionProfileFields(loadedProfile?.fields.orEmpty())
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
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
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Surface(
                            Modifier.size(64.dp),
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    session.username.take(1),
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                                loadedProfile?.avatarUrl?.let { avatarUrl ->
                                    AsyncImage(
                                        model = rememberPostImageRequest(resolveYamiboAvatarUrl(avatarUrl)),
                                        contentDescription = stringResource(R.string.post_author_avatar, session.username),
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(CircleShape),
                                    )
                                }
                            }
                        }
                        Column(
                            Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    loadedProfile?.displayName?.takeIf { it.isNotBlank() }
                                        ?: session.username,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                partitioned.userGroup?.let { group ->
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
                            if (loadedProfile?.displayName != null && loadedProfile.displayName != session.username) {
                                Text(
                                    session.username,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                stringResource(R.string.profile_uid_and_access, session.uid, session.readAccess),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    val heroMetrics = partitioned.highlights.ifEmpty {
                        listOf(
                            YamiboProfileField(
                                stringResource(R.string.profile_uid_label),
                                session.uid.toString(),
                            ),
                            YamiboProfileField(
                                stringResource(R.string.profile_read_access_label),
                                session.readAccess.toString(),
                            ),
                        )
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                        ) {
                            heroMetrics.forEach { metric ->
                                ProfileMetric(
                                    label = metric.label,
                                    value = metric.value,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
        }
        item {
            DailyCheckInCard(
                state = checkIn,
                submitting = checkingIn,
                onCheckIn = { checkingIn = true },
                onRetry = { checkInReload++ },
            )
        }
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 720.dp),
                shape = MaterialTheme.shapes.large,
                colors = pocketCardColors(),
                border = pocketCardBorder(),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    ProfileLocalLibraryRow(
                        icon = Icons.Rounded.Notifications,
                        title = R.string.notifications_title,
                        description = R.string.profile_notifications_description,
                        count = unreadNotificationsCount,
                        onClick = onNotifications,
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                    ProfileLocalLibraryRow(
                        icon = Icons.Rounded.Email,
                        title = R.string.pm_title,
                        description = R.string.profile_pm_description,
                        count = unreadPmCount,
                        onClick = onPrivateMessages,
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                    ProfileLocalLibraryRow(
                        icon = Icons.Rounded.EditNote,
                        title = R.string.profile_my_threads,
                        description = R.string.profile_my_threads_description,
                        count = 0,
                        onClick = onMyThreads,
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                    ProfileLocalLibraryRow(
                        icon = Icons.Rounded.Forum,
                        title = R.string.profile_my_replies,
                        description = R.string.profile_my_replies_description,
                        count = 0,
                        onClick = onMyReplies,
                    )
                }
            }
        }
        item {
            ProfileLocalLibraryCard(
                downloadCount = downloadCount,
                historyCount = historyCount,
                onDownloads = onDownloads,
                onHistory = onHistory,
            )
        }
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 720.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SectionLabel(stringResource(R.string.profile_details_section))
                val detailsPhase = when (profile) {
                    LoadState.Loading -> ProfileDetailsPhase.LOADING
                    is LoadState.Failed -> ProfileDetailsPhase.FAILED
                    is LoadState.Ready -> ProfileDetailsPhase.READY
                }
                AnimatedContent(
                    targetState = detailsPhase,
                    transitionSpec = {
                        fadeIn(tween(ContentFadeInDurationMillis)) togetherWith
                            fadeOut(tween(ContentFadeOutDurationMillis))
                    },
                    label = "profile-details",
                ) { phase ->
                    when (phase) {
                        ProfileDetailsPhase.LOADING -> ProfileDetailsLoadingSkeleton()
                        ProfileDetailsPhase.FAILED -> {
                            val failedMessage = (profile as? LoadState.Failed)?.message.orEmpty()
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = MaterialTheme.shapes.large,
                                colors = pocketCardColors(),
                                border = pocketCardBorder(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 18.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Text(
                                        failedMessage,
                                        color = MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.weight(1f),
                                    )
                                    OutlinedButton(onClick = { profileReload++ }) {
                                        Text(stringResource(R.string.profile_daily_check_in_retry))
                                    }
                                }
                            }
                        }

                        ProfileDetailsPhase.READY -> {
                            val detailFields = partitioned.details
                            if (detailFields.isEmpty()) {
                                if (loadedProfile?.fields.isNullOrEmpty()) {
                                    Text(
                                        stringResource(R.string.profile_details_empty),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                            } else {
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = MaterialTheme.shapes.large,
                                    colors = pocketCardColors(),
                                    border = pocketCardBorder(),
                                ) {
                                    Column {
                                        detailFields.forEachIndexed { index, field ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 18.dp, vertical = 12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                            ) {
                                                Text(
                                                    field.label,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                                Text(
                                                    field.value,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.Medium,
                                                    textAlign = TextAlign.End,
                                                    modifier = Modifier.weight(1f),
                                                )
                                            }
                                            if (index < detailFields.lastIndex) {
                                                HorizontalDivider(
                                                    Modifier.padding(horizontal = 18.dp),
                                                    color = MaterialTheme.colorScheme.outlineVariant,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 720.dp)
                    .padding(top = 4.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                error?.let {
                    Text(
                        it,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
                OutlinedButton(
                    onClick = { logoutConfirmVisible = true },
                    enabled = !loggingOut,
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                    border = BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.error.copy(alpha = 0.45f),
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.Logout,
                        contentDescription = null,
                        Modifier.size(18.dp),
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(
                        stringResource(
                            if (loggingOut) R.string.profile_logging_out
                            else R.string.profile_logout_action,
                        ),
                    )
                }
            }
        }
    }
    if (logoutConfirmVisible) {
        AlertDialog(
            onDismissRequest = { logoutConfirmVisible = false },
            title = { Text(stringResource(R.string.profile_logout_confirm_title)) },
            text = { Text(stringResource(R.string.profile_logout_confirm_message)) },
            dismissButton = {
                TextButton(onClick = { logoutConfirmVisible = false }) {
                    Text(stringResource(R.string.logs_cancel))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        logoutConfirmVisible = false
                        loggingOut = true
                    },
                ) {
                    Text(
                        stringResource(R.string.profile_logout_action),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
        )
    }
    if (loggingOut) LaunchedEffect(Unit) {
        runCatching { api.auth.logout() }
            .onSuccess { onLoggedOut() }
            .onFailure { failure ->
                if (failure is CancellationException) throw failure
                AppLogger.warn(TAG, failure) { "Logout failed" }
                if (!api.auth.isAuthenticated.value) {
                    onLoggedOut()
                } else {
                    error = failure.message ?: logoutFailedMessage
                }
            }
        loggingOut = false
    }
    if (checkingIn) LaunchedEffect(Unit) {
        val result = load { api.dailyCheckIn.checkIn() }
        if (result is LoadState.Ready) {
            ProfileScreenCache.saveCheckIn(session.uid, result.value)
            Toast.makeText(context, checkInSuccessMessage, Toast.LENGTH_SHORT).show()
            profileReload++
        }
        checkIn = result
        checkingIn = false
    }
}

@Composable
private fun ProfileDetailsLoadingSkeleton() {
    val basePlaceholder = MaterialTheme.colorScheme.surfaceVariant
    val divider = MaterialTheme.colorScheme.outlineVariant
    val pulseAlpha = rememberSkeletonPulseAlpha()
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = pocketCardColors(),
        border = pocketCardBorder(),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(176.dp)
                .padding(horizontal = 18.dp)
                .semantics { progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate },
        ) {
            val placeholder = basePlaceholder.copy(alpha = basePlaceholder.alpha * pulseAlpha.value)
            val rowHeight = 44.dp.toPx()
            val barHeight = 12.dp.toPx()
            val radius = CornerRadius(4.dp.toPx())
            repeat(4) { row ->
                val y = row * rowHeight + (rowHeight - barHeight) / 2f
                drawRoundRect(
                    color = placeholder,
                    topLeft = Offset(0f, y),
                    size = Size(size.width * 0.24f, barHeight),
                    cornerRadius = radius,
                )
                val valueWidth = size.width * (if (row % 2 == 0) 0.36f else 0.28f)
                drawRoundRect(
                    color = placeholder,
                    topLeft = Offset(size.width - valueWidth, y),
                    size = Size(valueWidth, barHeight),
                    cornerRadius = radius,
                )
                if (row < 3) {
                    val dividerY = (row + 1) * rowHeight
                    drawLine(divider, Offset(0f, dividerY), Offset(size.width, dividerY))
                }
            }
        }
    }
}

private const val TAG = "ProfileScreen"

@Composable
private fun DailyCheckInCard(
    state: LoadState<YamiboDailyCheckInStatus>,
    submitting: Boolean,
    onCheckIn: () -> Unit,
    onRetry: () -> Unit,
) {
    val checkedIn = (state as? LoadState.Ready)?.value?.state ==
        YamiboDailyCheckInState.CHECKED_IN
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 720.dp),
        shape = MaterialTheme.shapes.large,
        colors = pocketCardColors(),
        border = pocketCardBorder(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(
                if (checkedIn) Icons.Rounded.CheckCircle else Icons.Rounded.CalendarMonth,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    stringResource(R.string.profile_daily_check_in),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    when (state) {
                        LoadState.Loading -> stringResource(R.string.profile_daily_check_in_loading)
                        is LoadState.Failed -> state.message
                        is LoadState.Ready -> stringResource(
                            if (checkedIn) R.string.profile_daily_check_in_done
                            else R.string.profile_daily_check_in_description,
                        )
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (state is LoadState.Failed) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            when (state) {
                LoadState.Loading -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                is LoadState.Failed -> OutlinedButton(onClick = onRetry) {
                    Text(stringResource(R.string.profile_daily_check_in_retry))
                }
                is LoadState.Ready -> Button(
                    onClick = onCheckIn,
                    enabled = !checkedIn && !submitting,
                ) {
                    if (submitting) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.size(8.dp))
                    }
                    Text(
                        stringResource(
                            when {
                                checkedIn -> R.string.profile_daily_check_in_done
                                submitting -> R.string.profile_daily_check_in_submitting
                                else -> R.string.profile_daily_check_in_action
                            },
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileLocalLibraryCard(
    downloadCount: Int,
    historyCount: Int,
    onDownloads: () -> Unit,
    onHistory: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 720.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SectionLabel(stringResource(R.string.profile_local_section))
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            colors = pocketCardColors(),
            border = pocketCardBorder(),
        ) {
            Column {
                ProfileLocalLibraryRow(
                    icon = Icons.Rounded.DownloadForOffline,
                    title = R.string.profile_downloads,
                    description = R.string.profile_downloads_description,
                    count = downloadCount,
                    onClick = onDownloads,
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 18.dp),
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
                ProfileLocalLibraryRow(
                    icon = Icons.Rounded.History,
                    title = R.string.profile_reading_history,
                    description = R.string.profile_reading_history_description,
                    count = historyCount,
                    onClick = onHistory,
                )
            }
        }
    }
}

@Composable
private fun ProfileLocalLibraryRow(
    icon: ImageVector,
    @StringRes title: Int,
    @StringRes description: Int,
    count: Int,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(description),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (count > 0) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ) {
                Text(
                    text = stringResource(R.string.profile_count_badge, count),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
        Icon(
            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ProfileMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
