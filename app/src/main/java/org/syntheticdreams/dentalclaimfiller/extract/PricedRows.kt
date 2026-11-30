package org.syntheticdreams.dentalclaimfiller.extract

/**
 * A short printed line that a fee is written on, from [x0] to [x1]. It is at row [middleY]
 * in its middle and falls [slope] rows per pixel to the right.
 */
data class FeeRule(val x0: Int, val x1: Int, val middleY: Float, val slope: Float) {
    val length get() = x1 - x0 + 1
    val x get() = (x0 + x1) / 2
    val y get() = Math.round(middleY)
    fun yAt(atX: Int) = Math.round(middleY + slope * (atX - x))
}

/**
 * One row of a tick-box receipt that has a fee written on it. All values are pixels of the
 * cleaned page. Rows on a photo are rarely level: a row falls [slope] pixels per pixel to the
 * right, and the tops and bottoms here are where the row is at [anchorX], in its fee cell.
 */
data class PricedRow(
    /** The row from the left edge of its block to the right end of its fee line. */
    val left: Int,
    val right: Int,
    /** Where the fee cell starts. Left of it only the printed row is kept. */
    val feeLeft: Int,
    /** The printed row: code and description. */
    val textTop: Int,
    val textBottom: Int,
    /** The printed row and the handwritten fee, which is usually taller than the row. */
    val top: Int,
    val bottom: Int,
    val anchorX: Int,
    val slope: Float,
    /** The distance between two rows of the list. */
    val pitch: Int,
)

/** Grey or ARGB pixels, row by row. */
class Picture(val pixels: IntArray, val width: Int, val height: Int)

/**
 * Finds the rows of a tick-box receipt that have a fee written on them, and cuts them out.
 *
 * Many dental receipts print every procedure the office offers, each with a short line for
 * the fee, and the dentist writes a fee on the few that were done. A small model cannot tell
 * those few from the rest. So the app finds them with plain arithmetic on the pixels (no
 * model): the fee lines are short thin lines stacked in a column, and a row was done when
 * there is ink above its line. Only those rows are then shown to the model.
 *
 * Works on a page cleaned by [InkCleanup]. Kept free of Android types so it is unit tested.
 * Finds nothing on receipts without printed fee lines; those are read the usual way.
 */
object PricedRows {
    /** The claim form has room for ten procedures; a receipt with more rows found is read the usual way. */
    const val MAX_ROWS = 12
    /** A fee column has at least this many lines one under another. */
    private const val MIN_RULES = 6
    /**
     * Fee lines are thin and carbon-copy handwriting is faint, so here anything visibly darker
     * than the cleaned paper (255) counts as ink.
     */
    private const val FAINT_BELOW = 232

    fun find(gray: IntArray, width: Int, height: Int): List<PricedRow> {
        require(width > 0 && height > 0 && gray.size == width * height) { "Bad image size" }
        val rules = rules(gray, width, height)
        val stacks = columns(rules, height)
        if (stacks.isEmpty()) return emptyList()
        val isRule = ruleMask(gray, rules + stacks.flatten(), width, height)
        // A fee column is mostly empty. Where most cells hold ink the "lines" are the feet of
        // printed text, or every row has a printed fee; neither tells which rows were done.
        val fees = stacks
            .map { it to written(gray, width, height, it, pitch(it), isRule) }
            .filter { (column, fees) -> fees.busyCells <= column.size * MAX_BUSY }
            .sortedBy { (column, _) -> column.minOf { it.x0 } }
        val columns = fees.map { it.first }
        return fees.flatMap { (column, written) ->
            written.fees.map { (rule, fee) -> row(gray, width, height, rule, fee, column, columns, pitch(column)) }
        }
    }

    private const val MAX_BUSY = 0.4
    /** Two lines closer than this are one line. */
    private const val SAME_LINE = 3

