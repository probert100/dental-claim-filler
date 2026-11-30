package org.syntheticdreams.dentalclaimfiller.extract

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.syntheticdreams.dentalclaimfiller.data.Claim
import org.syntheticdreams.dentalclaimfiller.data.Dentist
import org.syntheticdreams.dentalclaimfiller.data.FamilyMember
import org.syntheticdreams.dentalclaimfiller.data.Profile
import org.syntheticdreams.dentalclaimfiller.data.ReadBy
import org.syntheticdreams.dentalclaimfiller.data.Relationship
import org.syntheticdreams.dentalclaimfiller.data.Subscriber

class ReceiptToClaimTest {
    private val maple = Dentist(id = "maple", name = "Maple Street Dental", phone = "(503) 555-0142", npi = "1234567893")
    private val lakeside = Dentist(id = "lake", name = "Lakeside Dental", phone = "503-555-0199")
    private val profile = Profile(
        subscriber = Subscriber(firstName = "Jordan", lastName = "Avery", subscriberId = "SAMPLE-48213"),
        family = listOf(
            FamilyMember(id = "sam", firstName = "Sam", lastName = "Avery", relationship = Relationship.Spouse),
            FamilyMember(id = "riley", firstName = "Riley", lastName = "Avery"),
        ),
        dentists = listOf(maple, lakeside),
    )

    @Test fun patientNamesMatchInAnyOrderOrByInitial() {
        assertEquals("sam", ProfileMatch.patient("Sam Avery", profile))
        assertEquals("sam", ProfileMatch.patient("AVERY, SAM", profile))
        assertEquals("riley", ProfileMatch.patient("R. Avery", profile))
        assertEquals(Claim.SUBSCRIBER, ProfileMatch.patient("Jordan Avery", profile))
    }

    @Test fun unclearOrUnknownNamesMatchNoOne() {
        assertNull(ProfileMatch.patient("", profile))
        assertNull(ProfileMatch.patient("Avery", profile))
        assertNull(ProfileMatch.patient("Sam Smith", profile))
        val twoS = profile.copy(family = profile.family + FamilyMember(id = "sky", firstName = "Sky", lastName = "Avery"))
        assertNull(ProfileMatch.patient("S. Avery", twoS))
    }

    @Test fun dentistsMatchByNameOrPhone() {
        assertEquals(maple, ProfileMatch.dentist(Dentist(name = "MAPLE STREET DENTAL, DDS"), profile.dentists))
        assertEquals(lakeside, ProfileMatch.dentist(Dentist(name = "Lake Side Family", phone = "+1 503 555 0199"), profile.dentists))
        assertNull(ProfileMatch.dentist(Dentist(name = "Dental"), profile.dentists))
        assertNull(ProfileMatch.dentist(Dentist(name = "Oak Dental"), profile.dentists))
    }

    private val draft = ReceiptParser.parse(
        ReceiptHeader("11/24/26", "Sam Avery", "Maple Street Dental", "100 Maple St, Portland, OR 97201", "503 555 0142", "", "190.00"),
        ProcedureLines(
            listOf(
                ProcedureLine("D0120", "Periodic exam", "70"),
                ProcedureLine("D1110", "Adult prophy", "$120.00"),
                ProcedureLine("X9", "Parking", "5.00"),
            ),
        ),
    )

    @Test fun buildsADraftClaimFromTheReceipt() {
        val claim = ReceiptToClaim.build("c1", draft, ReadBy.OnDevice, partial = false, profile = profile, nowMillis = 42)
        assertEquals("sam", claim.patientId)
        assertEquals("Sam Avery", claim.patientName)
        assertEquals("11/24/2026", claim.dateOfService)
        assertEquals("maple", claim.dentist.id)
        assertEquals("1234567893", claim.dentist.npi)
        assertEquals(listOf("D0120" to "70.00", "D1110" to "120.00"), claim.lines.map { it.code to it.fee })
        assertEquals(19000L, claim.receipt.totalCents)
        assertEquals(1, claim.receipt.droppedLines)
        assertEquals(ReadBy.OnDevice, claim.readBy)
        assertEquals(42L, claim.createdAtMillis)
        assertNull(claim.form)
    }

    @Test fun aClaimReadFromHandwrittenFeesSaysSo() {
        assertTrue(ReceiptToClaim.build("c1", draft, ReadBy.OnDevice, false, profile, 0, handwrittenFees = true).receipt.handwrittenFees)
        assertTrue(!ReceiptToClaim.build("c1", draft, ReadBy.OnDevice, false, profile, 0).receipt.handwrittenFees)
    }

    @Test fun anUnknownDentistIsTakenFromTheReceipt() {
        val claim = ReceiptToClaim.build("c1", draft, ReadBy.OnDevice, false, profile.copy(dentists = emptyList()), 0)
        assertEquals("Maple Street Dental", claim.dentist.name)
        assertEquals("100 Maple St, Portland, OR 97201", claim.dentist.address)
        assertEquals("", claim.dentist.npi)
        assertTrue(claim.dentist.id != "maple")
    }

    @Test fun withNoFamilyTheSubscriberIsThePatient() {
        val claim = ReceiptToClaim.build("c1", ReceiptDraft.EMPTY, ReadBy.Hand, false, profile.copy(family = emptyList()), 0)
        assertEquals(Claim.SUBSCRIBER, claim.patientId)
        assertEquals("Jordan Avery", claim.patientName)
    }

    @Test fun withFamilyAndNoNameThePatientIsLeftToChoose() {
        val claim = ReceiptToClaim.build("c1", ReceiptDraft.EMPTY, ReadBy.Hand, false, profile, 0)
        assertNull(claim.patientId)
        assertNull(claim.receipt.dentist)
        assertTrue(claim.lines.isEmpty())
    }
}
