package org.syntheticdreams.dentalclaimfiller.pdf

import org.junit.Assert.assertEquals
import org.junit.Test

class FitTextTest {
    @Test fun multilineKeepsLines() {
        assertEquals("Avery, Jordan\n12 Example Lane", PdfForms.fitText("Avery, Jordan\n12 Example Lane", multiline = true, maxLen = 0))
    }

    @Test fun singleLineJoinsLinesWithCommas() {
        assertEquals("Avery, Jordan, 12 Example Lane", PdfForms.fitText("Avery, Jordan\n12 Example Lane\n", multiline = false, maxLen = 0))
    }

    @Test fun accentsAreKeptOrStrippedToFitHelvetica() {
        // é and ó are in Latin-1 and stay; ź and ő lose their mark; ł has no base letter, so "?".
        assertEquals("José", PdfForms.fitText("José", multiline = false, maxLen = 0))
        assertEquals("?ódz Gyor", PdfForms.fitText("Łódź Győr", multiline = false, maxLen = 0))
        assertEquals("?", PdfForms.fitText("ł", multiline = false, maxLen = 0))
        assertEquals("??", PdfForms.fitText("日本", multiline = false, maxLen = 0))
    }

    @Test fun maxLenTrims() {
        assertEquals("11", PdfForms.fitText("110", multiline = false, maxLen = 2))
        assertEquals("Y", PdfForms.fitText("Y", multiline = false, maxLen = 1))
    }
}
