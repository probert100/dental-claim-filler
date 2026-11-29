package org.syntheticdreams.dentalclaimfiller.extract

/**
 * One horizontal strip of a receipt photo, [top] to [bottom] (exclusive) in pixel rows.
 * [overlapsPrevious] is true when no blank gap was found to cut in, so this strip repeats
 * the last rows of the one above and a procedure may be read twice.
 */
data class Band(val top: Int, val bottom: Int, val overlapsPrevious: Boolean = false) {
    val height get() = bottom - top
}

/**
 * Reading a receipt in parts: the photo is cut into a few wide strips, each read on its own,
 * so the on-device model gets a handful of large rows per request instead of a whole page of
 * small ones. Pure Kotlin; the pixels are handled in [ImagePrep].
 */
object Bands {
    /** Each strip is one on-device request of a few seconds, so a long receipt stops here. */
    const val MAX = 6
    private const val MIN_BAND_ROWS = 40
    private const val MIN_GAP_ROWS = 2
    /** Paper kept above and below a strip's text. */
    private const val EDGE_ROWS = 8
    /** How many procedures at a seam are checked for having been read twice. */
    private const val SEAM_LINES = 2

    /** How many strips for a photo: each about half as tall as the photo is wide. */
    fun count(width: Int, height: Int): Int {
        if (width <= 0 || height <= 0 || height <= width * 0.6) return 1
        return Math.ceil(height / (width * 0.5)).toInt().coerceIn(2, MAX)
    }

    /**
     * Cuts a photo into up to [count] strips. [rowInk] is the number of ink pixels in each row
     * ([InkCleanup.rowInk]). The strips hold about the same amount of text each, not the same
     * height, so none is a nearly blank piece of paper (AICore refuses those) and crowded
     * parts get the shorter strips. Each cut goes in the widest blank gap between text lines
     * near that point; with no gap there (tilted or crowded text) the two strips overlap
     * instead. Blank paper above and below each strip's text is left out.
     */
    fun split(rowInk: IntArray, width: Int, count: Int): List<Band> {
        val height = rowInk.size
        val whole = listOf(Band(0, height))
        val blankAtMost = maxOf(2, width / 100)
        val first = rowInk.indexOfFirst { it > blankAtMost }
        val last = rowInk.indexOfLast { it > blankAtMost }
        if (count <= 1 || first < 0) return whole
        val minRows = maxOf(MIN_BAND_ROWS, width / 6)
        val textRows = last + 1 - first
        if (textRows < count * minRows) return whole
        val window = textRows / count / 4
        val overlap = maxOf(textRows / count / 16, 8)
        var totalInk = 0L
        for (y in first..last) totalInk += rowInk[y]

        val bands = mutableListOf<Band>()
        var top = first
        var overlapped = false
        var row = first
        var inkSoFar = 0L
        for (k in 1 until count) {
            // The row where k of the count shares of the text end, but never a sliver of a strip.
            while (row < last && inkSoFar + rowInk[row] <= totalInk * k / count) inkSoFar += rowInk[row++]
            val ideal = maxOf(row, top + minRows)
            if (ideal > last + 1 - minRows) break
            val gap = gapNear(rowInk, ideal, maxOf(ideal - window, top + minRows), minOf(ideal + window, last + 1 - minRows), blankAtMost)
            if (gap != null) {
                bands += Band(top, gap, overlapped)
                top = gap
                overlapped = false
            } else {
                bands += Band(top, minOf(height, ideal + overlap), overlapped)
                top = maxOf(0, ideal - overlap)
                overlapped = true
            }
        }
        bands += Band(top, last + 1, overlapped)
        return bands.map { trimmed(it, rowInk, blankAtMost) }
    }

    /** [band] without the blank paper above and below its text, keeping a small margin. */
    private fun trimmed(band: Band, rowInk: IntArray, blankAtMost: Int): Band {
        var top = band.top
        var bottom = band.bottom
        while (top < bottom - 1 && rowInk[top] <= blankAtMost) top++
        while (bottom > top + 1 && rowInk[bottom - 1] <= blankAtMost) bottom--
        return band.copy(top = maxOf(band.top, top - EDGE_ROWS), bottom = minOf(band.bottom, bottom + EDGE_ROWS))
    }

    /** The middle of the longest run of blank rows from [lowest] to [highest], the nearest to [ideal] if several are as long, or null. */
    private fun gapNear(rowInk: IntArray, ideal: Int, lowest: Int, highest: Int, blankAtMost: Int): Int? {
        val from = maxOf(1, lowest)
        val to = minOf(rowInk.size - 1, highest)
        var best: IntRange? = null
        var start = -1
        for (y in from..to + 1) {
            val blank = y <= to && rowInk[y] <= blankAtMost
            if (blank && start < 0) start = y
            if (!blank && start >= 0) {
                val run = start until y
                val bestRun = best
                val better = bestRun == null || run.count() > bestRun.count() ||
                    (run.count() == bestRun.count() && distance(run, ideal) < distance(bestRun, ideal))
                if (run.count() >= MIN_GAP_ROWS && better) best = run
                start = -1
            }
        }
        return best?.let { (it.first + it.last + 1) / 2 }
    }

    private fun distance(run: IntRange, ideal: Int) = Math.abs((run.first + run.last) / 2 - ideal)

    /**
     * The procedures of all strips, top to bottom. Where a strip overlaps the one above, a
     * procedure at its start that the strip above ended with (same code and fee) is dropped.
     * Other repeats stay: a receipt may list the same procedure twice.
     */
    fun merge(parts: List<Pair<Band, List<ProcedureLine>>>): List<ProcedureLine> {
        val all = mutableListOf<ProcedureLine>()
        var above = emptyList<ProcedureLine>()
        for ((band, lines) in parts) {
            var repeated = 0
            if (band.overlapsPrevious) {
                val tail = above.takeLast(SEAM_LINES).mapNotNull(::key).toMutableList()
                while (repeated < minOf(SEAM_LINES, lines.size)) {
                    val key = key(lines[repeated])
                    if (key == null || !tail.remove(key)) break
                    repeated++
                }
            }
            all += lines.drop(repeated)
            above = lines
        }
        return all
    }

    private fun key(line: ProcedureLine): Pair<String, Long?>? =
        ReceiptParser.normalizeCode(line.code)?.let { it to ReceiptParser.parseCents(line.fee) }
}
