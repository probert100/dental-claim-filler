package org.syntheticdreams.dentalclaimfiller.extract

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [PricedRows] on drawn tick-box pages: rows of blocky "text", each with a fee line, and a
 * few strokes of "handwriting" on some of the lines. Grey values as [InkCleanup] leaves them.
 */
class PricedRowsTest {
    private val width = 900
    private val height = 700
    private val pitch = 20
    private val firstBaseline = 100
    private val rowCount = 14

    /** A page being drawn. [tilt] makes every row fall that much per pixel to the right. */
    private inner class Page(val tilt: Float = 0f) {
        val gray = IntArray(width * height) { 255 }

        fun dot(x: Int, y: Int, value: Int = 0) {
            val ty = y + Math.round(tilt * x)
            if (x in 0 until width && ty in 0 until height) gray[ty * width + x] = value
        }

        fun box(left: Int, top: Int, right: Int, bottom: Int, value: Int = 0) {
            for (y in top..bottom) for (x in left..right) dot(x, y, value)
        }

        fun baseline(row: Int) = firstBaseline + row * pitch

        /** A printed row: letters as small blocks from [from] to [to], standing on the baseline. */
        fun text(row: Int, from: Int, to: Int) {
            var x = from
            while (x + 5 <= to) {
                box(x, baseline(row) - 9, x + 4, baseline(row) - 1)
                x += 7
            }
        }

        /** The fee line of a row, a little under the baseline as on real forms. */
        fun feeLine(row: Int, from: Int, to: Int) = box(from, baseline(row) + 3, to, baseline(row) + 4, value = 200)

        /** A fee written on the line: four strokes and a bar, faint like a carbon copy. */
        fun fee(row: Int, from: Int, tall: Int = 12) {
            val bottom = baseline(row)
            for (stroke in 0..3) box(from + stroke * 8, bottom - tall, from + stroke * 8 + 1, bottom, value = 190)
            box(from, bottom - tall, from + 26, bottom - tall, value = 190)
        }

        /** One block of the form: every row printed, with its fee line. */
        fun block(left: Int, rows: Int = rowCount) {
            for (row in 0 until rows) {
                text(row, left, left + 260)
                feeLine(row, left + 290, left + 360)
            }
        }

        fun find() = PricedRows.find(gray, width, height)
    }

    /** The printed row of the page that [found] covers, judged in the middle of its text. */
    private fun Page.rowOf(found: PricedRow): Int {
        val middle = (found.textTop + found.textBottom) / 2f - Math.round(tilt * found.anchorX)
        return Math.round((middle - (firstBaseline - 5)) / pitch)
    }

    @Test
    fun onlyTheRowsWithAFeeAreFound() {
        val page = Page().apply {
            block(40)
            fee(3, 345)
            fee(9, 350)
        }
        val rows = page.find()
        assertEquals(listOf(3, 9), rows.map { page.rowOf(it) })
        rows.forEach { row ->
            // The printed row and nothing of its neighbours: under a row's height, text inside.
            assertTrue("band ${row.textTop}..${row.textBottom}", row.textBottom - row.textTop < pitch)
            assertTrue(row.top <= row.textTop && row.bottom >= row.textBottom)
            assertEquals(pitch, row.pitch)
        }
    }

    @Test
    fun aTiltedPageGivesTheSameRows() {
        for (tilt in listOf(0.03f, -0.025f)) {
            val page = Page(tilt).apply {
                block(40)
                fee(2, 345)
                fee(10, 345)
            }
            val rows = page.find()
            assertEquals("tilt $tilt", listOf(2, 10), rows.map { page.rowOf(it) })
            rows.forEach { assertEquals(tilt, it.slope, 0.006f) }
        }
    }

    @Test
    fun aReceiptWithoutFeeLinesHasNoRows() {
        val page = Page().apply { for (row in 0 until rowCount) text(row, 40, 500) }
        assertEquals(emptyList<PricedRow>(), page.find())
    }

    @Test
    fun aFormWithNoFeesWrittenHasNoRows() {
        val page = Page().apply { block(40) }
        assertEquals(emptyList<PricedRow>(), page.find())
    }

    @Test
    fun aColumnWithAFeeOnEveryRowIsNotUsed() {
        // Printed fees on every row say nothing about which rows were done.
        val page = Page().apply {
            block(40)
            for (row in 0 until rowCount) fee(row, 345)
        }
        assertEquals(emptyList<PricedRow>(), page.find())
    }