    /** Short thin lines that run left to right, on any small tilt. */
    internal fun rules(gray: IntArray, width: Int, height: Int): List<FeeRule> {
        val minRun = maxOf(12, width / 60)
        val maxRun = width / 8
        val maxGap = maxOf(1, width / 800)
        val maxThick = maxThick(width)
        fun dark(x: Int, y: Int) = gray[y * width + x] < FAINT_BELOW
        val path = IntArray(maxRun + 2)
        val found = mutableListOf<FeeRule>()
        for (y in 1 until height - 1) {
            for (x in 1 until width - 1) {
                // A line starts at its top left corner: ink with no ink to its left or above it.
                if (!dark(x, y) || dark(x - 1, y) || dark(x - 1, y - 1) || dark(x - 1, y + 1) || dark(x, y - 1)) continue
                var cx = x
                var cy = y
                var lastX = x
                var gap = 0
                path[0] = y
                while (cx + 1 < width - 1 && cx - x <= maxRun) {
                    cx++
                    val ny = when {
                        dark(cx, cy) -> cy
                        cy + 1 < height - 1 && dark(cx, cy + 1) -> cy + 1
                        cy - 1 > 0 && dark(cx, cy - 1) -> cy - 1
                        else -> -1
                    }
                    path[cx - x] = ny
                    if (ny < 0) {
                        if (++gap > maxGap) break
                    } else {
                        gap = 0
                        cy = ny
                        lastX = cx
                    }
                }
                val length = lastX - x + 1
                if (length < minRun || length > maxRun) continue
                var inked = 0
                var thin = 0
                var clearAbove = 0
                var clearBelow = 0
                // For the straight line through the thin parts (least squares).
                var sumI = 0.0
                var sumY = 0.0
                var sumII = 0.0
                var sumIY = 0.0
                for (i in 0 until length) {
                    val py = path[i]
                    if (py < 0) continue
                    val px = x + i
                    inked++
                    if (py + maxThick >= height || !dark(px, py + maxThick)) clearBelow++
                    var clear = true
                    for (above in py - 2 * maxThick..py - maxThick) if (above >= 0 && dark(px, above)) clear = false
                    if (clear) clearAbove++
                    var thick = 1
                    var up = py - 1
                    while (up >= 0 && thick <= maxThick && dark(px, up)) { thick++; up-- }
                    var down = py + 1
                    while (down < height && thick <= maxThick && dark(px, down)) { thick++; down++ }
                    if (thick <= maxThick) {
                        thin++
                        val centre = (up + down) / 2.0
                        sumI += i
                        sumY += centre
                        sumII += i.toDouble() * i
                        sumIY += i * centre
                    }
                }
                // A line is unbroken, thin, has paper under it and an empty cell over a good part
                // of it (a fee written on it covers the rest). Text is broken, taller, and has
                // ink over or under it.
                val isLine = inked >= length * 0.85 && thin >= length * 0.5 &&
                    clearBelow >= length * 0.85 && clearAbove >= length * 0.35
                if (!isLine) continue
                val spread = thin * sumII - sumI * sumI
                val slope = if (spread > 0) (thin * sumIY - sumI * sumY) / spread else 0.0
                val middle = (sumY + slope * (thin * (length - 1) / 2.0 - sumI)) / thin
                found += FeeRule(x, lastX, middle.toFloat(), slope.toFloat())
            }
        }
        return found
    }

    /** A printed line is at most this many rows thick. */
    private fun maxThick(width: Int) = maxOf(4, width / 400)

    /** Lines of about the same place and length stacked one under another, top to bottom. */
    internal fun columns(rules: List<FeeRule>, height: Int): List<List<FeeRule>> {
        val stacks = mutableListOf<MutableList<FeeRule>>()
        for (rule in rules.sortedBy { it.y }) {
            val stack = stacks
                .filter { rule.y - it.last().y <= height / 10 && alike(rule, it.last()) }
                .maxByOrNull { overlap(rule, it.last()) }
            when {
                stack == null -> stacks += mutableListOf(rule)
                rule.y - stack.last().y >= SAME_LINE -> stack += rule
                // Otherwise it is the line above again, found twice: one is enough.
            }
        }
        val tall = stacks.filter { it.size >= MIN_RULES }
        if (tall.isEmpty()) return emptyList()
        // The row pitch of the list: the usual gap between two lines, over all stacks.
        val gaps = tall.flatMap { stack -> (1 until stack.size).map { stack[it].y - stack[it - 1].y } }.sorted()
        val pitch = maxOf(4, gaps[gaps.size / 2])
        // A fee column has a line on nearly every row. Lines for written-in codes and
        // descriptions come in small groups far apart, so splitting at the big gaps removes them.
        return tall.flatMap { stack ->
            val parts = mutableListOf(mutableListOf(stack.first()))
            for (i in 1 until stack.size) {
                val above = parts.last().last()
                val rule = stack[i]
                val gap = rule.y - above.y
                if (gap < pitch * 0.5) continue // the same line found twice
                if (gap > pitch * 3.5) {
                    parts += mutableListOf<FeeRule>()
                } else {
                    // A line hidden under a fee written right across it is put back from its neighbours.
                    val missing = Math.round(gap.toFloat() / pitch) - 1
                    for (k in 1..missing) {
                        val t = k.toFloat() / (missing + 1)
                        fun between(a: Float, b: Float) = a + (b - a) * t
                        parts.last() += FeeRule(
                            x0 = Math.round(between(above.x0.toFloat(), rule.x0.toFloat())),
                            x1 = Math.round(between(above.x1.toFloat(), rule.x1.toFloat())),
                            middleY = between(above.middleY, rule.middleY),
                            slope = between(above.slope, rule.slope),
                        )
                    }
                }
                parts.last() += rule
            }
            parts.filter { it.size >= MIN_RULES }
        }
    }

