package com.yamibo.pocket300.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.yamibo.pocket300.R
import com.yamibo.pocket300.data.CustomListQuickReaderMode
import com.yamibo.pocket300.data.CustomListQuickReaderNavigation
import com.yamibo.pocket300.data.CustomThreadList
import com.yamibo.pocket300.data.resolveEffectiveQuickReaderMode
import com.yamibo.pocket300.ui.ReaderMode

internal data class QuickReaderTarget(
    val targetFloor: Int,
    val targetPostIndex: Int,
    val mode: ReaderMode,
)

internal fun resolveQuickReaderTarget(
    list: CustomThreadList,
    lastReadFloor: Int?,
): QuickReaderTarget {
    val mode = when (resolveEffectiveQuickReaderMode(list)) {
        CustomListQuickReaderMode.IMAGES -> ReaderMode.IMAGES
        CustomListQuickReaderMode.TEXT,
        CustomListQuickReaderMode.AUTO,
        -> ReaderMode.TEXT
    }
    val resumeFloor = lastReadFloor?.takeIf { list.quickReaderResumeLastFloor && it > 0 }
    return if (resumeFloor != null) {
        QuickReaderTarget(targetFloor = resumeFloor, targetPostIndex = 0, mode = mode)
    } else {
        QuickReaderTarget(
            targetFloor = 0,
            targetPostIndex = list.quickReaderPostIndex.coerceAtLeast(1),
            mode = mode,
        )
    }
}

@StringRes
internal fun CustomListQuickReaderMode.labelResource(): Int = when (this) {
    CustomListQuickReaderMode.AUTO -> R.string.bookshelf_quick_reader_mode_auto
    CustomListQuickReaderMode.TEXT -> R.string.bookshelf_quick_reader_mode_text
    CustomListQuickReaderMode.IMAGES -> R.string.bookshelf_quick_reader_mode_images
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QuickReaderModePicker(
    mode: CustomListQuickReaderMode,
    effectiveMode: CustomListQuickReaderMode,
    onModeChange: (CustomListQuickReaderMode) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.bookshelf_quick_reader_mode),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CustomListQuickReaderMode.entries.forEach { option ->
                FilterChip(
                    selected = mode == option,
                    onClick = { onModeChange(option) },
                    label = { Text(stringResource(option.labelResource())) },
                )
            }
        }
        if (mode == CustomListQuickReaderMode.AUTO) {
            Text(
                stringResource(
                    R.string.bookshelf_quick_reader_navigation_auto_hint,
                    stringResource(effectiveMode.labelResource()),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@StringRes
internal fun CustomListQuickReaderNavigation.labelResource(): Int = when (this) {
    CustomListQuickReaderNavigation.AUTO -> R.string.bookshelf_quick_reader_navigation_auto
    CustomListQuickReaderNavigation.THREAD -> R.string.bookshelf_quick_reader_navigation_thread
    CustomListQuickReaderNavigation.FLOOR -> R.string.bookshelf_quick_reader_navigation_floor
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QuickReaderNavigationPicker(
    navigation: CustomListQuickReaderNavigation,
    effectiveNavigation: CustomListQuickReaderNavigation,
    onNavigationChange: (CustomListQuickReaderNavigation) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.bookshelf_quick_reader_navigation),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CustomListQuickReaderNavigation.entries.forEach { option ->
                FilterChip(
                    selected = navigation == option,
                    onClick = { onNavigationChange(option) },
                    label = { Text(stringResource(option.labelResource())) },
                )
            }
        }
        if (navigation == CustomListQuickReaderNavigation.AUTO) {
            Text(
                stringResource(
                    R.string.bookshelf_quick_reader_navigation_auto_hint,
                    stringResource(effectiveNavigation.labelResource()),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
