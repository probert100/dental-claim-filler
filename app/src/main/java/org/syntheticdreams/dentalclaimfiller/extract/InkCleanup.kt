package org.syntheticdreams.dentalclaimfiller.extract

/**
 * Makes a receipt photo easier to read: dark ink on a white page. Plain arithmetic on the
 * pixels, no model. Used when a receipt is read in parts (see [Bands]).
 *
 * 1. Grey from the darkest colour channel, so ink of any colour stays dark.
 * 2. Divide by the local paper brightness, which removes shadows and the paper's tint
 *    (a pink carbon copy becomes white).
 * 3. Sharpen a little, then stretch the contrast so faint ink turns dark.
 *
 * Kept free of Android types so it is unit tested. Grey values are 0 (black) to 255 (white),
 * one per pixel, row by row.
 */
object InkCleanup {
    private const val MIN_CELL = 16
    private const val CELLS_ON_LONG_EDGE = 40
    private const val PAPER_PERCENTILE = 0.90
    /** A cell this much darker than the page is not paper (the table behind the receipt). */
    private const val NOT_PAPER = 0.5
    private const val SHARPEN = 0.6f
    private const val INK_PERCENTILE = 0.01
    /** Never stretch more than about 3.5 times, or paper grain turns into speckles. */
    private const val MAX_BLACK_POINT = 170
    private const val WHITE_POINT = 240
    /** After [clean], a pixel darker than this counts as ink. */
    const val INK_BELOW = 128

    /** [argb] pixels to cleaned grey values. */
    fun clean(argb: IntArray, width: Int, height: Int): IntArray {
        require(width > 0 && height > 0 && argb.size == width * height) { "Bad image size" }
        return stretch(sharpen(flatten(darkestChannel(argb), width, height), width, height))
    }

    fun darkestChannel(argb: IntArray): IntArray = IntArray(argb.size) { i ->
        val p = argb[i]
        minOf((p shr 16) and 0xFF, (p shr 8) and 0xFF, p and 0xFF)
    }

    /** Divides each pixel by the paper brightness around it, so the paper becomes white everywhere. */
    fun flatten(gray: IntArray, width: Int, height: Int): IntArray {
        val cell = maxOf(MIN_CELL, maxOf(width, height) / CELLS_ON_LONG_EDGE)
        val gridW = (width + cell - 1) / cell
        val gridH = (height + cell - 1) / cell
        val pagePaper = maxOf(1, percentile(histogram(gray), gray.size, PAPER_PERCENTILE))

        val levels = FloatArray(gridW * gridH)
        val hist = IntArray(256)
        for (gy in 0 until gridH) {
            for (gx in 0 until gridW) {
                hist.fill(0)
                var count = 0
                for (y in gy * cell until minOf(height, (gy + 1) * cell)) {
                    val row = y * width
                    for (x in gx * cell until minOf(width, (gx + 1) * cell)) {
                        hist[gray[row + x]]++
                        count++
                    }
                }
                val level = percentile(hist, count, PAPER_PERCENTILE)
                levels[gy * gridW + gx] = (if (level < pagePaper * NOT_PAPER) pagePaper else level).toFloat()
            }
        }
        val paper = smooth(levels, gridW, gridH)

        val out = IntArray(gray.size)
        for (y in 0 until height) {
            val fy = ((y + 0.5f) / cell - 0.5f).coerceIn(0f, (gridH - 1).toFloat())
            val y0 = fy.toInt()
            val y1 = minOf(y0 + 1, gridH - 1)
            val ty = fy - y0
            for (x in 0 until width) {
                val fx = ((x + 0.5f) / cell - 0.5f).coerceIn(0f, (gridW - 1).toFloat())
                val x0 = fx.toInt()
                val x1 = minOf(x0 + 1, gridW - 1)
                val tx = fx - x0
                val top = paper[y0 * gridW + x0] * (1 - tx) + paper[y0 * gridW + x1] * tx
                val bottom = paper[y1 * gridW + x0] * (1 - tx) + paper[y1 * gridW + x1] * tx
                val level = maxOf(1f, top * (1 - ty) + bottom * ty)
                out[y * width + x] = minOf(255, (gray[y * width + x] * 255f / level).toInt())
            }
        }
        return out
    }

    /** An unsharp mask with a 3 by 3 blur. */
    fun sharpen(gray: IntArray, width: Int, height: Int): IntArray {
        val out = IntArray(gray.size)
        for (y in 0 until height) {
            val up = maxOf(0, y - 1) * width
            val mid = y * width
            val down = minOf(height - 1, y + 1) * width
            for (x in 0 until width) {
                val left = maxOf(0, x - 1)
                val right = minOf(width - 1, x + 1)
                val sum = gray[up + left] + gray[up + x] + gray[up + right] +
                    gray[mid + left] + gray[mid + x] + gray[mid + right] +
                    gray[down + left] + gray[down + x] + gray[down + right]
                val v = gray[mid + x]
                out[mid + x] = (v + SHARPEN * (v - sum / 9f)).toInt().coerceIn(0, 255)
            }
        }
        return out
    }

    /** Maps the ink level to black and near-white paper to white. */
    fun stretch(gray: IntArray): IntArray {
        val black = minOf(percentile(histogram(gray), gray.size, INK_PERCENTILE), MAX_BLACK_POINT)
        val range = (WHITE_POINT - black).toFloat()
        return IntArray(gray.size) { i -> ((gray[i] - black) * 255f / range).toInt().coerceIn(0, 255) }
    }

    /** How many ink pixels each row of a cleaned image has. Text lines show as peaks, the gaps between them as zeros. */
    fun rowInk(cleaned: IntArray, width: Int, height: Int): IntArray = IntArray(height) { y ->
        var count = 0
        for (x in 0 until width) if (cleaned[y * width + x] < INK_BELOW) count++
        count
    }

    private fun histogram(gray: IntArray): IntArray {
        val hist = IntArray(256)
        for (v in gray) hist[v]++
        return hist
    }

    /** The grey value that [fraction] of the pixels are at or below. */
    private fun percentile(hist: IntArray, total: Int, fraction: Double): Int {
        val target = total * fraction
        var seen = 0
        for (v in 0..255) {
            seen += hist[v]
            if (seen >= target) return v
        }
        return 255
    }

    private fun smooth(grid: FloatArray, gridW: Int, gridH: Int): FloatArray = FloatArray(grid.size) { i ->
        val gx = i % gridW
        val gy = i / gridW
        var sum = 0f
        var count = 0
        for (y in maxOf(0, gy - 1)..minOf(gridH - 1, gy + 1)) {
            for (x in maxOf(0, gx - 1)..minOf(gridW - 1, gx + 1)) {
                sum += grid[y * gridW + x]
                count++
            }
        }
        sum / count
    }
}
