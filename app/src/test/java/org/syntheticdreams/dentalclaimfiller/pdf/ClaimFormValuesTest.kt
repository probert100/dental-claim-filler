package org.syntheticdreams.dentalclaimfiller.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.syntheticdreams.dentalclaimfiller.data.Address
import org.syntheticdreams.dentalclaimfiller.data.Dentist
import org.syntheticdreams.dentalclaimfiller.data.FamilyMember
import org.syntheticdreams.dentalclaimfiller.data.Gender
import org.syntheticdreams.dentalclaimfiller.data.Relationship
import org.syntheticdreams.dentalclaimfiller.data.Subscriber
import java.io.File

/** Fixtures are the fictional Avery family from docs/DESIGN.md. Test rows use made-up codes. */
class ClaimFormValuesTest {
    private val asset = File("src/main/assets/claim-form-mapping.json")
    private val mapping = FormMapping.parse(asset.readText())

    private val jordan = Subscriber(
        firstName = "Jordan", lastName = "Avery", dateOfBirth = "01/15/1980", gender = Gender.U,
        subscriberId = "SAMPLE-48213", groupNumber = "00000", employer = "Example Co.",
        address = Address("12 Example Lane", "Portland", "OR", "97201"),
    )
    private val sam = FamilyMember(id = "f1", firstName = "Sam", lastName = "Avery", relationship = Relationship.Spouse, dateOfBirth = "03/22/1982", gender = Gender.F)
    private val maple = Dentist(name = "Maple Street Dental", address = "400 Maple St, Portland, OR 97202", phone = "503-555-0142", license = "TEST-1", npi = "123 456 7890")

    private fun input(patient: FamilyMember? = sam, lines: Int = 2) = ClaimFormInput(
        subscriber = jordan,
        patient = patient,
        dentist = maple,
        dateOfService = "11/24/2026",
        lines = (1..lines).map { FormLine(code = "D99%02d".format(it), description = "Test row $it", feeCents = 1_000L * it) },
        totalCents = (1..lines).sumOf { 1_000L * it },
    )

    private fun List<FieldFill>.value(name: String): FillValue = single { it.pdfName == name }.value
    private fun List<FieldFill>.textOf(name: String) = (value(name) as FillValue.Text).text
    private fun List<FieldFill>.isChecked(name: String) = (value(name) as FillValue.Check).on

    @Test fun bundledAssetMatchesTheDocsCopy() {
        assertEquals(File("../docs/claim-form-mapping.json").readText(), asset.readText())
    }

    @Test fun mappingKnowsAllFieldsOfThe2019Form() {
        assertEquals(202, mapping.allPdfNames.size)
        assertEquals(10, mapping.procedureRows)
        assertEquals("29 Procedure Code7", mapping.name("procedures[n].code", 7))
        assertEquals("Check Box 14 U", mapping.options("subscriber.gender")["U"])
    }

    @Test fun subscriberBoxes() {
        val fills = ClaimFormValues.build(input(), mapping)
        assertEquals(
            "Avery, Jordan\n12 Example Lane\nPortland, OR 97201",
            fills.textOf("12 PolicyholderSubscriber Name Last First Middle Initial Suffix Address City State Zip Code"),
        )
        assertEquals("01/15/1980", fills.textOf("13 Date of Birth MMDDCCYY"))
        assertTrue(fills.isChecked("Check Box 14 U"))
        assertFalse(fills.isChecked("Check Box 14 M"))
        assertEquals("SAMPLE-48213", fills.textOf("15 PolicyholderSubscriber ID (Assigned by Plan)"))
        assertEquals("00000", fills.textOf("16 Plan/Group Number"))
        assertEquals("Example Co.", fills.textOf("17 Employer Name"))
    }

    @Test fun familyMemberPatientUsesTheirDetailsAndTheSubscribersAddress() {
        val fills = ClaimFormValues.build(input(patient = sam), mapping)
        assertTrue(fills.isChecked("Check Box 18 Spouse"))
        assertFalse(fills.isChecked("Check Box 18 Self"))
        assertEquals(
            "Avery, Sam\n12 Example Lane\nPortland, OR 97201",
            fills.textOf("20 Name (Last, First Middle, Initial, Suffix), Address City State Zip Code"),
        )
        assertEquals("03/22/1982", fills.textOf("21 Date of Birth (MM/DD/CC/YY)"))
        assertTrue(fills.isChecked("Check Box 22 F"))
    }

