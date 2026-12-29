package com.yamibo.pocket300.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import com.yamibo.pocket300.ui.icons.CheckCircleOutline
import com.yamibo.pocket300.ui.icons.HowToVote
import com.yamibo.pocket300.ui.icons.Poll
import com.yamibo.pocket300.ui.icons.Schedule
import com.yamibo.pocket300.ui.icons.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.yamibo.pocket300.R
import com.yamibo.pocket300.api.YamiboPollOption
import com.yamibo.pocket300.api.YamiboThreadPoll
import com.yamibo.pocket300.ui.plainText
import com.yamibo.pocket300.ui.theme.PocketMotion
import com.yamibo.pocket300.ui.theme.PocketSpacing
import com.yamibo.pocket300.ui.theme.ThreadTypography
import com.yamibo.pocket300.ui.theme.pocketCardBorder
import com.yamibo.pocket300.ui.theme.pocketCardColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.ceil

private val pollSameYearDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("MM-dd HH:mm")
private val pollFullDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
private val pollChoiceLabelShape = RoundedCornerShape(6.dp)
private val pollOptionProgressAnimation = PocketMotion.enterTween<Float>(PocketMotion.DurationDataReveal)

@Composable
internal fun PollCard(
    poll: YamiboThreadPoll,
    submitting: Boolean,
    typography: ThreadTypography,
    onVote: (Set<Int>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val optionIds = remember(poll.options) { poll.options.map { it.id } }
    val selectedOptionIdsState = remember(poll.canVote, optionIds) { mutableStateOf(emptySet<Int>()) }
    val selectedOptionIds by selectedOptionIdsState
    val multiple = poll.multiple
    val maxChoices = poll.maxChoices
    val onToggle: (Int) -> Unit = remember(selectedOptionIdsState, multiple, maxChoices) {
        { optionId ->
            selectedOptionIdsState.value = togglePollOption(
                selectedOptionIds = selectedOptionIdsState.value,
                optionId = optionId,
                multiple = multiple,
                maxChoices = maxChoices,
            )
        }
    }
    val showResults = shouldShowPollResults(poll.resultsHiddenUntilVote)
    val leadingOptionIds = remember(poll.options) { pollLeadingOptionIds(poll.options) }
    val nowMillis = remember(poll.expiresAt, poll.canVote, poll.voterCount) { System.currentTimeMillis() }
    val expired = isPollExpired(poll.expiresAt, nowMillis)
    val expirationLabel = poll.expiresAt?.let { expiresAt ->
        if (expired) {
            stringResource(R.string.thread_poll_expired)
        } else {
            val zoneId = remember { ZoneId.systemDefault() }
            val formattedExpiration = remember(expiresAt, nowMillis, zoneId) {
                formatPollExpirationTime(expiresAt, nowMillis, zoneId)
            }
            stringResource(R.string.thread_poll_expires_at, formattedExpiration)
        }
    }

    Card(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        colors = pocketCardColors(),
        border = pocketCardBorder(),
    ) {
        Column(
            modifier = Modifier.padding(PocketSpacing.card),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PollHeader(
                poll = poll,
                selectedCount = selectedOptionIds.size,
                expirationLabel = expirationLabel,
                expired = expired,
                typography = typography,
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                poll.options.forEach { option ->
                    val selected = option.id in selectedOptionIds
                    val optionEnabled = poll.canVote && !submitting &&
                        (selected || !multiple || selectedOptionIds.size < maxChoices)
                    val isLeading = showResults && option.id in leadingOptionIds

                    PollOptionRow(
                        option = option,
                        canVote = poll.canVote,
                        multiple = multiple,
                        selected = selected,
                        enabled = optionEnabled,
                        dimmed = poll.canVote && !optionEnabled && !submitting,
                        showResults = showResults,
                        isLeading = isLeading,
                        typography = typography,
                        onToggle = onToggle,
                    )
                }
            }

            if (!showResults) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VisibilityOff,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = stringResource(
                                if (poll.canVote) R.string.thread_poll_results_after_vote
                                else R.string.thread_poll_results_unavailable,
                            ),
                            style = typography.supporting,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (poll.canVote) {
                val buttonLabel = when {
                    submitting -> stringResource(R.string.thread_poll_submitting)
                    multiple && selectedOptionIds.isNotEmpty() -> stringResource(
                        R.string.thread_poll_submit_count,
                        selectedOptionIds.size,
                        maxChoices,
                    )
                    else -> stringResource(R.string.thread_poll_submit)
                }
                Button(
                    onClick = { onVote(selectedOptionIds) },
                    enabled = selectedOptionIds.isNotEmpty() && !submitting,
                    shape = MaterialTheme.shapes.medium,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (submitting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.HowToVote,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(text = buttonLabel, style = typography.action)
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = if (expired) {
                            Icons.Rounded.Schedule
                        } else {
                            Icons.Rounded.CheckCircleOutline
                        },
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(
                            if (expired) R.string.thread_poll_closed_unavailable
                            else R.string.thread_poll_unavailable,
                        ),
                        style = typography.supporting,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun PollHeader(
    poll: YamiboThreadPoll,
    selectedCount: Int,
    expirationLabel: String?,
    expired: Boolean,
    typography: ThreadTypography,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = CircleShape,
            modifier = Modifier.size(34.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Poll,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.thread_poll_title),
                    style = typography.heading,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = pollChoiceLabelShape,
                ) {
                    Text(
                        text = if (poll.multiple) {
                            stringResource(R.string.thread_poll_multiple_choice, poll.maxChoices)
                        } else {
                            stringResource(R.string.thread_poll_single_choice)
                        },
                        style = typography.label,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
            }

            val votersText = stringResource(R.string.thread_poll_voters, poll.voterCount)
            val metaText = if (expirationLabel != null) {
                "$votersText · $expirationLabel"
            } else {
                votersText
            }
            Text(
                text = metaText,
                style = typography.supporting,
                color = if (expired) {
                    MaterialTheme.colorScheme.tertiary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }

        if (poll.canVote && poll.multiple && selectedCount > 0) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = CircleShape,
            ) {
                Text(
                    text = stringResource(R.string.thread_poll_selected_count, selectedCount, poll.maxChoices),
                    style = typography.label,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun PollOptionRow(
    option: YamiboPollOption,
    canVote: Boolean,
    multiple: Boolean,
    selected: Boolean,
    enabled: Boolean,
    dimmed: Boolean,
    showResults: Boolean,
    isLeading: Boolean,
    typography: ThreadTypography,
    onToggle: (Int) -> Unit,
) {
    val targetFraction = if (showResults) {
        (option.percentage / 100.0).toFloat().coerceIn(0f, 1f)
    } else {
        0f
    }
    val animatedFractionState = animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = pollOptionProgressAnimation,
        label = "pollOptionProgress",
    )

    val colorScheme = MaterialTheme.colorScheme
    val borderColorState = animateColorAsState(
        targetValue = when {
            selected -> colorScheme.primary
            isLeading && !canVote -> colorScheme.primary.copy(alpha = 0.45f)
            else -> colorScheme.outlineVariant.copy(alpha = 0.8f)
        },
        label = "pollOptionBorder",
    )
    val containerColorState = animateColorAsState(
        targetValue = if (selected) {
            colorScheme.primaryContainer.copy(alpha = 0.28f)
        } else {
            colorScheme.surfaceContainerLowest
        },
        label = "pollOptionContainer",
    )
    val progressFillColor = when {
        selected || isLeading -> colorScheme.primary.copy(alpha = 0.14f)
        else -> colorScheme.surfaceContainerHighest.copy(alpha = 0.7f)
    }
    val progressAccentColor = when {
        selected || isLeading -> colorScheme.primary
        else -> colorScheme.secondary.copy(alpha = 0.45f)
    }

    val optionShape = MaterialTheme.shapes.medium
    val borderStroke = rememberPollStroke(if (selected) 1.5.dp else 1.dp)
    val interactionModifier = when {
        !canVote -> Modifier
        multiple -> Modifier.toggleable(
            value = selected,
            enabled = enabled,
            role = Role.Checkbox,
            onValueChange = { onToggle(option.id) },
        )
        else -> Modifier.selectable(
            selected = selected,
            enabled = enabled,
            role = Role.RadioButton,
            onClick = { onToggle(option.id) },
        )
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .graphicsLayer {
                alpha = if (dimmed) 0.55f else 1f
                shape = optionShape
                clip = true
            }
            .then(interactionModifier)
            .drawBehind {
                drawRect(containerColorState.value)
                if (showResults) {
                    val width = size.width * animatedFractionState.value
                    val left = if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f
                    drawRect(
                        color = progressFillColor,
                        topLeft = Offset(left, 0f),
                        size = Size(width, size.height),
                    )
                    val accentHeight = 3.dp.roundToPx().toFloat()
                    drawRect(
                        color = progressAccentColor,
                        topLeft = Offset(left, size.height - accentHeight),
                        size = Size(width, accentHeight),
                    )
                }
                drawPollBorder(borderColorState.value, borderStroke, optionShape.topStart.toPx(size, this))
            }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (canVote) {
            PollSelectionIndicator(
                multiple = multiple,
                selected = selected,
                enabled = enabled,
            )
        }

        val emphasized = selected || isLeading
        Text(
            text = remember(option.text) { plainText(option.text) },
            style = remember(typography.byline, emphasized) {
                typography.byline.copy(fontWeight = if (emphasized) FontWeight.SemiBold else FontWeight.Normal)
            },
            color = colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )

        if (showResults) {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = stringResource(R.string.thread_poll_percentage, option.percentage),
                    style = remember(typography.action, isLeading) {
                        typography.action.copy(
                            fontWeight = if (isLeading) FontWeight.Bold else FontWeight.SemiBold,
                            fontFeatureSettings = "tnum",
                        )
                    },
                    color = if (isLeading) colorScheme.primary else colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.thread_poll_vote_count, option.voteCount),
                    style = remember(typography.supporting) {
                        typography.supporting.copy(fontFeatureSettings = "tnum")
                    },
                    color = colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun rememberPollStroke(width: Dp): Stroke {
    val density = LocalDensity.current
    return remember(width, density) {
        Stroke(ceil(with(density) { width.toPx() }))
    }
}

private fun DrawScope.drawPollBorder(color: Color, stroke: Stroke, radius: Float) {
    val inset = stroke.width / 2f
    drawRoundRect(
        color = color,
        topLeft = Offset(inset, inset),
        size = Size(size.width - stroke.width, size.height - stroke.width),
        cornerRadius = CornerRadius((radius - inset).coerceAtLeast(0f)),
        style = stroke,
    )
}

@Composable
private fun PollSelectionIndicator(
    multiple: Boolean,
    selected: Boolean,
    enabled: Boolean,
) {
    val colorScheme = MaterialTheme.colorScheme
    val borderStroke = rememberPollStroke(1.5.dp)
    val strokeColorState = animateColorAsState(
        targetValue = when {
            selected -> colorScheme.primary
            enabled -> colorScheme.outline
            else -> colorScheme.outlineVariant
        },
        animationSpec = PocketMotion.enterTween(PocketMotion.DurationFast),
        label = "pollIndicatorStroke",
    )
    val fillColorState = animateColorAsState(
        targetValue = if (selected && multiple) colorScheme.primary else Color.Transparent,
        animationSpec = PocketMotion.enterTween(PocketMotion.DurationFast),
        label = "pollIndicatorFill",
    )
    val markProgress = animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = PocketMotion.enterTween(PocketMotion.DurationFast),
        label = "pollIndicatorMark",
    )

    Box(
        modifier = Modifier
            .size(20.dp)
            .drawBehind {
                val radius = if (multiple) 5.dp.toPx() else size.minDimension / 2f
                drawRoundRect(fillColorState.value, cornerRadius = CornerRadius(radius))
                drawPollBorder(strokeColorState.value, borderStroke, radius)
            },
        contentAlignment = Alignment.Center,
    ) {
        val markModifier = Modifier.graphicsLayer {
            val p = markProgress.value
            alpha = p
            val scale = 0.9f + 0.1f * p
            scaleX = scale
            scaleY = scale
        }
        if (multiple) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                modifier = Modifier.size(14.dp).then(markModifier),
                tint = colorScheme.onPrimary,
            )
        } else {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .then(markModifier)
                    .background(colorScheme.primary, CircleShape),
            )
        }
    }
}

internal fun shouldShowPollResults(resultsHiddenUntilVote: Boolean): Boolean =
    !resultsHiddenUntilVote

internal fun togglePollOption(
    selectedOptionIds: Set<Int>,
    optionId: Int,
    multiple: Boolean,
    maxChoices: Int,
): Set<Int> = when {
    !multiple -> setOf(optionId)
    optionId in selectedOptionIds -> selectedOptionIds - optionId
    selectedOptionIds.size < maxChoices -> selectedOptionIds + optionId
    else -> selectedOptionIds
}

internal fun pollLeadingOptionIds(options: List<YamiboPollOption>): Set<Int> {
    val maxVotes = options.maxOfOrNull { it.voteCount } ?: 0
    if (maxVotes <= 0) return emptySet()
    return options.filter { it.voteCount == maxVotes }.mapTo(mutableSetOf()) { it.id }
}

internal fun isPollExpired(
    expiresAtMillis: Long?,
    nowMillis: Long,
): Boolean = expiresAtMillis != null && expiresAtMillis <= nowMillis

internal fun formatPollExpirationTime(
    expiresAtMillis: Long,
    nowMillis: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
): String {
    val expiresAt = Instant.ofEpochMilli(expiresAtMillis).atZone(zoneId)
    val now = Instant.ofEpochMilli(nowMillis).atZone(zoneId)
    val formatter = if (expiresAt.year == now.year) {
        pollSameYearDateFormatter
    } else {
        pollFullDateFormatter
    }
    return expiresAt.format(formatter)
}
