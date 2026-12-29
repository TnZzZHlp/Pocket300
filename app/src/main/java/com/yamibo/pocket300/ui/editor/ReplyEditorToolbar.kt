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
import com.yamibo.pocket300.ui.icons.FormatAlignLeft
import com.yamibo.pocket300.ui.icons.FormatAlignRight
import com.yamibo.pocket300.ui.icons.FormatListBulleted
import com.yamibo.pocket300.ui.icons.Redo
import com.yamibo.pocket300.ui.icons.Undo
import com.yamibo.pocket300.ui.icons.AddPhotoAlternate
import com.yamibo.pocket300.ui.icons.FormatAlignCenter
import com.yamibo.pocket300.ui.icons.FormatBold
import com.yamibo.pocket300.ui.icons.FormatColorText
import com.yamibo.pocket300.ui.icons.FormatItalic
import com.yamibo.pocket300.ui.icons.FormatListNumbered
import com.yamibo.pocket300.ui.icons.FormatQuote
import com.yamibo.pocket300.ui.icons.FormatSize
import com.yamibo.pocket300.ui.icons.FormatStrikethrough
import com.yamibo.pocket300.ui.icons.FormatUnderlined
import com.yamibo.pocket300.ui.icons.InsertEmoticon
import com.yamibo.pocket300.ui.icons.Link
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
    val currentSize = format.size
    val alignment = alignChoices.firstOrNull { it.value == format.align } ?: alignChoices.first()
    val list = listChoices.firstOrNull { it.value == format.list }
    val icons = Icons.Rounded
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        EditorToggle(icons.FormatBold, R.string.reply_editor_bold, format.bold, enabled) { page.command("bold") }
        EditorToggle(icons.FormatItalic, R.string.reply_editor_italic, format.italic, enabled) { page.command("italic") }
        EditorToggle(icons.FormatUnderlined, R.string.reply_editor_underline, format.underline, enabled) { page.command("underline") }
        EditorToggle(icons.FormatStrikethrough, R.string.reply_editor_strike, format.strike, enabled) { page.command("strikeThrough") }
        EditorMenu(icons.FormatColorText, R.string.reply_editor_color, enabled) { close ->
            colorChoices.forEach { choice ->
                DropdownMenuItem(
                    text = { Text(stringResource(choice.label)) },
                    leadingIcon = {
                        Box(
                            Modifier.size(20.dp)
                                .background(choice.color, CircleShape)
                                .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                        )
                    },
                    trailingIcon = { if (color == choice.hex) ActiveChoice() },
                    onClick = { close(); page.command("foreColor", choice.hex) },
                )
            }
        }
        EditorMenu(icons.FormatSize, R.string.reply_editor_size, enabled) { close ->
            (1..7).forEach { size ->
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.reply_editor_size_choice, size)) },
                    trailingIcon = { if (size == currentSize) ActiveChoice() },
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
        if (expanded && enabled) {
            DropdownMenu(expanded = true, onDismissRequest = { expanded = false }) {
                content { expanded = false }
            }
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

private data class ColorChoice(val hex: String, val color: Color, @param:StringRes val label: Int)

private val colorChoices = listOf(
    ColorChoice("#222222", Color(0xFF222222), R.string.reply_editor_color_black),
    ColorChoice("#ffffff", Color(0xFFFFFFFF), R.string.reply_editor_color_white),
    ColorChoice("#c62828", Color(0xFFC62828), R.string.reply_editor_color_red),
    ColorChoice("#c25e00", Color(0xFFC25E00), R.string.reply_editor_color_orange),
    ColorChoice("#237946", Color(0xFF237946), R.string.reply_editor_color_green),
    ColorChoice("#2463bd", Color(0xFF2463BD), R.string.reply_editor_color_blue),
    ColorChoice("#7a3eb1", Color(0xFF7A3EB1), R.string.reply_editor_color_purple),
    ColorChoice("#b72567", Color(0xFFB72567), R.string.reply_editor_color_pink),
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
