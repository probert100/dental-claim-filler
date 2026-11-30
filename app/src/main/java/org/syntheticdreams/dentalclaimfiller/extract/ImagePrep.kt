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
import org.syntheticdreams.dentalclaimfiller.data.ReceiptPhotos

/**
 * Turns a receipt photo into the Bitmap sent to the model: upright per the camera's EXIF
 * tag plus any quarter turns the user adds, then scaled so the long edge is about 1,600 px
 * (HANDOFF section 6). A larger copy ([FULL_LONG_EDGE_PX]) is kept beside it, so zooming in
 * and reading in parts cut from real pixels.
 */
object ImagePrep {
    const val LONG_EDGE_PX = 1_600
    /** The larger copy: twice the detail each way, about 30 MB when decoded. */
    const val FULL_LONG_EDGE_PX = 3_200

    suspend fun load(context: Context, uri: Uri, extraQuarterTurns: Int = 0, longEdge: Int = LONG_EDGE_PX): Bitmap = withContext(Dispatchers.IO) {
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
            inSampleSize = ImageMath.sampleSizeFor(bounds.outWidth, bounds.outHeight, longEdge)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: error("Could not decode image")

        val degrees = (exifDegrees + 90 * extraQuarterTurns).mod(360)
        val (width, height) = ImageMath.scaledSize(decoded.width, decoded.height, longEdge)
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

    /** [bitmap] scaled down so its long edge is at most [maxLongEdge], or [bitmap] itself. Does not recycle it. */
    fun scaled(bitmap: Bitmap, maxLongEdge: Int = LONG_EDGE_PX): Bitmap {
        val (width, height) = ImageMath.scaledSize(bitmap.width, bitmap.height, maxLongEdge)
        if (width == bitmap.width && height == bitmap.height) return bitmap
        return Bitmap.createScaledBitmap(bitmap, width, height, true)
    }

    /**
     * Turns and crops a saved receipt photo and its larger copy together. [crop] is in the
     * turned small photo's pixels. The crop is cut from the larger copy, so a zoomed-in part
     * keeps all the detail the camera gave.
     */
    suspend fun turnAndCrop(photos: ReceiptPhotos, id: String, quarterTurns: Int, crop: CropRect?) = withContext(Dispatchers.IO) {
        val small = photos.read(id) ?: return@withContext
        if (quarterTurns.mod(4) == 0 && crop == null) return@withContext
        val full = photos.readFull(id)
        val recut = if (full == null) null else try {
            recut(full, small, quarterTurns, crop)
        } catch (e: OutOfMemoryError) {
            null
        } catch (e: IllegalStateException) {
            null
        }
        if (recut == null) {
            // No larger copy, or it could not be handled: drop it rather than let the two differ.
            photos.deleteFull(id)
            photos.save(id, rotateJpeg(small, quarterTurns, crop))
        } else {
            val (newSmall, newFull) = recut
            photos.save(id, newSmall)
            if (newFull == null) photos.deleteFull(id) else photos.saveFull(id, newFull)
        }
    }

    /** The new small JPEG and the new larger one (null when the result is small enough to be both). */
    private fun recut(fullJpeg: ByteArray, smallJpeg: ByteArray, quarterTurns: Int, crop: CropRect?): Pair<ByteArray, ByteArray?> {
        val smallBounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(smallJpeg, 0, smallJpeg.size, smallBounds)
        val sideways = quarterTurns.mod(2) == 1
        val smallTurnedWidth = if (sideways) smallBounds.outHeight else smallBounds.outWidth
        check(smallTurnedWidth > 0) { "Could not decode image" }

        val decoded = BitmapFactory.decodeByteArray(fullJpeg, 0, fullJpeg.size) ?: error("Could not decode image")
        val turned = turn(decoded, quarterTurns)
        if (turned !== decoded) decoded.recycle()
        val factor = turned.width.toFloat() / smallTurnedWidth
        val area = crop?.scaledBy(factor)?.clampedTo(turned.width, turned.height)?.takeIf { it.width > 0 && it.height > 0 }
        val kept = if (area == null) turned else Bitmap.createBitmap(turned, area.left, area.top, area.width, area.height)
        if (kept !== turned) turned.recycle()
        val small = scaled(kept)
        val result = toJpeg(small) to (if (small === kept) null else toJpeg(kept))
        if (small !== kept) small.recycle()
        kept.recycle()
        return result
    }

    /** A cleaned-up copy of [bitmap] (see [InkCleanup]) and the ink count of each of its rows. Does not recycle it. */
    fun cleaned(bitmap: Bitmap): CleanPage {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val gray = InkCleanup.clean(pixels, width, height)
        for (i in pixels.indices) {
            val v = gray[i]
            pixels[i] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
        return CleanPage(Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888), InkCleanup.rowInk(gray, width, height))
    }

    /**
     * One strip of a receipt, ready to send: cleaned up, or as photographed with [clean] off.
     * [band] is in rows of a page [pageHeight] rows tall; [source] is the same picture at any
     * size, the larger the better. Always a new Bitmap; does not recycle [source].
     */
    fun bandOf(source: Bitmap, band: Band, pageHeight: Int, clean: Boolean = true): Bitmap {
        val factor = source.height.toFloat() / pageHeight
        val top = (band.top * factor).toInt().coerceIn(0, source.height - 1)
        val bottom = Math.ceil((band.bottom * factor).toDouble()).toInt().coerceIn(top + 1, source.height)
        val strip = Bitmap.createBitmap(source, 0, top, source.width, bottom - top)
        val sized = scaled(strip)
        if (sized !== strip && strip !== source) strip.recycle()
        val result = if (clean) cleaned(sized).bitmap else sized.copy(Bitmap.Config.ARGB_8888, false)
        if (sized !== source) sized.recycle()
        return result
    }

    /**
     * Pictures of only the rows of a tick-box receipt that have a fee written on them
     * ([PricedRows]), a few rows each, enlarged so the print is easy to read. Empty when
     * [source] is not such a receipt. Does not recycle [source].
     */
    fun pricedRows(source: Bitmap): List<RowsPicture> {
        val width = source.width
        val height = source.height
        val pixels = IntArray(width * height)
        source.getPixels(pixels, 0, width, 0, 0, width, height)
        val gray = InkCleanup.clean(pixels, width, height)
        val rows = PricedRows.find(gray, width, height)
        if (rows.isEmpty() || rows.size > PricedRows.MAX_ROWS) return emptyList()
        return rows.chunked(ROWS_PER_PICTURE).map { chunk ->
            val clean = PricedRows.cut(gray, width, height, chunk, white = 0xFF)
            for (i in clean.pixels.indices) {
                val v = clean.pixels[i]
                clean.pixels[i] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
            }
            val asTaken = PricedRows.cut(pixels, width, height, chunk, white = -1)
            // Enlarged until a row is about as tall as a line of a close-up photo.
            val factor = (ROW_PITCH_PX.toFloat() / chunk.maxOf { it.pitch })
                .coerceAtMost(LONG_EDGE_PX.toFloat() / maxOf(clean.width, clean.height))
                .coerceIn(1f, 4f)
            RowsPicture(enlarged(clean, factor), enlarged(asTaken, factor), chunk.size)
        }
    }

    private fun enlarged(picture: Picture, factor: Float): Bitmap {
        val bitmap = Bitmap.createBitmap(picture.pixels, picture.width, picture.height, Bitmap.Config.ARGB_8888)
        if (factor <= 1.01f) return bitmap
        val scaled = Bitmap.createScaledBitmap(bitmap, Math.round(picture.width * factor), Math.round(picture.height * factor), true)
        if (scaled !== bitmap) bitmap.recycle()
        return scaled
    }

    /** A turned copy of [bitmap] (or [bitmap] itself for a whole turn). Does not recycle it. */
    fun turn(bitmap: Bitmap, quarterTurns: Int): Bitmap {
        val degrees = 90 * quarterTurns.mod(4)
        if (degrees == 0) return bitmap
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(degrees.toFloat()) }, true)
    }

    private const val JPEG_QUALITY = 90
    private const val ROWS_PER_PICTURE = 4
    private const val ROW_PITCH_PX = 56
}

/** [rows] rows with a fee, cut out of a receipt: cleaned up, and the same rows as photographed. */
class RowsPicture(val clean: Bitmap, val asTaken: Bitmap, val rows: Int)

/** A cleaned-up photo and how much ink each of its rows holds. */
class CleanPage(val bitmap: Bitmap, val rowInk: IntArray)

/** A rectangle in image pixels; right and bottom are exclusive. */
data class CropRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top
    /** The same area in a copy of the image that is [factor] times as large. */
    fun scaledBy(factor: Float) = CropRect(
        Math.floor((left * factor).toDouble()).toInt(),
        Math.floor((top * factor).toDouble()).toInt(),
        Math.ceil((right * factor).toDouble()).toInt(),
        Math.ceil((bottom * factor).toDouble()).toInt(),
    )
    fun clampedTo(w: Int, h: Int) = CropRect(left.coerceIn(0, w), top.coerceIn(0, h), right.coerceIn(0, w), bottom.coerceIn(0, h))
}

/** Size math for [ImagePrep], kept free of Android types so it is unit tested. */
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
