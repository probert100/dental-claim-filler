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
    /** How many procedures at a seam are checked for having been read twice. */
    private const val SEAM_LINES = 2

    /** How many strips for a photo: each about half as tall as the photo is wide. */
    fun count(width: Int, height: Int): Int {
        if (width <= 0 || height <= 0 || height <= width * 0.6) return 1
        return Math.ceil(height / (width * 0.5)).toInt().coerceIn(2, MAX)
    }

    /**
     * Cuts a photo into [count] strips. [rowInk] is the number of ink pixels in each row
     * ([InkCleanup.rowInk]). Each cut goes in the widest blank gap between text lines near the
     * even split; with no gap there (tilted or crowded text) the two strips overlap instead.
     */
    fun split(rowInk: IntArray, width: Int, count: Int): List<Band> {
        val height = rowInk.size
        if (count <= 1 || height < count * MIN_BAND_ROWS) return listOf(Band(0, height))
        val blankAtMost = maxOf(2, width / 100)
        val bandRows = height / count
        val window = bandRows / 4
        val overlap = maxOf(bandRows / 16, 8)

        val bands = mutableListOf<Band>()
        var top = 0
        var overlapped = false
        for (k in 1 until count) {
            val ideal = k * height / count
            val gap = gapNear(rowInk, ideal, window, blankAtMost)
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
        bands += Band(top, height, overlapped)
        return bands
    }

    /** The middle of the longest run of blank rows within [window] rows of [ideal], or null. */
    private fun gapNear(rowInk: IntArray, ideal: Int, window: Int, blankAtMost: Int): Int? {
        val from = maxOf(1, ideal - window)
        val to = minOf(rowInk.size - 1, ideal + window)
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