    private fun overlap(a: FeeRule, b: FeeRule) = minOf(a.x1, b.x1) - maxOf(a.x0, b.x0) + 1

    private fun alike(a: FeeRule, b: FeeRule) = overlap(a, b) >= maxOf(a.length, b.length) * 0.6

    /** The usual distance between two lines of a column. */
    internal fun pitch(column: List<FeeRule>): Int {
        val gaps = (1 until column.size).map { column[it].y - column[it - 1].y }.sorted()
        return maxOf(4, gaps[gaps.size / 2])
    }

    /**
     * The pixels of the lines themselves, so they are not taken for writing. Only where a line
     * is thin: where it is thicker, something written crosses or touches it, and that stays.
     */
    private fun ruleMask(gray: IntArray, rules: List<FeeRule>, width: Int, height: Int): BooleanArray {
        val maxThick = maxThick(width)
        val reach = maxOf(2, width / 800)
        val mask = BooleanArray(width * height)
        fun dark(x: Int, y: Int) = y in 0 until height && gray[y * width + x] < FAINT_BELOW
        for (rule in rules) {
            for (x in maxOf(0, rule.x0 - 2)..minOf(width - 1, rule.x1 + 2)) {
                val expected = rule.yAt(x)
                val on = (0..reach).firstNotNullOfOrNull { d ->
                    when {
                        dark(x, expected + d) -> expected + d
                        dark(x, expected - d) -> expected - d
                        else -> null
                    }
                } ?: continue
                var top = on
                while (on - top <= maxThick && dark(x, top - 1)) top--
                var bottom = on
                while (bottom - top <= maxThick && dark(x, bottom + 1)) bottom++
                if (bottom - top + 1 <= maxThick) for (y in top..bottom) mask[y * width + x] = true
            }
        }
        return mask
    }

    /** Ink over a fee line that is not the line: where it is, top to bottom and left to right. */
    internal class Fee(var top: Int, var bottom: Int, var left: Int, var right: Int, var ink: Int)

    internal class Written(val fees: List<Pair<FeeRule, Fee>>, val busyCells: Int)

    /** The lines of [column] with something written on them, and how many cells hold any ink. */
    private fun written(
        gray: IntArray,
        width: Int,
        height: Int,
        column: List<FeeRule>,
        pitch: Int,
        isRule: BooleanArray,
    ): Written {
        val from = maxOf(0, column.first().y - 2 * pitch)
        val to = minOf(height - 1, column.last().y + pitch / 2)
        val minRowInk = maxOf(1, pitch / 12)
        // A long description can run into the start of its fee line; the ends of the line are left out.
        val inset = maxOf(2, pitch / 4)
        val joinGap = maxThick(width) + 1
        val marks = mutableListOf<Fee>()
        val cellInk = IntArray(column.size)
        var open: Fee? = null
        var nearest = 0
        var below = 0
        for (y in from..to) {
            while (nearest + 1 < column.size && Math.abs(column[nearest + 1].y - y) < Math.abs(column[nearest].y - y)) nearest++
            val rule = column[nearest]
            var ink = 0
            var left = Int.MAX_VALUE
            var right = -1
            for (x in rule.x0 + inset..rule.x1 - inset) {
                val i = y * width + x
                if (gray[i] < FAINT_BELOW && !isRule[i]) {
                    ink++
                    if (x < left) left = x
                    right = x
                }
            }
            while (below < column.size - 1 && column[below].y < y) below++
            if (column[below].y >= y && column[below].y - y < pitch) cellInk[below] += ink
            if (ink < minRowInk) continue
            val mark = open
            if (mark != null && y - mark.bottom <= joinGap) {
                mark.bottom = y
                mark.left = minOf(mark.left, left)
                mark.right = maxOf(mark.right, right)
                mark.ink += ink
            } else {
                open = Fee(y, y, left, right, ink).also { marks += it }
            }
        }

        val byRule = LinkedHashMap<FeeRule, Fee>()
        for (mark in marks) {
            val tall = mark.bottom - mark.top + 1
            val wide = mark.right - mark.left + 1
            // A fee is a few digits about as tall as a row; specks and long scribbles are not.
            if (tall < pitch * 0.4 || tall > pitch * 2.6 || wide < pitch * 0.45 || mark.ink < pitch * pitch * 0.08) continue
            // The digits stand on their line or float a little above it, so a point in their
            // lower half is in the cell of that line: the first line at or below it.
            val foot = mark.bottom - tall * 7 / 20
            val rule = column.firstOrNull { it.y >= foot } ?: continue
            if (rule.y - foot > pitch) continue
            val known = byRule[rule]
            if (known == null) {
                byRule[rule] = mark
            } else {
                known.top = minOf(known.top, mark.top)
                known.bottom = maxOf(known.bottom, mark.bottom)
                known.left = minOf(known.left, mark.left)
                known.right = maxOf(known.right, mark.right)
                known.ink += mark.ink
            }
        }
        val busy = cellInk.count { it >= pitch * pitch / 25 }
        return Written(byRule.entries.map { it.key to it.value }.sortedBy { it.first.y }, busy)
    }