    @Test
    fun aFeeWrittenRightAcrossItsLineIsStillFound() {
        val page = Page().apply {
            block(40)
            // The whole line of row 5 is under the writing, so the line itself is not seen.
            for (x in 330..400 step 6) box(x, baseline(5) - 10, x + 2, baseline(5) + 5, value = 190)
        }
        assertEquals(listOf(5), page.find().map { page.rowOf(it) })
    }

    @Test
    fun aTallFeeBelongsToTheLineItStandsOn() {
        val page = Page().apply {
            block(40)
            fee(6, 345, tall = 30) // reaches over the line of the row above
        }
        assertEquals(listOf(6), page.find().map { page.rowOf(it) })
    }

    @Test
    fun aDescriptionRunningUpToItsFeeLineIsNotAFee() {
        val page = Page().apply {
            block(40)
            text(4, 300, 331)
            fee(8, 345)
        }
        assertEquals(listOf(8), page.find().map { page.rowOf(it) })
    }

    @Test
    fun aRowStartsAfterTheFeeColumnOfTheBlockBesideIt() {
        val page = Page().apply {
            block(40)
            block(470)
            fee(1, 345)
            fee(7, 775)
        }
        val rows = page.find()
        assertEquals(listOf(1, 7), rows.map { page.rowOf(it) })
        assertTrue("first block from the page edge: ${rows[0].left}", rows[0].left < 40)
        assertTrue("second block after the first one's fee lines: ${rows[1].left}", rows[1].left in 401..469)
        assertTrue(rows[1].right >= 830)
    }

    @Test
    fun aRowStopsAtTheEdgeOfThePaper() {
        val page = Page().apply {
            box(0, 0, 24, height - 1) // the table beside the paper
            block(40)
            fee(3, 345)
        }
        val row = page.find().single()
        assertTrue("left ${row.left}", row.left in 25..39)
    }

    @Test
    fun linesForWrittenInCodesAreNotAFeeColumn() {
        val page = Page().apply {
            block(240)
            // Blank rows for written-in procedures: a short line where the code goes, in small groups.
            for (row in listOf(0, 1, 5, 9, 10, 13)) box(170, baseline(row) + 3, 215, baseline(row) + 4, value = 200)
            fee(4, 545)
        }
        val row = page.find().single()
        assertEquals(4, page.rowOf(row))
        assertTrue("the code lines do not cut the row short: ${row.left}", row.left <= 170)
    }

    @Test
    fun cuttingKeepsTheRowAndDropsItsNeighbours() {
        val page = Page().apply {
            block(40)
            fee(3, 345)
            fee(9, 345)
        }
        val rows = page.find()
        val cut = PricedRows.cut(page.gray, width, height, rows, white = 255)
        // Two rows and the margins, nowhere near the fourteen rows of the page.
        assertTrue("height ${cut.height}", cut.height < 5 * pitch)
        assertTrue(cut.width >= 360)
        // Left of the fee cell each row holds one line of letters: 37 letters of 5 by 9.
        val letterInk = cut.pixels.count { it == 0 }
        assertEquals(2 * 37 * 45, letterInk)
        // Both fees are in the picture.
        assertTrue(cut.pixels.count { it == 190 } >= 2 * 100)
    }

    @Test
    fun cuttingATiltedPageMakesTheRowsLevel() {
        val page = Page(0.03f).apply {
            block(40)
            fee(5, 345)
        }
        val cut = PricedRows.cut(page.gray, width, height, page.find(), white = 255)
        // A level row of letters takes about nine rows of the picture; a tilted one would take twenty.
        val inked = (0 until cut.height).count { y -> (0 until cut.width).any { x -> cut.pixels[y * cut.width + x] == 0 } }
        assertTrue("letter rows $inked", inked in 9..12)
    }

    @Test
    fun colourPixelsCanBeCutTheSameWay() {
        val page = Page().apply {
            block(40)
            fee(3, 345)
        }
        val argb = IntArray(page.gray.size) { i -> (0xFF shl 24) or (page.gray[i] shl 16) or (page.gray[i] shl 8) or 0xC0 }
        val grey = PricedRows.cut(page.gray, width, height, page.find(), white = 255)
        val colour = PricedRows.cut(argb, width, height, page.find(), white = -1)
        assertEquals(grey.width, colour.width)
        assertEquals(grey.height, colour.height)
        assertEquals(grey.pixels.count { it == 0 }, colour.pixels.count { it == (0xFF shl 24 or 0xC0) })
    }
}
