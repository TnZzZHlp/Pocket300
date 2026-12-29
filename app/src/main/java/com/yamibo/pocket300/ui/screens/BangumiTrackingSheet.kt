package com.yamibo.pocket300.ui.screens

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import com.yamibo.pocket300.ui.icons.OpenInNew
import androidx.compose.material.icons.rounded.Add
import com.yamibo.pocket300.ui.icons.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.yamibo.pocket300.R
import com.yamibo.pocket300.api.BangumiCollectionUpdate
import com.yamibo.pocket300.api.BangumiUserCollection
import com.yamibo.pocket300.data.BangumiSession
import com.yamibo.pocket300.data.BangumiSubjectBinding
import com.yamibo.pocket300.data.BangumiTrackingRepository
import com.yamibo.pocket300.logging.AppLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val collectionStatusOptions = listOf(1, 3, 2, 4, 5)
private val progressKeyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BangumiTrackingSheet(
    listId: Long,
    binding: BangumiSubjectBinding,
    session: BangumiSession,
    repository: BangumiTrackingRepository,
    onCollectionChanged: suspend () -> Unit,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    val account by session.account.collectAsState()
    val userId = account?.user?.userId
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    var saving by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { it != SheetValue.Hidden || !saving },
    )
    val openInBrowser = {
        try {
            uriHandler.openUri("https://bgm.tv/subject/${binding.subjectId}")
        } catch (_: IllegalArgumentException) {
            Toast.makeText(context, R.string.bookshelf_open_bangumi_failed, Toast.LENGTH_SHORT).show()
        }
    }

    ModalBottomSheet(onDismissRequest = { if (!saving) onDismiss() }, sheetState = sheetState) {
        Column(
            modifier = Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    binding.nameCn.ifBlank { binding.name },
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge,
                )
                IconButton(onClick = openInBrowser) {
                    Icon(
                        Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = stringResource(R.string.bangumi_open_in_browser),
                    )
                }
            }
            if (userId == null) {
                Text(stringResource(R.string.bangumi_tracking_sign_in_required))
                Button(onClick = onOpenSettings) {
                    Text(stringResource(R.string.bangumi_open_settings))
                }
                TextButton(onClick = openInBrowser) {
                    Text(stringResource(R.string.bangumi_open_in_browser))
                }
            } else {
                key(listId, binding.subjectId, userId) {
                    BangumiTrackingForm(
                        binding = binding,
                        load = { repository.load(userId, listId, binding.subjectId).also { onCollectionChanged() } },
                        save = {
                            repository.save(userId, listId, binding.subjectId, it)
                            onCollectionChanged()
                        },
                        saving = saving,
                        onSavingChange = { saving = it },
                        onSaved = onDismiss,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BangumiTrackingForm(
    binding: BangumiSubjectBinding,
    load: suspend () -> BangumiUserCollection?,
    save: suspend (BangumiCollectionUpdate) -> Unit,
    saving: Boolean,
    onSavingChange: (Boolean) -> Unit,
    onSaved: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var loadAttempt by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var loadFailed by remember { mutableStateOf(false) }
    var saveFailed by remember { mutableStateOf(false) }
    var type by remember { mutableStateOf<Int?>(null) }
    var episodes by remember { mutableStateOf("0") }
    var volumes by remember { mutableStateOf("0") }
    var rate by remember { mutableIntStateOf(0) }

    LaunchedEffect(loadAttempt) {
        loading = true
        loadFailed = false
        try {
            val collection = load()
            type = collection?.type
            episodes = (collection?.epStatus ?: 0).toString()
            volumes = (collection?.volStatus ?: 0).toString()
            rate = collection?.rate ?: 0
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: Exception) {
            AppLogger.warn("BangumiTracking", failure) {
                "Could not load Bangumi collection for subject ${binding.subjectId}"
            }
            loadFailed = true
        } finally {
            loading = false
        }
    }

    if (loading || saving) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (loading) return
    if (loadFailed) {
        Text(stringResource(R.string.bangumi_tracking_load_failed), color = MaterialTheme.colorScheme.error)
        TextButton(onClick = { loadAttempt++ }) { Text(stringResource(R.string.bangumi_retry)) }
        return
    }

    Text(stringResource(R.string.bangumi_collection_status), style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (status in collectionStatusOptions) {
            FilterChip(
                selected = type == status,
                onClick = { type = status },
                enabled = !saving,
                label = { Text(stringResource(checkNotNull(bangumiCollectionStatusLabel(status)))) },
            )
        }
    }
    val isBook = binding.subjectType == BANGUMI_SUBJECT_TYPE_BOOK
    if (isBook) {
        BangumiProgressStepper(
            label = stringResource(R.string.bangumi_episodes_read),
            value = episodes,
            onValueChange = { episodes = it },
            total = binding.totalEps,
            enabled = !saving,
        )
        BangumiProgressStepper(
            label = stringResource(R.string.bangumi_volumes_read),
            value = volumes,
            onValueChange = { volumes = it },
            total = binding.totalVolumes,
            enabled = !saving,
        )
    }
    BangumiRatingPicker(rate, enabled = !saving, onRate = { rate = it })

    if (saveFailed) {
        Text(stringResource(R.string.bangumi_tracking_save_failed), color = MaterialTheme.colorScheme.error)
    }
    val epStatus = episodes.toIntOrNull()
    val volStatus = volumes.toIntOrNull()
    val progressValid = !isBook || (epStatus != null && volStatus != null)
    Button(
        modifier = Modifier.fillMaxWidth(),
        enabled = !saving && type != null && progressValid,
        onClick = {
            val input = buildBangumiCollectionUpdate(
                subjectType = binding.subjectType,
                type = type,
                rate = rate,
                epStatus = epStatus,
                volStatus = volStatus,
            )
            onSavingChange(true)
            saveFailed = false
            scope.launch {
                try {
                    save(input)
                    onSaved()
                } catch (failure: CancellationException) {
                    throw failure
                } catch (failure: Exception) {
                    AppLogger.warn("BangumiTracking", failure) {
                        "Could not save Bangumi collection for subject ${binding.subjectId} " +
                            "(subjectType=${binding.subjectType})"
                    }
                    saveFailed = true
                } finally {
                    onSavingChange(false)
                }
            }
        },
    ) {
        Text(stringResource(R.string.bangumi_tracking_save))
    }
}

private const val BANGUMI_SUBJECT_TYPE_BOOK = 1

internal fun buildBangumiCollectionUpdate(
    subjectType: Int,
    type: Int?,
    rate: Int?,
    epStatus: Int?,
    volStatus: Int?,
): BangumiCollectionUpdate = if (subjectType == BANGUMI_SUBJECT_TYPE_BOOK) {
    BangumiCollectionUpdate(type = type, rate = rate, epStatus = epStatus, volStatus = volStatus)
} else {
    BangumiCollectionUpdate(type = type, rate = rate, epStatus = null, volStatus = null)
}

@Composable
private fun BangumiProgressStepper(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    total: Int,
    enabled: Boolean,
) {
    val count = value.toIntOrNull() ?: 0
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        IconButton(enabled = enabled && count > 0, onClick = { onValueChange((count - 1).toString()) }) {
            Icon(Icons.Rounded.Remove, contentDescription = stringResource(R.string.bangumi_progress_decrease, label))
        }
        OutlinedTextField(
            modifier = Modifier.weight(1f),
            value = value,
            onValueChange = { if (it.isEmpty() || (it.all(Char::isDigit) && it.toIntOrNull() != null)) onValueChange(it) },
            label = { Text(label) },
            suffix = if (total > 0) {
                { Text(stringResource(R.string.bangumi_progress_total, total)) }
            } else {
                null
            },
            keyboardOptions = progressKeyboardOptions,
            singleLine = true,
            enabled = enabled,
        )
        IconButton(enabled = enabled && count < Int.MAX_VALUE, onClick = { onValueChange((count + 1).toString()) }) {
            Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.bangumi_progress_increase, label))
        }
    }
}

@Composable
private fun BangumiRatingPicker(rate: Int, enabled: Boolean, onRate: (Int) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(R.string.bangumi_user_rating), style = MaterialTheme.typography.titleSmall)
        Box {
            OutlinedButton(enabled = enabled, onClick = { expanded = true }) { Text(bangumiRatingLabel(rate)) }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                for (value in 0..10) {
                    DropdownMenuItem(
                        text = { Text(bangumiRatingLabel(value)) },
                        onClick = {
                            onRate(value)
                            expanded = false
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun bangumiRatingLabel(rate: Int): String =
    if (rate == 0) stringResource(R.string.bangumi_unrated)
    else stringResource(R.string.bangumi_rating_value, rate)
