package com.yamibo.pocket300.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp

private const val FIRST_POST_TOP = 158
private const val SECOND_POST_TOP = 328

@Composable
internal fun ThreadLoadingSkeleton(animate: Boolean = true) {
    ListLoadingCanvas(
        animate = animate,
        drawDividers = { divider ->
            postDivider(divider, FIRST_POST_TOP)
            postDivider(divider, SECOND_POST_TOP)
        },
    ) { placeholder ->
        bar(placeholder, y = 28, fraction = 0.86f, height = 20)
        bar(placeholder, y = 58, fraction = 0.52f, height = 20)
        drawCircle(placeholder, radius = 16.dp.toPx(), center = Offset(16.dp.toPx(), 110.dp.toPx()))
        bar(placeholder, y = 99, fraction = 0.28f, x = 40)
        bar(placeholder, y = 117, fraction = 0.46f, x = 40)
        post(placeholder, top = FIRST_POST_TOP, lastLineWidth = 0.64f)
        post(placeholder, top = SECOND_POST_TOP, lastLineWidth = 0.48f)
    }
}

private fun DrawScope.postDivider(color: Color, top: Int) {
    val y = top.dp.toPx()
    drawLine(color, Offset(0f, y), Offset(size.width, y))
}

private fun DrawScope.post(placeholder: Color, top: Int, lastLineWidth: Float) {
    if (top.dp.toPx() > size.height) return
    drawCircle(
        placeholder,
        radius = 18.dp.toPx(),
        center = Offset(18.dp.toPx(), (top + 37).dp.toPx()),
    )
    bar(placeholder, y = top + 25, fraction = 0.26f, x = 46)
    bar(placeholder, y = top + 43, fraction = 0.37f, x = 46)
    bar(placeholder, y = top + 76, fraction = 0.98f, height = 12)
    bar(placeholder, y = top + 101, fraction = 0.91f, height = 12)
    bar(placeholder, y = top + 126, fraction = lastLineWidth, height = 12)
}

private fun DrawScope.bar(color: Color, y: Int, fraction: Float, height: Int = 10, x: Int = 0) {
    val start = x.dp.toPx().coerceAtMost(size.width)
    drawRoundRect(
        color = color,
        topLeft = Offset(start, y.dp.toPx()),
        size = Size((size.width - start) * fraction, height.dp.toPx()),
        cornerRadius = CornerRadius(4.dp.toPx()),
    )
}