    private fun row(
        gray: IntArray,
        width: Int,
        height: Int,
        rule: FeeRule,
        fee: Fee,
        column: List<FeeRule>,
        columns: List<List<FeeRule>>,
        pitch: Int,
    ): PricedRow {
        val anchorX = rule.x
        val feeLeft = maxOf(0, minOf(rule.x0, fee.left) - pitch / 3)
        // The block starts after the fee column of the block to its left, if there is one beside this row.
        val neighbour = columns
            .filter { it !== column && rule.y in it.first().y - 2 * pitch..it.last().y + 2 * pitch }
            .mapNotNull { other -> other.minByOrNull { Math.abs(it.y - rule.y) }?.x1?.takeIf { it < rule.x0 } }
            .maxOrNull()
        val stop = neighbour?.plus(maxOf(2, pitch / 4)) ?: 0
        val usual = rule.y - pitch * 17 / 20..rule.y + pitch / 8

        val roughLeft = paperEdge(gray, width, height, feeLeft - 1, stop, usual, pitch, 0f, anchorX)
        val slope = tilt(gray, width, height, maxOf(roughLeft, feeLeft - TILT_REACH * pitch), feeLeft, rule.y, pitch, anchorX)
        val left = paperEdge(gray, width, height, feeLeft - 1, stop, usual, pitch, slope, anchorX)
        val band = textBand(gray, width, height, left, feeLeft, rule.y, pitch, slope, anchorX) ?: usual
        return PricedRow(
            left = left,
            right = minOf(width - 1, rule.x1 + pitch / 3),
            feeLeft = feeLeft,
            textTop = band.first,
            textBottom = band.last,
            top = minOf(band.first, fee.top - 1),
            bottom = maxOf(band.last, fee.bottom + 1, rule.y + maxThick(width)),
            anchorX = anchorX,
            slope = slope,
            pitch = pitch,
        )
    }

    /** The tilt is measured on the text nearest the fee, at most this many rows' heights away. */
    private const val TILT_REACH = 16

    /**
     * How much the rows around the fee line at [ruleY] fall per pixel to the right. The fee
     * lines' own tilt is no guide: paper curls, and a row can be level at its text and fall at
     * its end. So every tilt up to about five degrees is tried, coarse then fine, and the one
     * that gives the sharpest rows wins.
     */
    private fun tilt(gray: IntArray, width: Int, height: Int, left: Int, right: Int, ruleY: Int, pitch: Int, anchorX: Int): Float {
        if (right - left < pitch * 2) return 0f
        val from = ruleY - 3 * pitch
        val to = ruleY + 2 * pitch
        var best = 0f
        var bestScore = -1.0
        fun attempt(slope: Float) {
            // How much the ink gathers in few rows. Divided by the ink in view, so a tilt does
            // not win by bringing a frame line or a heading into view.
            val ink = profile(gray, width, height, left, right, from, to, slope, anchorX)
            val total = ink.sumOf { it.toLong() }
            if (total == 0L) return
            val score = ink.sumOf { it.toDouble() * it } / (total.toDouble() * total)
            if (score > bestScore) {
                bestScore = score
                best = slope
            }
        }
        for (step in -COARSE_STEPS..COARSE_STEPS) attempt(step * COARSE_STEP)
        val coarse = best
        for (step in -FINE_STEPS..FINE_STEPS) if (step != 0) attempt(coarse + step * FINE_STEP)
        return best
    }

