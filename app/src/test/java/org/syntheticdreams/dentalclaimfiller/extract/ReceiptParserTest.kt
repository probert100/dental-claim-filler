package org.syntheticdreams.dentalclaimfiller.extract

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Fixtures use the fictional Avery family and Maple Street Dental only.
class ReceiptParserTest {

    private val header = ReceiptHeader(
        dateOfService = "11/03/2026",
        patientName = "Jordan Avery",
        dentistName = "Maple Street Dental",
        dentistAddress = "120 Maple Street, Springfield, IL 62701",
        dentistPhone = "(217) 555-0142",
        dentistLicense = "",
        totalCharged = "$245.00",
    )

    private fun lines(vararg l: ProcedureLine) = ProcedureLines(l.toList())

    @Test fun normalizeCode_acceptsCleanCode() = assertEquals("D1110", ReceiptParser.normalizeCode("D1110"))
    @Test fun normalizeCode_fixesCaseAndSpaces() = assertEquals("D0120", ReceiptParser.normalizeCode(" d 0120 "))
    @Test fun normalizeCode_removesDash() = assertEquals("D0274", ReceiptParser.normalizeCode("D-0274"))
    @Test fun normalizeCode_rejectsThreeDigits() = assertNull(ReceiptParser.normalizeCode("D111"))
    @Test fun normalizeCode_rejectsFiveDigits() = assertNull(ReceiptParser.normalizeCode("D11100"))
    @Test fun normalizeCode_rejectsOtherLetter() = assertNull(ReceiptParser.normalizeCode("X1110"))
    @Test fun normalizeCode_rejectsLetterOForZero() = assertNull(ReceiptParser.normalizeCode("D11O0"))
    @Test fun normalizeCode_rejectsEmpty() = assertNull(ReceiptParser.normalizeCode(""))

    @Test fun parseCents_plain() = assertEquals(9500L, ReceiptParser.parseCents("95.00"))
    @Test fun parseCents_noDecimals() = assertEquals(9500L, ReceiptParser.parseCents("95"))
    @Test fun parseCents_oneDecimal() = assertEquals(9550L, ReceiptParser.parseCents("95.5"))
    @Test fun parseCents_dollarAndComma() = assertEquals(123450L, ReceiptParser.parseCents("$1,234.50"))
    @Test fun parseCents_spaceAfterDollar() = assertEquals(4000L, ReceiptParser.parseCents("$ 40"))
    @Test fun parseCents_roundsThirdDecimal() = assertEquals(1001L, ReceiptParser.parseCents("10.005"))
    @Test fun parseCents_rejectsText() = assertNull(ReceiptParser.parseCents("ninety"))
    @Test fun parseCents_rejectsNegative() = assertNull(ReceiptParser.parseCents("-5.00"))
    @Test fun parseCents_rejectsTwoDots() = assertNull(ReceiptParser.parseCents("1.2.3"))
    @Test fun parseCents_rejectsEmpty() = assertNull(ReceiptParser.parseCents("  "))
    @Test fun parseCents_rejectsLoneDot() = assertNull(ReceiptParser.parseCents("."))

    @Test fun formatCents() = assertEquals("245.00", ReceiptParser.formatCents(24500))
    @Test fun formatCents_small() = assertEquals("0.05", ReceiptParser.formatCents(5))

    @Test fun normalizeDate_keepsCorrectFormat() = assertEquals("11/03/2026", ReceiptParser.normalizeDate("11/03/2026"))
    @Test fun normalizeDate_padsSingleDigits() = assertEquals("01/05/2026", ReceiptParser.normalizeDate("1/5/2026"))
    @Test fun normalizeDate_twoDigitYear() = assertEquals("11/03/2026", ReceiptParser.normalizeDate("11/3/26"))
    @Test fun normalizeDate_dashes() = assertEquals("11/03/2026", ReceiptParser.normalizeDate("11-03-2026"))
    @Test fun normalizeDate_leavesInvalidMonth() = assertEquals("13/03/2026", ReceiptParser.normalizeDate("13/03/2026"))
    @Test fun normalizeDate_leavesWords() = assertEquals("Nov 3, 2026", ReceiptParser.normalizeDate(" Nov 3, 2026 "))

    @Test fun parse_matchingTotals() {
        val draft = ReceiptParser.parse(
            header,
            lines(
                ProcedureLine("D0120", "Periodic oral evaluation", "65.00"),
                ProcedureLine("D1110", "Prophylaxis - adult", "$110.00"),
                ProcedureLine("D0274", "Bitewings - four films", "70"),
            ),
        )
        assertEquals(3, draft.lines.size)
        assertEquals(0, draft.droppedLineCount)
        assertEquals(24500L, draft.totalChargedCents)
        assertEquals(24500L, draft.linesTotalCents)
        assertFalse(draft.totalMismatch)
        assertEquals("Maple Street Dental", draft.dentistName)
    }

    @Test fun parse_dropsBadCodesAndCountsThem() {
        val draft = ReceiptParser.parse(
            header,
            lines(
                ProcedureLine("D0120", "Periodic oral evaluation", "65.00"),
                ProcedureLine("1110", "Prophylaxis - adult", "110.00"),
                ProcedureLine("", "Bitewings", "70.00"),
            ),
        )
        assertEquals(listOf("D0120"), draft.lines.map { it.code })
        assertEquals(2, draft.droppedLineCount)
    }

    @Test fun parse_flagsMismatchWithoutFixingIt() {
        val draft = ReceiptParser.parse(header, lines(ProcedureLine("D0120", "Periodic oral evaluation", "65.00")))
        assertTrue(draft.totalMismatch)
        assertEquals(24500L, draft.totalChargedCents)
        assertEquals(6500L, draft.linesTotalCents)
    }

    @Test fun parse_unreadableFeeMeansNoLineTotalAndNoMismatch() {
        val draft = ReceiptParser.parse(header, lines(ProcedureLine("D0120", "Periodic oral evaluation", "sixty")))
        assertNull(draft.lines.single().feeCents)
        assertEquals("sixty", draft.lines.single().feeText)
        assertNull(draft.linesTotalCents)
        assertFalse(draft.totalMismatch)
    }

    @Test fun parse_nothingExtractedGivesEmptyDraft() {
        val draft = ReceiptParser.parse(null, null)
        assertEquals(ReceiptDraft.EMPTY, draft)
        assertFalse(draft.totalMismatch)
    }

    @Test fun parse_trimsAndNormalizesHeader() {
        val draft = ReceiptParser.parse(header.copy(dateOfService = "11/3/26", patientName = "  Jordan Avery "), null)
        assertEquals("11/03/2026", draft.dateOfService)
        assertEquals("Jordan Avery", draft.patientName)
        assertTrue(draft.lines.isEmpty())
    }
}
