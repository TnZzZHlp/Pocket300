package com.yamibo.pocket300.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth

@Composable
internal fun ThreadCardMetadata(
    modifier: Modifier,
    horizontalSpacing: Dp,
    verticalSpacing: Dp,
    content: @Composable () -> Unit,
) {
    val measurePolicy = remember(horizontalSpacing, verticalSpacing) {
        MeasurePolicy { measurables, constraints ->
            val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)
            val horizontalGap = horizontalSpacing.roundToPx()
            val verticalGap = verticalSpacing.roundToPx()
            val children = measurables.map { it.measure(childConstraints) }
            val offsetsX = IntArray(children.size)
            val offsetsY = IntArray(children.size)
            var width = 0
            var rowStart = 0
            var top = 0
            while (rowStart < children.size) {
                var rowEnd = rowStart
                var rowWidth = 0
                var rowHeight = 0
                while (rowEnd < children.size) {
                    val child = children[rowEnd]
                    val x = if (rowEnd == rowStart) 0 else rowWidth + horizontalGap
                    if (rowEnd > rowStart && x + child.width > constraints.maxWidth) break
                    offsetsX[rowEnd++] = x
                    rowWidth = x + child.width
                    rowHeight = maxOf(rowHeight, child.height)
                }
                for (index in rowStart until rowEnd) {
                    offsetsY[index] = top + Alignment.CenterVertically.align(children[index].height, rowHeight)
                }
                width = maxOf(width, rowWidth)
                top += rowHeight
                if (rowEnd < children.size) top += verticalGap
                rowStart = rowEnd
            }

            layout(constraints.constrainWidth(width), constraints.constrainHeight(top)) {
                children.forEachIndexed { index, child ->
                    child.placeRelative(offsetsX[index], offsetsY[index])
                }
            }
        }
    }
    Layout(content = content, modifier = modifier, measurePolicy = measurePolicy)
}
