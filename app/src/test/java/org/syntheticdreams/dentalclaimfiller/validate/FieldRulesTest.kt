package org.syntheticdreams.dentalclaimfiller.validate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class FieldRulesTest {
    private val today = LocalDate.of(2026, 11, 27)

    @Test fun blankValuesPass() {
        assertNull(FieldRules.pastDate("", today))
        assertNull(FieldRules.state(" "))
        assertNull(FieldRules.zip(""))
        assertNull(FieldRules.npi(""))
    }

    @Test fun pastDateAcceptsARealPastDate() {
        assertNull(FieldRules.pastDate("01/15/1980", today))
        assertNull(FieldRules.pastDate("11/27/2026", today))
    }

    @Test fun pastDateRejectsWrongShape() {
        assertEquals("Use MM/DD/YYYY.", FieldRules.pastDate("1/15/1980", today))
        assertEquals("Use MM/DD/YYYY.", FieldRules.pastDate("01/15", today))
        assertEquals("Use MM/DD/YYYY.", FieldRules.pastDate("1980-01-15", today))
    }

    @Test fun pastDateRejectsImpossibleDates() {
        assertEquals("02/30/1980 is not a real date.", FieldRules.pastDate("02/30/1980", today))
        assertEquals("13/01/1980 is not a real date.", FieldRules.pastDate("13/01/1980", today))
        assertNull(FieldRules.pastDate("02/29/2024", today))
        assertNotNull(FieldRules.pastDate("02/29/2025", today))
    }

    @Test fun pastDateRejectsFutureAndAncientYears() {
        assertEquals("This date is in the future.", FieldRules.pastDate("11/28/2026", today))
        assertEquals("Check the year.", FieldRules.pastDate("01/01/1890", today))
    }

    @Test fun stateNeedsTwoLetters() {
        assertNull(FieldRules.state("OR"))
        assertNull(FieldRules.state("or"))
        assertNotNull(FieldRules.state("Oregon"))
        assertNotNull(FieldRules.state("O1"))
    }

    @Test fun zipAcceptsFiveOrNineDigits() {
        assertNull(FieldRules.zip("97201"))
        assertNull(FieldRules.zip("97201-1234"))
        assertNotNull(FieldRules.zip("9720"))
        assertNotNull(FieldRules.zip("972011234"))
        assertNotNull(FieldRules.zip("ABCDE"))
    }

    @Test fun npiNeedsExactlyTenDigits() {
        assertNull(FieldRules.npi("1234567893"))
        assertNull(FieldRules.npi("123 456 7893"))
        // The last digit is a check digit, so a typo or a made-up number is caught.
        assertEquals("This is not a valid NPI. Check the digits with the dentist's office.", FieldRules.npi("1234567890"))
        assertEquals("This is not a valid NPI. Check the digits with the dentist's office.", FieldRules.npi("1111111111"))
        assertEquals("11 digits entered. An NPI has exactly 10.", FieldRules.npi("12345678901"))
        assertEquals("1 digit entered. An NPI has exactly 10.", FieldRules.npi("1"))
        assertEquals("An NPI has digits only.", FieldRules.npi("12345A7890"))
    }
}

class DateTextTest {
    @Test fun formatInsertsSlashesOnlyBeforeAFollowingDigit() {
        assertEquals("", DateText.format(""))
        assertEquals("0", DateText.format("0"))
        assertEquals("01", DateText.format("01"))
        assertEquals("01/1", DateText.format("011"))
        assertEquals("01/15", DateText.format("0115"))
        assertEquals("01/15/1", DateText.format("01151"))
        assertEquals("01/15/1980", DateText.format("01151980"))
    }

    @Test fun digitsOfStripsSlashesAndCapsLength() {
        assertEquals("01151980", DateText.digitsOf("01/15/1980"))
        assertEquals("01151980", DateText.digitsOf("01/15/19801"))
        assertEquals("", DateText.digitsOf("ab"))
    }

    @Test fun offsetsMapBothWays() {
        // "01/15/1980": digit offsets 0..8 map to 0,1,2,4,5,7,8,9,10.
        val expected = listOf(0, 1, 2, 4, 5, 7, 8, 9, 10)
        expected.forEachIndexed { original, transformed ->
            assertEquals(transformed, DateText.originalToTransformed(original, 8))
            assertEquals(original, DateText.transformedToOriginal(transformed, 8))
        }
        // A cursor right after a slash belongs to the digit after it.
        assertEquals(2, DateText.transformedToOriginal(3, 8))
    }

    @Test fun offsetsStayInsideShortText() {
        // "01/1" (3 digits): the end of the text is offset 4.
        assertEquals(4, DateText.originalToTransformed(3, 3))
        assertEquals(2, DateText.originalToTransformed(2, 3))
        assertEquals(3, DateText.transformedToOriginal(4, 3))
        assertEquals(2, DateText.originalToTransformed(2, 2))
        assertEquals(0, DateText.originalToTransformed(0, 0))
    }
}
