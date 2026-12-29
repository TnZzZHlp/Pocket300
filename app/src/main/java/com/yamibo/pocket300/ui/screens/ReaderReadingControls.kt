package com.yamibo.pocket300.ui.screens

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import com.yamibo.pocket300.ui.icons.ChevronLeft
import com.yamibo.pocket300.ui.icons.ChevronRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.yamibo.pocket300.R
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
internal fun ReaderFloorBar(
    switchingFloor: Boolean,
    onPrevious: (() -> Unit)?,
    onNext: (() -> Unit)?,
    onContents: (() -> Unit)?,
    previousLabel: String = stringResource(R.string.reader_previous_floor),
    nextLabel: String = stringResource(R.string.reader_next_floor),
    contentsDescription: String = stringResource(R.string.reader_floor_contents),
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(
            enabled = !switchingFloor && onPrevious != null,
            onClick = { onPrevious?.invoke() },
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        ) {
            Icon(Icons.Rounded.ChevronLeft, contentDescription = null, Modifier.size(18.dp))
            Text(previousLabel)
        }
        IconButton(enabled = !switchingFloor && onContents != null, onClick = { onContents?.invoke() }) {
            if (switchingFloor) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                Icon(Icons.AutoMirrored.Rounded.List, contentsDescription)
            }
        }
        TextButton(
            enabled = !switchingFloor && onNext != null,
            onClick = { onNext?.invoke() },
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        ) {
            Text(nextLabel)
            Icon(Icons.Rounded.ChevronRight, contentDescription = null, Modifier.size(18.dp))
        }
    }
}

@Composable
internal fun ReaderTextProgressSlider(
    scroll: ScrollState,
    modifier: Modifier = Modifier,
    onScrub: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    var scrubbing by remember(scroll) { mutableStateOf<Float?>(null) }
    var scrollJob by remember(scroll) { mutableStateOf<Job?>(null) }
    val percentage by remember(scroll) { derivedStateOf { (scroll.readerFraction * 100).roundToInt() } }
    val progress = scrubbing ?: (percentage / 100f)
    val description = stringResource(R.string.reader_scroll_progress, (progress * 100).roundToInt())
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Slider(
            value = progress,
            onValueChange = { value ->
                if (scrubbing == null) onScrub()
                scrubbing = value
                scrollJob?.cancel()
                scrollJob = scope.launch { scroll.scrollTo((value * scroll.maxValue).roundToInt()) }
            },
            onValueChangeFinished = { scrubbing = null },
            enabled = scroll.maxValue in 1 until Int.MAX_VALUE,
            modifier = Modifier.weight(1f).semantics { contentDescription = description },
        )
        Text(
            stringResource(R.string.reader_progress_percent, (progress * 100).roundToInt()),
            modifier = Modifier.padding(start = 12.dp),
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

@Composable
internal fun ReaderCompactStatus(floor: Int, scroll: ScrollState) {
    val percentage by remember(scroll) { derivedStateOf { (scroll.readerFraction * 100).roundToInt() } }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.85f),
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        shape = RoundedCornerShape(18.dp),
    ) {
        Text(
            stringResource(R.string.reader_text_compact_progress, floor, percentage),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
            style = MaterialTheme.typography.labelMedium,
        )
    }
}
