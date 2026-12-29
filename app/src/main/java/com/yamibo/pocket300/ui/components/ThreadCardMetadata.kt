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
import java.util.concurrent.ConcurrentHashMap

private val metadataPolicies = ConcurrentHashMap<Long, MeasurePolicy>()

@Composable
internal fun ThreadCardMetadata(
    modifier: Modifier,
    horizontalSpacing: Dp,
    verticalSpacing: Dp,
    content: @Composable () -> Unit,
) {
    val measurePolicy = remember(horizontalSpacing, verticalSpacing) {
        val key = (horizontalSpacing.value.toRawBits().toLong() shl 32) or
            (verticalSpacing.value.toRawBits().toLong() and 0xffffffffL)
        metadataPolicies.getOrPut(key) { metadataMeasurePolicy(horizontalSpacing, verticalSpacing) }
    }
    Layout(content = content, modifier = modifier, measurePolicy = measurePolicy)
}

private fun metadataMeasurePolicy(horizontalSpacing: Dp, verticalSpacing: Dp) =
    MeasurePolicy { measurables, constraints ->
        if (measurables.isEmpty()) {
            return@MeasurePolicy layout(constraints.minWidth, constraints.minHeight) {}
        }
        val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)
        if (measurables.size == 1) {
            val child = measurables[0].measure(childConstraints)
            return@MeasurePolicy layout(
                constraints.constrainWidth(child.width),
                constraints.constrainHeight(child.height),
            ) {
                child.placeRelative(0, 0)
            }
        }
        val horizontalGap = horizontalSpacing.roundToPx()
        if (measurables.size == 2) {
            val first = measurables[0].measure(childConstraints)
            val second = measurables[1].measure(childConstraints)
            val secondX = first.width + horizontalGap
            val rowWidth = secondX + second.width
            if (rowWidth <= constraints.maxWidth) {
                val height = maxOf(first.height, second.height)
                return@MeasurePolicy layout(
                    constraints.constrainWidth(rowWidth),
                    constraints.constrainHeight(height),
                ) {
                    first.placeRelative(0, Alignment.CenterVertically.align(first.height, height))
                    second.placeRelative(secondX, Alignment.CenterVertically.align(second.height, height))
                }
            }
            val secondY = first.height + verticalSpacing.roundToPx()
            return@MeasurePolicy layout(
                constraints.constrainWidth(maxOf(first.width, second.width)),
                constraints.constrainHeight(secondY + second.height),
            ) {
                first.placeRelative(0, 0)
                second.placeRelative(0, secondY)
            }
        }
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
