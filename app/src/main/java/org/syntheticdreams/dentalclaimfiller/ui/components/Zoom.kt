package org.syntheticdreams.dentalclaimfiller.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import org.syntheticdreams.dentalclaimfiller.extract.CropRect
import org.syntheticdreams.dentalclaimfiller.extract.ImageMath

/** Pinch and double-tap zoom for one image. */
@Stable
class ZoomState {
    var scale by mutableFloatStateOf(1f)
        private set
    var pan by mutableStateOf(Offset.Zero)
        private set
    internal var box by mutableStateOf(IntSize.Zero)

    val zoomed get() = scale > 1.001f

    fun reset() {
        scale = 1f
        pan = Offset.Zero
    }

    internal fun change(imageW: Int, imageH: Int, zoom: Float, move: Offset) {
        scale = (scale * zoom).coerceIn(1f, MAX_SCALE)
        val (maxX, maxY) = ImageMath.maxPan(box.width.toFloat(), box.height.toFloat(), imageW, imageH, scale)
        pan = Offset((pan.x + move.x).coerceIn(-maxX, maxX), (pan.y + move.y).coerceIn(-maxY, maxY))
    }

    internal fun toggle(imageW: Int, imageH: Int) {
        if (zoomed) reset() else change(imageW, imageH, DOUBLE_TAP_SCALE, Offset.Zero)
    }

    /** The part of the image in view, in image pixels, or null when all of it is. */
    fun visibleRect(imageW: Int, imageH: Int): CropRect? =
        ImageMath.visibleRect(box.width.toFloat(), box.height.toFloat(), imageW, imageH, scale, pan.x, pan.y)

    private companion object {
        const val MAX_SCALE = 6f
        const val DOUBLE_TAP_SCALE = 2.5f
    }
}

@Composable
fun rememberZoomState(key: Any? = null): ZoomState = remember(key) { ZoomState() }

/** An image fitted to its box that the user can pinch, drag and double-tap to zoom. */
@Composable
fun ZoomableImage(bitmap: Bitmap, state: ZoomState, contentDescription: String, modifier: Modifier = Modifier) {
    Box(
        modifier
            .clipToBounds()
            .onSizeChanged { state.box = it }
            .pointerInput(bitmap) {
                detectTapGestures(onDoubleTap = { state.toggle(bitmap.width, bitmap.height) })
            }
            .pointerInput(bitmap) {
                detectTransformGestures { _, move, zoom, _ -> state.change(bitmap.width, bitmap.height, zoom, move) }
            },
    ) {
        Image(
            bitmap.asImageBitmap(),
            contentDescription = contentDescription,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = state.scale
                    scaleY = state.scale
                    translationX = state.pan.x
                    translationY = state.pan.y
                },
        )
    }
}