    @Test fun subscriberAsPatientChecksSelf() {
        val fills = ClaimFormValues.build(input(patient = null), mapping)
        assertTrue(fills.isChecked("Check Box 18 Self"))
        assertEquals("01/15/1980", fills.textOf("21 Date of Birth (MM/DD/CC/YY)"))
        assertTrue(fills.isChecked("Check Box 22 U"))
    }

    @Test fun dependentChildMapsToItsBox() {
        val riley = sam.copy(relationship = Relationship.DependentChild)
        assertTrue(ClaimFormValues.build(input(patient = riley), mapping).isChecked("Check Box 18 Dependent Child"))
    }

    @Test fun procedureRowsAreFilledAndTheRestCleared() {
        val fills = ClaimFormValues.build(input(lines = 2), mapping)
        assertEquals("11/24/2026", fills.textOf("24 Procedure Date MMDDCCYY1"))
        assertEquals("D9902", fills.textOf("29 Procedure Code2"))
        assertEquals("Test row 2", fills.textOf("30 Description2"))
        assertEquals("20.00", fills.textOf("31 Fee2"))
        assertEquals("", fills.textOf("24 Procedure Date MMDDCCYY3"))
        assertEquals("", fills.textOf("29 Procedure Code10"))
        assertEquals("30.00", fills.textOf("32 Total Fee"))
    }

    @Test fun allTenRowsFill() {
        val fills = ClaimFormValues.build(input(lines = 10), mapping)
        (1..10).forEach { assertEquals("D99%02d".format(it), fills.textOf("29 Procedure Code$it")) }
        assertEquals("550.00", fills.textOf("32 Total Fee"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun elevenLinesAreRejected() {
        ClaimFormValues.build(input(lines = 11), mapping)
    }

    @Test(expected = IllegalArgumentException::class)
    fun noLinesAreRejected() {
        ClaimFormValues.build(input(lines = 0), mapping)
    }

    @Test fun autoEnforcedBoxes() {
        val fills = ClaimFormValues.build(input(), mapping)
        assertTrue(fills.isChecked("Check Box 1 Statement of Actual Services"))
        assertFalse(fills.isChecked("Check Box 1 Request for Predetermination/Preauthorization"))
        assertFalse(fills.isChecked("Check Box4"))
        assertFalse(fills.isChecked("Check Box 10 Self"))
        assertEquals("11", fills.textOf("38 Place of Treatment"))
        assertEquals("Y", fills.textOf("39 Y or N"))
        assertTrue(fills.isChecked("Check Box 40 No (skip 41-42)"))
        assertFalse(fills.isChecked("Check Box 45 Auto accident"))
        listOf("48 Name Address City State Zip Code", "49 NPI", "51 SSN or TIN", "52a Additional Provider ID")
            .forEach { assertEquals(it, "", fills.textOf(it)) }
    }

    @Test fun payerBoxIsLeftAlone() {
        val names = ClaimFormValues.build(input(), mapping).map { it.pdfName }
        assertFalse("Address List" in names)
        assertFalse("deltadentaladdress" in names)
    }

    @Test fun treatingDentistBoxes() {
        val fills = ClaimFormValues.build(input(), mapping)
        assertEquals("1234567890", fills.textOf("54 NPI"))
        assertEquals("TEST-1", fills.textOf("55 License Number"))
        assertEquals("400 Maple St, Portland, OR 97202", fills.textOf("56 - Treating Dentist Address, City, State, Zip Code"))
        assertEquals("503-555-0142", fills.textOf("57. Phone Number"))
    }

    @Test fun everyFillTargetsAKnownFieldOnce() {
        val names = ClaimFormValues.build(input(lines = 10), mapping).map { it.pdfName }
        assertEquals(names.size, names.toSet().size)
        assertTrue(mapping.allPdfNames.containsAll(names))
    }

    @Test fun filledBoxCountCountsBoxesNotFields() {
        val fills = ClaimFormValues.build(input(lines = 2), mapping)
        // 1, 12-18, 20-22, 24, 29-32, 38-40, 54-57 = 1+6+1+3+1+4+3+4 = 23
        assertEquals(23, ClaimFormValues.filledBoxCount(fills))
    }

    @Test fun nameAndAddressSkipsBlankParts() {
        assertEquals("Avery, Jordan", ClaimFormValues.nameAndAddress("Avery", "Jordan", Address()))
        assertEquals("Avery\nPortland, OR", ClaimFormValues.nameAndAddress("Avery", "", Address(city = "Portland", state = "OR")))
    }
}
