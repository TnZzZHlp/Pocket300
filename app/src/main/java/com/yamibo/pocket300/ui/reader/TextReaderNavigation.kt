package com.yamibo.pocket300.ui.reader

internal enum class TextReaderTapAction { SCROLL_UP, TOGGLE_CONTROLS, SCROLL_DOWN, NONE }

internal fun textReaderTapAction(
    x: Float,
    y: Float,
    width: Float,
    height: Float,
    tapNavigation: Boolean,
): TextReaderTapAction = when (imageReaderTapAction(x, y, width, height, ImageReaderMode.VERTICAL, tapNavigation)) {
    ImageReaderTapAction.PREVIOUS -> TextReaderTapAction.SCROLL_UP
    ImageReaderTapAction.NEXT -> TextReaderTapAction.SCROLL_DOWN
    ImageReaderTapAction.TOGGLE_CONTROLS -> TextReaderTapAction.TOGGLE_CONTROLS
    ImageReaderTapAction.NONE -> TextReaderTapAction.NONE
}
