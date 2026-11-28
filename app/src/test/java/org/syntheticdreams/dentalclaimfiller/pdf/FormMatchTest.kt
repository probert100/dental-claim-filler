package org.syntheticdreams.dentalclaimfiller.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class FormMatchTest {
    private val unmatched = mapOf(
        "32 Total Fee" to FieldKind.Text,
        "Check Box 22 M" to FieldKind.Checkbox,
        "38 Place of Treatment" to FieldKind.Text,
    )
    private val candidates = mapOf(
        "TotalFee" to FieldKind.Text,
        "PatientMale" to FieldKind.Checkbox,
        "PlaceOfTreatment" to FieldKind.Text,
        "Remarks" to FieldKind.Text,
    )

    @Test fun promptListsBothSidesWithTypesAndNothingElse() {
        val prompt = FormMatch.prompt(unmatched, candidates)
        assertTrue(prompt.contains("32 Total Fee | text"))
        assertTrue(prompt.contains("Check Box 22 M | checkbox"))
        assertTrue(prompt.contains("PatientMale | checkbox"))
        assertTrue(prompt.indexOf("List A:") < prompt.indexOf("List B:"))
    }

    @Test fun acceptKeepsValidPairs() {
        val answer = FormFieldMatches(
            listOf(
                FieldMatch("32 Total Fee", "TotalFee"),
                FieldMatch("Check Box 22 M", "PatientMale"),
            ),
        )
        assertEquals(
            mapOf("32 Total Fee" to "TotalFee", "Check Box 22 M" to "PatientMale"),
            FormMatch.accept(answer, unmatched, candidates),
        )
    }

    @Test fun acceptDropsInventedNamesTypeMismatchesAndReuse() {
        val answer = FormFieldMatches(
            listOf(
                FieldMatch("32 Total Fee", "NotOnTheForm"),
                FieldMatch("Made up", "Remarks"),
                FieldMatch("Check Box 22 M", "Remarks"),
                FieldMatch("38 Place of Treatment", "PlaceOfTreatment"),
                FieldMatch("32 Total Fee", "PlaceOfTreatment"),
                FieldMatch("38 Place of Treatment", "TotalFee"),
            ),
        )
        assertEquals(mapOf("38 Place of Treatment" to "PlaceOfTreatment"), FormMatch.accept(answer, unmatched, candidates))
    }

    @Test fun formKeyIgnoresOrderButNotNames() {
        val a = FormMatch.formKey(setOf("A", "B", "C"))
        assertEquals(a, FormMatch.formKey(linkedSetOf("C", "A", "B")))
        assertNotEquals(a, FormMatch.formKey(setOf("A", "B", "D")))
        assertEquals(24, a.length)
    }

    @Test fun mappingKindsCoverEveryMappedName() {
        val mapping = FormMapping.parse(File("../docs/claim-form-mapping.json").readText())
        assertEquals(mapping.allPdfNames, mapping.allPdfKinds.keys)
        assertEquals(FieldKind.Checkbox, mapping.allPdfKinds["Check Box 22 M"])
        assertEquals(FieldKind.Text, mapping.allPdfKinds["32 Total Fee"])
        assertEquals(FieldKind.Text, mapping.allPdfKinds["31 Fee10"])
        assertFalse(mapping.allPdfKinds.values.all { it == FieldKind.Text })
    }
}
