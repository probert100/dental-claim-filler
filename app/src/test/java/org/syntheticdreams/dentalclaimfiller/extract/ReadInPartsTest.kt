package org.syntheticdreams.dentalclaimfiller.extract

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pure parts of reading a receipt in parts: cleaning the image, cutting strips, merging answers. */
class ReadInPartsTest {
    private fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    /** A page of [paper] colour with a block of [ink] rows every 20 rows (rows 8 to 13 of each 20). */
    private fun page(width: Int, height: Int, paper: (x: Int) -> Int, ink: (x: Int) -> Int) = IntArray(width * height) { i ->
        val x = i % width
        val y = i / width
        if (y % 20 in 8..13 && x in 20 until width - 20 && x % 4 < 2) ink(x) else paper(x)
    }

    @Test fun pinkCarbonCopyBecomesDarkInkOnWhite() {
        val width = 200
        val height = 200
        // Pink paper with faint purple carbon print.
        val clean = InkCleanup.clean(page(width, height, { rgb(245, 190, 200) }, { rgb(150, 130, 170) }), width, height)
        val paper = clean[2 * width + 100]
        val ink = clean[10 * width + 20]
        assertTrue("paper is white, was $paper", paper >= 250)
        assertTrue("ink is dark, was $ink", ink <= 60)
    }

    @Test fun redPenOnPinkPaperStaysDark() {
        val width = 200
        val height = 200
        val clean = InkCleanup.clean(page(width, height, { rgb(245, 190, 200) }, { rgb(200, 40, 50) }), width, height)
        assertTrue(clean[10 * width + 20] <= 60)
    }

    @Test fun aShadowAcrossThePageIsRemoved() {
        val width = 400
        val height = 200
        // Paper brightness falls from 240 on the left to 120 on the right; ink is half the paper.
        fun level(x: Int) = 240 - 120 * x / width
        val clean = InkCleanup.clean(page(width, height, { rgb(level(it), level(it), level(it)) }, { val v = level(it) / 2; rgb(v, v, v) }), width, height)
        for (x in listOf(30, 200, 370)) {
            assertTrue("paper at $x was ${clean[2 * width + x]}", clean[2 * width + x] >= 240)
        }
        assertTrue(clean[10 * width + 368] <= 100)
        assertTrue(clean[10 * width + 20] <= 100)
    }

    @Test fun aBlankPageStaysBlank() {
        val clean = InkCleanup.clean(IntArray(100 * 100) { rgb(230, 228, 225) }, 100, 100)
        assertTrue(clean.all { it >= 250 })
        assertTrue(InkCleanup.rowInk(clean, 100, 100).all { it == 0 })
    }

    @Test fun rowInkShowsTextLinesAndGaps() {
        val width = 200
        val height = 200
        val clean = InkCleanup.clean(page(width, height, { rgb(255, 255, 255) }, { rgb(0, 0, 0) }), width, height)
        val ink = InkCleanup.rowInk(clean, width, height)
        assertTrue(ink[10] > 50)
        assertEquals(0, ink[2])
        assertEquals(0, ink[18])
    }

    @Test fun stripCountFollowsTheShape() {
        assertEquals(1, Bands.count(1600, 900))
        assertEquals(2, Bands.count(1600, 1200))
        assertEquals(3, Bands.count(1200, 1600))
        assertEquals(5, Bands.count(640, 1600))
        assertEquals(Bands.MAX, Bands.count(300, 1600))
        assertEquals(1, Bands.count(0, 0))
    }

    /** Text lines of 14 rows with 6 blank rows between them. */
    private fun lines(height: Int, width: Int = 400) = IntArray(height) { y -> if (y % 20 < 14) width / 3 else 0 }

    @Test fun cutsGoInTheGapsBetweenLines() {
        val ink = lines(600)
        val bands = Bands.split(ink, 400, 3)
        assertEquals(3, bands.size)
        assertEquals(0, bands.first().top)
        assertEquals(600, bands.last().bottom)
        bands.zipWithNext { above, below ->
            assertEquals("strips meet without overlap", above.bottom, below.top)
            assertEquals("the cut row is blank", 0, ink[above.bottom])
            assertFalse(below.overlapsPrevious)
        }
        // Close to an even split.
        assertTrue(Math.abs(bands[0].bottom - 200) <= 20 && Math.abs(bands[1].bottom - 400) <= 20)
    }

    @Test fun withNoGapStripsOverlap() {
        val bands = Bands.split(IntArray(600) { 100 }, 400, 3)
        assertEquals(3, bands.size)
        assertFalse(bands[0].overlapsPrevious)
        bands.zipWithNext { above, below ->
            assertTrue(below.overlapsPrevious)
            assertTrue("overlap of ${above.bottom - below.top}", above.bottom - below.top >= 16)
        }
        assertEquals(600, bands.last().bottom)
    }

    @Test fun aRuledFormStillCountsItsGapsAsBlank() {
        // Two vertical rules add a couple of ink pixels to every row.
        val ink = IntArray(600) { y -> if (y % 20 < 14) 130 else 4 }
        assertTrue(Bands.split(ink, 400, 3).none { it.overlapsPrevious })
    }

    @Test fun aShortPhotoIsOneStrip() {
        assertEquals(listOf(Band(0, 90)), Bands.split(IntArray(90) { 0 }, 400, 3))
        assertEquals(listOf(Band(0, 600)), Bands.split(lines(600), 400, 1))
    }

    private fun line(code: String, fee: String, description: String = "Procedure") = ProcedureLine(code, description, fee)

    @Test fun mergeKeepsEverythingAcrossCleanCuts() {
        val merged = Bands.merge(
            listOf(
                Band(0, 200) to listOf(line("D0120", "70.00"), line("D2391", "180.00")),
                Band(200, 400) to listOf(line("D2391", "180.00"), line("D1110", "120.00")),
                Band(400, 600) to emptyList(),
            ),
        )
        // The same filling on two teeth is two rows on the receipt: both stay.
        assertEquals(listOf("D0120", "D2391", "D2391", "D1110"), merged.map { it.code })
    }

    @Test fun mergeDropsARowReadTwiceInAnOverlap() {
        val merged = Bands.merge(
            listOf(
                Band(0, 220) to listOf(line("D0120", "70.00"), line("D0274", "65.00")),
                Band(180, 420, overlapsPrevious = true) to listOf(line("d 0274", "$65.00"), line("D1110", "120.00")),
                Band(380, 600, overlapsPrevious = true) to listOf(line("D1110", "120.00"), line("D1110", "120.00")),
            ),
        )
        assertEquals(listOf("D0120", "D0274", "D1110", "D1110"), merged.map { ReceiptParser.normalizeCode(it.code) })
    }

    @Test fun mergeOnlyLooksAtTheSeam() {
        val merged = Bands.merge(
            listOf(
                Band(0, 220) to listOf(line("D0120", "70.00"), line("D0274", "65.00"), line("D1110", "120.00")),
                // D0120 was at the top of the strip above, far from the seam: a different row.
                Band(180, 420, overlapsPrevious = true) to listOf(line("D0120", "70.00")),
                // A different fee is a different row too.
                Band(380, 600, overlapsPrevious = true) to listOf(line("D0120", "75.00")),
            ),
        )
        assertEquals(5, merged.size)
    }

    @Test fun cropScalesToTheLargerCopy() {
        assertEquals(CropRect(200, 100, 801, 601), CropRect(100, 50, 400, 300).scaledBy(2.001f))
        assertEquals(CropRect(100, 50, 400, 300), CropRect(100, 50, 400, 300).scaledBy(1f))
    }
}
