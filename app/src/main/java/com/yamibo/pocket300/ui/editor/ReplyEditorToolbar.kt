package com.yamibo.pocket300.ui.editor

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatAlignLeft
import androidx.compose.material.icons.automirrored.rounded.FormatAlignRight
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.FormatAlignCenter
import androidx.compose.material.icons.rounded.FormatBold
import androidx.compose.material.icons.rounded.FormatColorText
import androidx.compose.material.icons.rounded.FormatItalic
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.FormatStrikethrough
import androidx.compose.material.icons.rounded.FormatUnderlined
import androidx.compose.material.icons.rounded.InsertEmoticon
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.yamibo.pocket300.R

@Composable
internal fun ReplyEditorToolbar(
    page: ReplyEditorPage,
    enabled: Boolean,
    smileysOpen: Boolean,
    onSmileys: () -> Unit,
    onLink: () -> Unit,
    onImage: () -> Unit,
) {
    val format = page.format
    val color = normalizedColor(format.color)
    val alignment = alignChoices.firstOrNull { it.value == format.align } ?: alignChoices.first()
    val list = listChoices.firstOrNull { it.value == format.list }
    val icons = Icons.Rounded
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        EditorToggle(icons.FormatBold, R.string.reply_editor_bold, format.bold, enabled) { page.command("bold") }
        EditorToggle(icons.FormatItalic, R.string.reply_editor_italic, format.italic, enabled) { page.command("italic") }
        EditorToggle(icons.FormatUnderlined, R.string.reply_editor_underline, format.underline, enabled) { page.command("underline") }
        EditorToggle(icons.FormatStrikethrough, R.string.reply_editor_strike, format.strike, enabled) { page.command("strikeThrough") }
        EditorMenu(icons.FormatColorText, R.string.reply_editor_color, enabled) { close ->
            colorChoices.forEach { (hex, label) ->
                DropdownMenuItem(
                    text = { Text(stringResource(label)) },
                    leadingIcon = {
                        Box(
                            Modifier.size(20.dp)
                                .background(Color(0xff000000 or hex.drop(1).toLong(16)), CircleShape)
                                .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                        )
                    },
                    trailingIcon = { if (color == hex) ActiveChoice() },
                    onClick = { close(); page.command("foreColor", hex) },
                )
            }
        }
        EditorMenu(icons.FormatSize, R.string.reply_editor_size, enabled) { close ->
            (1..7).forEach { size ->
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.reply_editor_size_choice, size)) },
                    trailingIcon = { if (size == format.size) ActiveChoice() },
                    onClick = { close(); page.command("fontSize", size.toString()) },
                )
            }
        }
        EditorMenu(alignment.icon, R.string.reply_editor_align, enabled) { close ->
            CommandChoices(alignChoices, alignment, close) { page.command(it) }
        }
        EditorMenu(list?.icon ?: listChoices.first().icon, R.string.reply_editor_list, enabled) { close ->
            CommandChoices(listChoices, list, close) { page.command(it) }
        }
        EditorToggle(icons.FormatQuote, R.string.reply_editor_quote, format.quote, enabled) { page.command("quote") }
        EditorButton(icons.Link, R.string.reply_editor_link, enabled, onLink)
        EditorToggle(icons.InsertEmoticon, R.string.reply_editor_smileys, smileysOpen, enabled, onSmileys)
        EditorButton(icons.AddPhotoAlternate, R.string.reply_editor_image, enabled, onImage)
        EditorButton(Icons.AutoMirrored.Rounded.Undo, R.string.reply_editor_undo, enabled) { page.command("undo") }
        EditorButton(Icons.AutoMirrored.Rounded.Redo, R.string.reply_editor_redo, enabled) { page.command("redo") }
    }
}

@Composable
private fun EditorButton(icon: ImageVector, @StringRes label: Int, enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled) { Icon(icon, stringResource(label)) }
}

@Composable
private fun EditorToggle(icon: ImageVector, @StringRes label: Int, checked: Boolean, enabled: Boolean, onClick: () -> Unit) {
    IconToggleButton(
        checked = checked,
        onCheckedChange = { onClick() },
        enabled = enabled,
        colors = IconButtonDefaults.iconToggleButtonColors(
            checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
    ) { Icon(icon, stringResource(label)) }
}

@Composable
private fun EditorMenu(
    icon: ImageVector,
    @StringRes label: Int,
    enabled: Boolean,
    content: @Composable (() -> Unit) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        EditorButton(icon, label, enabled) { expanded = true }
        DropdownMenu(expanded = expanded && enabled, onDismissRequest = { expanded = false }) {
            content { expanded = false }
        }
    }
}

private data class FormatChoice(val value: String, val command: String, val icon: ImageVector, @param:StringRes val label: Int)

@Composable
private fun CommandChoices(choices: List<FormatChoice>, current: FormatChoice?, close: () -> Unit, command: (String) -> Unit) {
    choices.forEach { choice ->
        DropdownMenuItem(
            text = { Text(stringResource(choice.label)) },
            leadingIcon = { Icon(choice.icon, null) },
            trailingIcon = { if (current == choice) ActiveChoice() },
            onClick = { close(); command(choice.command) },
        )
    }
}

@Composable
private fun ActiveChoice() {
    Box(Modifier.size(8.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
}

private val colorChoices = listOf(
    "#222222" to R.string.reply_editor_color_black,
    "#ffffff" to R.string.reply_editor_color_white,
    "#c62828" to R.string.reply_editor_color_red,
    "#c25e00" to R.string.reply_editor_color_orange,
    "#237946" to R.string.reply_editor_color_green,
    "#2463bd" to R.string.reply_editor_color_blue,
    "#7a3eb1" to R.string.reply_editor_color_purple,
    "#b72567" to R.string.reply_editor_color_pink,
)

private val alignChoices = listOf(
    FormatChoice("left", "justifyLeft", Icons.AutoMirrored.Rounded.FormatAlignLeft, R.string.reply_editor_align_left),
    FormatChoice("center", "justifyCenter", Icons.Rounded.FormatAlignCenter, R.string.reply_editor_align_center),
    FormatChoice("right", "justifyRight", Icons.AutoMirrored.Rounded.FormatAlignRight, R.string.reply_editor_align_right),
)

private val listChoices = listOf(
    FormatChoice("unordered", "insertUnorderedList", Icons.AutoMirrored.Rounded.FormatListBulleted, R.string.reply_editor_list_unordered),
    FormatChoice("ordered", "insertOrderedList", Icons.Rounded.FormatListNumbered, R.string.reply_editor_list_ordered),
)
