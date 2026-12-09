package com.yamibo.pocket300.ui.reader

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.TransformableState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

internal const val MIN_READER_ZOOM = 1f
private const val DOUBLE_TAP_ZOOM = 2.5f
private const val MAX_READER_ZOOM = 5f

@Stable
internal class ReaderZoom {
    var scale by mutableFloatStateOf(MIN_READER_ZOOM)
        private set
    var offset by mutableStateOf(Offset.Zero)
        private set

    val isZoomed: Boolean get() = scale > MIN_READER_ZOOM

    fun transformFitScreen(viewport: IntSize, image: Size, centroid: Offset, zoom: Float, pan: Offset) {
        if (viewport.width == 0 || viewport.height == 0) return
        val nextScale = scaleAfterZoom(zoom)
        val center = Offset(viewport.width / 2f, viewport.height / 2f)
        val anchor = if (centroid.isSpecified) centroid else center
        val viewportSize = Size(viewport.width.toFloat(), viewport.height.toFloat())
        val fitted = if (image.isSpecified && image.width > 0f && image.height > 0f) {
            val fit = ContentScale.Fit.computeScaleFactor(image, viewportSize)
            Size(image.width * fit.scaleX, image.height * fit.scaleY)
        } else {
            viewportSize
        }
        val ratio = nextScale / scale
        offset = clampReaderZoomOffset(offset * ratio + pan + (anchor - center) * (1f - ratio), nextScale, viewportSize, fitted)
        scale = nextScale
    }

    /**
     * [contentWidth] is the width of the centered image column in px; it defaults to the whole
     * viewport and is narrower on wide windows, where the column is capped and centered.
     */
    fun transformFitWidth(
        listState: LazyListState,
        centroid: Offset,
        zoom: Float,
        pan: Offset,
        contentWidth: Float? = null,
    ) {
        val layout = listState.layoutInfo
        val viewport = layout.viewportSize
        val center = Offset(viewport.width / 2f, viewport.height / 2f)
        val anchor = if (centroid.isSpecified) centroid else center
        val nextScale = scaleAfterZoom(zoom)
        val ratio = nextScale / scale
        val viewportWidth = viewport.width.toFloat()
        val limit = fitWidthZoomPanLimit(viewportWidth, contentWidth ?: viewportWidth, nextScale)
        val x = (offset.x * ratio + pan.x + (anchor.x - center.x) * (1f - ratio)).coerceIn(-limit, limit)
        offset = Offset(x, 0f)
        scale = nextScale

        if (ratio == 1f) {
            if (pan.y != 0f) listState.dispatchRawDelta(-pan.y)
        } else {
            val item = layout.visibleItemsInfo.lastOrNull { it.offset <= anchor.y } ?: return
            val itemOffset = (anchor.y - item.offset) * ratio - anchor.y - pan.y
            if (itemOffset >= 0f) {
                listState.requestScrollToItem(item.index, itemOffset.roundToInt())
            } else {
                listState.dispatchRawDelta(itemOffset + item.offset)
            }
        }
    }

    private fun scaleAfterZoom(zoom: Float): Float =
        (scale * zoom).coerceIn(MIN_READER_ZOOM, MAX_READER_ZOOM)
            .let { if (it < MIN_READER_ZOOM + 0.0001f) MIN_READER_ZOOM else it }
}

/** Max horizontal pan (each way) of a fit-width column of [contentWidth] scaled about its center. */
internal fun fitWidthZoomPanLimit(viewportWidth: Float, contentWidth: Float, scale: Float): Float =
    ((contentWidth * scale - viewportWidth) / 2f).coerceAtLeast(0f)

internal fun clampReaderZoomOffset(offset: Offset, scale: Float, viewport: Size, image: Size): Offset {
    val horizontal = ((image.width * scale - viewport.width) / 2f).coerceAtLeast(0f)
    val vertical = ((image.height * scale - viewport.height) / 2f).coerceAtLeast(0f)
    return Offset(offset.x.coerceIn(-horizontal, horizontal), offset.y.coerceIn(-vertical, vertical))
}

@Composable
internal fun Modifier.readerZoomGestures(
    zoom: ReaderZoom,
    imageMode: ImageReaderMode,
    tapNavigation: Boolean,
    onTapAction: (ImageReaderTapAction) -> Unit,
    fitWidth: Boolean = false,
    onTransform: (Offset, Float, Offset) -> Unit,
): Modifier {
    val scope = rememberCoroutineScope()
    val tapAction by rememberUpdatedState(onTapAction)
    val transformable = rememberTransformableState { centroid, scaleChange, panChange, _ ->
        onTransform(centroid, scaleChange, panChange)
    }
    return this.pointerInput(zoom, imageMode, tapNavigation, transformable) {
            detectTapGestures(
                onDoubleTap = { tap -> scope.launch { transformable.animateDoubleTap(zoom, tap) } },
                onTap = { tap ->
                    tapAction(imageReaderTapAction(tap.x, tap.y, size.width.toFloat(), size.height.toFloat(), imageMode, tapNavigation))
                },
            )
        }
        .transformable(
            state = transformable,
            lockRotationOnZoomPan = true,
            canPan = { zoom.isZoomed && (!fitWidth || abs(it.x) > abs(it.y)) },
        )
}

private suspend fun TransformableState.animateDoubleTap(zoom: ReaderZoom, tap: Offset) = transform {
    val target = if (zoom.isZoomed) MIN_READER_ZOOM else DOUBLE_TAP_ZOOM
    animate(initialValue = zoom.scale, targetValue = target, animationSpec = tween(240)) { value, _ ->
        transformByWithCentroid(centroid = tap, zoomChange = value / zoom.scale)
    }
}

internal fun Modifier.fitWidthReaderZoom(zoom: ReaderZoom, minHeight: Int = 0): Modifier =
    layout { measurable, constraints ->
        val image = measurable.measure(constraints)
        val zoomedHeight = (image.height * zoom.scale).roundToInt()
        val contentHeight = maxOf(zoomedHeight, minHeight)
        layout(image.width, contentHeight) {
            image.placeWithLayer(0, (contentHeight - zoomedHeight) / 2) {
                scaleX = zoom.scale
                scaleY = zoom.scale
                translationX = zoom.offset.x
                transformOrigin = TransformOrigin(0.5f, 0f)
            }
        }
    }
