// The framework ExifInterface is used on purpose: its old bugs were fixed by API 25 and
// minSdk is 26, so the AndroidX copy would only add a dependency.
@file:Suppress("ExifInterface")

package org.syntheticdreams.dentalclaimfiller.extract

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Turns a receipt photo into the Bitmap sent to the model: upright per the camera's EXIF
 * tag plus any quarter turns the user adds, then scaled so the long edge is about 1,600 px
 * (HANDOFF section 6). Cropping to the paper is not done yet.
 */
object ImagePrep {
    const val LONG_EDGE_PX = 1_600

    suspend fun load(context: Context, uri: Uri, extraQuarterTurns: Int = 0): Bitmap = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val exifDegrees = resolver.openInputStream(uri)?.use { input ->
            ImageMath.exifRotationDegrees(
                ExifInterface(input).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL),
            )
        } ?: 0

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Not an image" }

        val options = BitmapFactory.Options().apply {
            inSampleSize = ImageMath.sampleSizeFor(bounds.outWidth, bounds.outHeight, LONG_EDGE_PX)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: error("Could not decode image")

        val degrees = (exifDegrees + 90 * extraQuarterTurns).mod(360)
        val (width, height) = ImageMath.scaledSize(decoded.width, decoded.height, LONG_EDGE_PX)
        val matrix = Matrix().apply {
            postScale(width.toFloat() / decoded.width, height.toFloat() / decoded.height)
            postRotate(degrees.toFloat())
        }
        val result = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        if (result !== decoded) decoded.recycle()
        result
    }

    /** The prepared photo as JPEG, for sealed storage until the PDF is made. */
    fun toJpeg(bitmap: Bitmap): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
        return out.toByteArray()
    }

    /**
     * Turns a stored JPEG by [quarterTurns] quarter turns clockwise (negative: counterclockwise),
     * then keeps only [crop] (in the turned image's pixels), if given.
     */
    suspend fun rotateJpeg(jpeg: ByteArray, quarterTurns: Int = 1, crop: CropRect? = null): ByteArray = withContext(Dispatchers.Default) {
        if (quarterTurns.mod(4) == 0 && crop == null) return@withContext jpeg
        val bitmap = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size) ?: error("Could not decode image")
        val turned = turn(bitmap, quarterTurns)
        if (turned !== bitmap) bitmap.recycle()
        val kept = crop?.clampedTo(turned.width, turned.height)?.takeIf { it.width > 0 && it.height > 0 }
            ?.let { Bitmap.createBitmap(turned, it.left, it.top, it.width, it.height) }
            ?: turned
        if (kept !== turned) turned.recycle()
        toJpeg(kept).also { kept.recycle() }
    }

    /** A turned copy of [bitmap] (or [bitmap] itself for a whole turn). Does not recycle it. */
    fun turn(bitmap: Bitmap, quarterTurns: Int): Bitmap {
        val degrees = 90 * quarterTurns.mod(4)
        if (degrees == 0) return bitmap
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(degrees.toFloat()) }, true)
    }

    private const val JPEG_QUALITY = 90
}

/** Size math for [ImagePrep], kept free of Android types so it is unit tested. */
/** A rectangle in image pixels; right and bottom are exclusive. */
data class CropRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top
    fun clampedTo(w: Int, h: Int) = CropRect(left.coerceIn(0, w), top.coerceIn(0, h), right.coerceIn(0, w), bottom.coerceIn(0, h))
}

object ImageMath {
    /**
     * The part of an image the user sees after zooming. The image is fitted (ContentScale.Fit)
     * and centered in a [boxW] by [boxH] view, then scaled by [scale] around the view's center
     * and moved by [panX], [panY]. Returns null when the whole image is in view.
     */
    fun visibleRect(boxW: Float, boxH: Float, imageW: Int, imageH: Int, scale: Float, panX: Float, panY: Float): CropRect? {
        if (scale <= 1.001f || boxW <= 0f || boxH <= 0f || imageW <= 0 || imageH <= 0) return null
        val fit = minOf(boxW / imageW, boxH / imageH)
        val originX = (boxW - imageW * fit) / 2
        val originY = (boxH - imageH * fit) / 2
        // A view point p came from (p - center - pan) / scale + center before zooming.
        fun imageX(viewX: Float) = ((viewX - boxW / 2 - panX) / scale + boxW / 2 - originX) / fit
        fun imageY(viewY: Float) = ((viewY - boxH / 2 - panY) / scale + boxH / 2 - originY) / fit
        val rect = CropRect(
            Math.floor(imageX(0f).toDouble()).toInt(),
            Math.floor(imageY(0f).toDouble()).toInt(),
            Math.ceil(imageX(boxW).toDouble()).toInt(),
            Math.ceil(imageY(boxH).toDouble()).toInt(),
        ).clampedTo(imageW, imageH)
        return rect.takeUnless { it.left == 0 && it.top == 0 && it.right == imageW && it.bottom == imageH }
    }

    /** How far the zoomed image can move before an edge comes into the view. */
    fun maxPan(boxW: Float, boxH: Float, imageW: Int, imageH: Int, scale: Float): Pair<Float, Float> {
        if (imageW <= 0 || imageH <= 0) return 0f to 0f
        val fit = minOf(boxW / imageW, boxH / imageH)
        val shownW = imageW * fit * scale
        val shownH = imageH * fit * scale
        return maxOf(0f, (shownW - boxW) / 2) to maxOf(0f, (shownH - boxH) / 2)
    }

    /** Largest power of two that keeps the decoded long edge at or above [targetLongEdge]. */
    fun sampleSizeFor(width: Int, height: Int, targetLongEdge: Int): Int {
        val longEdge = maxOf(width, height)
        var sample = 1
        while (longEdge / (sample * 2) >= targetLongEdge) sample *= 2
        return sample
    }

    /** Scales down so the long edge is [maxLongEdge]; never scales up. */
    fun scaledSize(width: Int, height: Int, maxLongEdge: Int): Pair<Int, Int> {
        val longEdge = maxOf(width, height)
        if (longEdge <= maxLongEdge) return width to height
        val scale = maxLongEdge.toDouble() / longEdge
        return maxOf(1, Math.round(width * scale).toInt()) to maxOf(1, Math.round(height * scale).toInt())
    }

    /** Clockwise degrees for an EXIF orientation value. Mirrored values are treated as their rotation. */
    fun exifRotationDegrees(orientation: Int): Int = when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90, ExifInterface.ORIENTATION_TRANSPOSE -> 90
        ExifInterface.ORIENTATION_ROTATE_180, ExifInterface.ORIENTATION_FLIP_VERTICAL -> 180
        ExifInterface.ORIENTATION_ROTATE_270, ExifInterface.ORIENTATION_TRANSVERSE -> 270
        else -> 0
    }
}
