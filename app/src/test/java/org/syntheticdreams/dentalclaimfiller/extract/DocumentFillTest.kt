package org.syntheticdreams.dentalclaimfiller.extract

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.syntheticdreams.dentalclaimfiller.data.Address
import org.syntheticdreams.dentalclaimfiller.data.FamilyMember
import org.syntheticdreams.dentalclaimfiller.data.Gender
import org.syntheticdreams.dentalclaimfiller.data.Relationship
import org.syntheticdreams.dentalclaimfiller.data.Subscriber
import java.time.LocalDate

/** All values are the fictional Avery family. */
class DocumentFillTest {
    private val today = LocalDate.of(2026, 11, 29)

    private fun license(
        first: String = "JORDAN", last: String = "AVERY", dob: String = "01/15/1980", sex: String = "F",
        street: String = "123 MAPLE ST", city: String = "PORTLAND", state: String = "OR", zip: String = "97201",
    ) = DriverLicense(
        lastName = last, firstName = first, dateOfBirth = dob, sex = sex,
        street = street, city = city, state = state, zip = zip,
    )

    @Test fun cardFillsNameIdsAndEmployer() {
        val card = InsuranceCard("JORDAN", "AVERY", "sample 48213", " 00000 ", "Example Co.")
        val filled = DocumentFill.subscriberFromCard(Subscriber(), card)
        assertEquals("Jordan", filled.value.firstName)
        assertEquals("Avery", filled.value.lastName)
        assertEquals("SAMPLE48213", filled.value.subscriberId)
        assertEquals("00000", filled.value.groupNumber)
        assertEquals("Example Co.", filled.value.employer)
        assertEquals(
            listOf(DetailField.Name, DetailField.SubscriberId, DetailField.GroupNumber, DetailField.Employer),
            filled.fields,
        )
    }

    @Test fun cardKeepsTypedValuesWhenItHasNothing() {
        val typed = Subscriber(firstName = "Jordan", lastName = "Avery", groupNumber = "00000", employer = "Example Co.")
        val card = InsuranceCard("", "AVERY", "SAMPLE-48213", "N/A", "none")
        val filled = DocumentFill.subscriberFromCard(typed, card)
        assertEquals(typed.copy(subscriberId = "SAMPLE-48213"), filled.value)
        assertEquals(listOf(DetailField.SubscriberId), filled.fields)
    }

    @Test fun licenseFillsPersonAndAddress() {
        val filled = DocumentFill.subscriberFromLicense(Subscriber(subscriberId = "SAMPLE-48213"), license(), today)
        val s = filled.value
        assertEquals("Jordan Avery", s.fullName)
        assertEquals("01151980", s.dateOfBirth)
        assertEquals(Gender.F, s.gender)
        assertEquals(Address("123 Maple St", "Portland", "OR", "97201"), s.address)
        assertEquals("SAMPLE-48213", s.subscriberId)
        assertEquals(listOf(DetailField.Name, DetailField.DateOfBirth, DetailField.Gender, DetailField.Address), filled.fields)
    }

    @Test fun licenseValuesThatFailTheChecksAreLeftOut() {
        val typed = Subscriber(dateOfBirth = "01151980", address = Address("1 Elm St", "Salem", "OR", "97301"))
        val filled = DocumentFill.subscriberFromLicense(
            typed,
            license(dob = "13/45/1980", sex = "?", street = "", city = "", state = "Oregon", zip = "9720"),
            today,
        )
        assertEquals("01151980", filled.value.dateOfBirth)
        assertNull(filled.value.gender)
        assertEquals(typed.address, filled.value.address)
        assertEquals(listOf(DetailField.Name), filled.fields)
    }

    @Test fun futureBirthDatesAreRejected() {
        assertNull(DocumentFill.dateDigits("01/15/2027", today))
        assertEquals("03042015", DocumentFill.dateDigits("3-4-2015", today))
    }

    @Test fun xOnALicenseBecomesUnknownOnTheForm() {
        assertEquals(Gender.U, DocumentFill.gender("X"))
        assertEquals(Gender.M, DocumentFill.gender("male"))
    }

    @Test fun namesInCapitalsAreTitleCased() {
        assertEquals("O'Neil-Smith", DocumentFill.name("O'NEIL-SMITH"))
        assertEquals("Mary Ann", DocumentFill.name("  MARY   ANN, "))
        assertEquals("McAvery", DocumentFill.name("McAvery"))
        assertEquals("", DocumentFill.name("N/A"))
        assertEquals("", DocumentFill.name("12345"))
    }

    @Test fun licenseFillsAFamilyMemberButNotTheRelationship() {
        val member = FamilyMember(id = "m1", relationship = Relationship.Spouse)
        val filled = DocumentFill.memberFromLicense(member, license(first = "SAM", sex = "M", dob = "06/02/1982"), today)
        assertEquals(FamilyMember("m1", "Sam", "Avery", Relationship.Spouse, "06021982", Gender.M), filled.value)
    }
}