    /**
     * Where the paper ends left of [from], looking no further than [stop]. Paper has clean
     * columns all along a row, between words and in the margin; the table beside the paper
     * has none, whether it is dark or light and grainy.
     */
    private fun paperEdge(gray: IntArray, width: Int, height: Int, from: Int, stop: Int, rows: IntRange, pitch: Int, slope: Float, anchorX: Int): Int {
        var lastClean = from
        for (x in from downTo stop) {
            val shift = Math.round(slope * (x - anchorX))
            var dark = 0
            var seen = 0
            for (y in rows) {
                val sy = y + shift
                if (sy < 0 || sy >= height) continue
                seen++
                if (gray[sy * width + x] < FAINT_BELOW) dark++
            }
            // A bold code beside a ticked box can run a few rows' heights with no clean column.
            if (seen > 0 && dark <= seen * 0.15) lastClean = x else if (lastClean - x > 6 * pitch) return lastClean
        }
        return if (lastClean - stop > pitch / 2) lastClean else stop
    }

    /**
     * The printed row that ends at the fee line at [ruleY]: text lines are the runs of rows
     * with ink, and the row's own text sits just above its fee line. Null when no line stands out.
     */
    private fun textBand(gray: IntArray, width: Int, height: Int, left: Int, right: Int, ruleY: Int, pitch: Int, slope: Float, anchorX: Int): IntRange? {
        if (right - left < pitch * 2) return null
        val from = ruleY - pitch * 3 / 2
        val to = ruleY + pitch / 2
        val ink = profile(gray, width, height, left, right, from, to, slope, anchorX)
        val inkAbove = ink.max() / 8
        if (inkAbove == 0) return null
        val centre = ruleY - pitch * 9 / 20 - from
        var band: IntRange? = null
        var distance = Int.MAX_VALUE
        var start = -1
        for (i in 0..ink.size) {
            val inked = i < ink.size && ink[i] > inkAbove
            if (inked && start < 0) start = i
            if (!inked && start >= 0) {
                val d = if (centre in start until i) 0 else minOf(Math.abs(start - centre), Math.abs(i - 1 - centre))
                if (d < distance) {
                    distance = d
                    band = start until i
                }
                start = -1
            }
        }
        val found = band ?: return null
        val tall = found.last - found.first + 1
        if (distance > pitch / 3 || tall > pitch * 13 / 10 || tall < pitch / 4) return null
        // Room for the tails of letters like p and y, which hold too little ink to count.
        return from + found.first - maxOf(2, pitch / 8)..from + found.last + maxOf(3, pitch / 5)
    }

    private const val COARSE_STEPS = 18
    private const val COARSE_STEP = 0.005f
    private const val FINE_STEPS = 4
    private const val FINE_STEP = 0.001f

    /** Ink per row from [from] to [to], over [left] until [right], when rows fall [slope] per pixel. */
    private fun profile(gray: IntArray, width: Int, height: Int, left: Int, right: Int, from: Int, to: Int, slope: Float, anchorX: Int): IntArray {
        val ink = IntArray(to - from + 1)
        for (x in left until right) {
            val shift = Math.round(slope * (x - anchorX))
            for (y in from..to) {
                val sy = y + shift
                if (sy in 0 until height && gray[sy * width + x] < FAINT_BELOW) ink[y - from]++
            }
        }
        return ink
    }

    /**
     * The [rows] cut out of [pixels] and stacked into one picture, each made level. Left of a
     * row's fee cell only the printed row is kept, so the rows above and below it are gone.
     * [pixels] may be grey values or ARGB; [white] is the paper colour in the same form.
     * The fee cell is kept as it is, lines and all: painting the printed lines over was tried
     * on the S25 and took strokes of the handwritten digits with it.
     */
    fun cut(pixels: IntArray, width: Int, height: Int, rows: List<PricedRow>, white: Int): Picture {
        require(rows.isNotEmpty()) { "No rows" }
        val pitch = rows.maxOf { it.pitch }
        val margin = maxOf(4, pitch / 2)
        val outWidth = rows.maxOf { it.right - it.left + 1 } + 2 * margin
        val outHeight = rows.sumOf { it.bottom - it.top + 1 } + (rows.size + 1) * margin
        val out = IntArray(outWidth * outHeight) { white }
        var outTop = margin
        for (row in rows) {
            for (x in row.left..row.right) {
                val shift = Math.round(row.slope * (x - row.anchorX))
                val inFeeCell = x >= row.feeLeft
                for (y in row.top..row.bottom) {
                    if (!inFeeCell && (y < row.textTop || y > row.textBottom)) continue
                    val sy = y + shift
                    if (sy < 0 || sy >= height) continue
                    out[(outTop + y - row.top) * outWidth + margin + x - row.left] = pixels[sy * width + x]
                }
            }
            outTop += row.bottom - row.top + 1 + margin
        }
        return Picture(out, outWidth, outHeight)
    }
}
