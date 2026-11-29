package org.syntheticdreams.dentalclaimfiller.validate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.syntheticdreams.dentalclaimfiller.data.Claim
import org.syntheticdreams.dentalclaimfiller.data.ClaimLine
import org.syntheticdreams.dentalclaimfiller.data.Dentist
import org.syntheticdreams.dentalclaimfiller.data.FamilyMember
import org.syntheticdreams.dentalclaimfiller.data.Profile
import org.syntheticdreams.dentalclaimfiller.data.ReadBy
import org.syntheticdreams.dentalclaimfiller.data.ReceiptFacts
import org.syntheticdreams.dentalclaimfiller.data.Relationship
import org.syntheticdreams.dentalclaimfiller.data.Subscriber
import java.time.LocalDate

class ClaimRulesTest {
    private val today = LocalDate.of(2026, 11, 28)
    private val sam = FamilyMember(id = "sam", firstName = "Sam", lastName = "Avery", relationship = Relationship.Spouse, dateOfBirth = "03/02/1981")
    private val riley = FamilyMember(id = "riley", firstName = "Riley", lastName = "Avery", dateOfBirth = "06/10/2014")
    private val profile = Profile(
        subscriber = Subscriber(firstName = "Jordan", lastName = "Avery", dateOfBirth = "01/15/1980", subscriberId = "SAMPLE-48213"),
        family = listOf(sam, riley),
    )
    private val good = Claim(
        id = "c1",
        patientId = "sam",
        dateOfService = "11/24/2026",
        dentist = Dentist(name = "Maple Street Dental", npi = "1234567893"),
        lines = listOf(
            ClaimLine(id = "l1", code = "D0120", description = "Periodic exam", fee = "70.00"),
            ClaimLine(id = "l2", code = "D1110", description = "Adult prophy", fee = "120.00"),
        ),
        receipt = ReceiptFacts(patientName = "Sam Avery", totalCents = 19000),
    )

    private fun issues(claim: Claim = good, p: Profile = profile, form: Boolean = true) = ClaimRules.check(claim, p, form, today)
    private fun only(claim: Claim = good, p: Profile = profile, form: Boolean = true) = issues(claim, p, form).single()

    @Test fun goodClaimHasNoIssues() {
        assertEquals(emptyList<Issue>(), issues())
    }

    @Test fun npiMustBeTenDigits() {
        val issue = only(good.copy(dentist = good.dentist.copy(npi = "12345678901")))
        assertEquals(Level.Error, issue.level)
        assertEquals(Where.Npi, issue.where)
        assertEquals("11 digits entered. An NPI has exactly 10.", issue.message)
    }

    @Test fun npiIsRequired() {
        assertEquals(Where.Npi, only(good.copy(dentist = good.dentist.copy(npi = ""))).where)
    }

    @Test fun codesMustBeDAndFourDigits() {
        val claim = good.copy(lines = good.lines + ClaimLine(id = "l3", code = "1110", description = "Prophy", fee = "0"))
        val issue = only(claim)
        assertEquals(Where.Line, issue.where)
        assertEquals("l3", issue.lineId)
        assertEquals(Level.Error, issue.level)
    }

    @Test fun lowercaseAndSpacedCodesAreAccepted() {
        assertTrue(issues(good.copy(lines = listOf(ClaimLine(code = "d 0120", description = "Exam", fee = "70")), receipt = ReceiptFacts(patientName = "Sam Avery"))).isEmpty())
    }

    @Test fun eachLineNeedsDescriptionAndFee() {
        val claim = good.copy(lines = listOf(ClaimLine(id = "x", code = "D0120", description = " ", fee = "seventy")), receipt = ReceiptFacts())
        val found = issues(claim)
        assertEquals(2, found.size)
        assertTrue(found.all { it.lineId == "x" && it.level == Level.Error })
    }

    @Test fun atLeastOneLine() {
        val issue = only(good.copy(lines = emptyList(), receipt = ReceiptFacts(patientName = "Sam Avery")))
        assertEquals(Where.Lines, issue.where)
        assertEquals(Level.Error, issue.level)
    }

    @Test fun atMostTenLines() {
        val lines = (1..11).map { ClaimLine(code = "D%04d".format(it), description = "Row $it", fee = "1.00") }
        val issue = only(good.copy(lines = lines, receipt = ReceiptFacts(patientName = "Sam Avery")))
        assertEquals(Where.Lines, issue.where)
        assertTrue(issue.message.contains("Remove 1"))
    }

    @Test fun tenLinesAreFine() {
        val lines = (1..10).map { ClaimLine(code = "D%04d".format(it), description = "Row $it", fee = "1.00") }
        assertTrue(issues(good.copy(lines = lines, receipt = ReceiptFacts(patientName = "Sam Avery"))).isEmpty())
    }

    @Test fun dateOfServiceMustBeValidAndNotInTheFuture() {
        assertEquals("This date is in the future.", only(good.copy(dateOfService = "11/29/2026")).message)
        assertEquals("Use MM/DD/YYYY.", only(good.copy(dateOfService = "11/2")).message)
        assertEquals(Where.Date, only(good.copy(dateOfService = "")).where)
        assertTrue(issues(good.copy(dateOfService = "11/28/2026")).isEmpty())
    }

    @Test fun selfOnlyWhenThePatientIsTheSubscriber() {
        val issue = only(good.copy(patientId = Claim.SUBSCRIBER))
        assertEquals(Level.Error, issue.level)
        assertEquals("Box 18 says Self, but Sam Avery is not the subscriber.", issue.message)
        assertEquals(Fix.ChoosePatient("sam"), issue.fix)
    }

    @Test fun subscriberAsPatientIsFineWhenTheReceiptNamesThem() {
        assertTrue(issues(good.copy(patientId = Claim.SUBSCRIBER, receipt = ReceiptFacts(patientName = "Jordan Avery", totalCents = 19000))).isEmpty())
    }

    @Test fun anotherFamilyMemberThanTheReceiptIsAWarning() {
        val issue = only(good.copy(patientId = "riley"))
        assertEquals(Level.Warning, issue.level)
        assertEquals(Fix.ChoosePatient("sam"), issue.fix)
    }

    @Test fun patientMustBeChosenAndStillExist() {
        assertEquals(Where.Patient, only(good.copy(patientId = null)).where)
        assertEquals(Where.Patient, only(good.copy(patientId = "gone", receipt = ReceiptFacts())).where)
    }

    @Test fun missingBirthDateIsAWarning() {
        val p = profile.copy(family = listOf(sam.copy(dateOfBirth = ""), riley))
        val issue = only(p = p)
        assertEquals(Level.Warning, issue.level)
        assertEquals(Fix.OpenProfile, issue.fix)
    }

    @Test fun feesNotAddingUpIsAWarningOnly() {
        val issue = only(good.copy(receipt = good.receipt.copy(totalCents = 20000)))
        assertEquals(Level.Warning, issue.level)
        assertEquals(Where.Total, issue.where)
        assertEquals("These add up to $190.00, but the receipt total reads $200.00.", issue.message)
        assertEquals(0, ClaimRules.errorCount(listOf(issue)))
    }

    @Test fun oneLineRepeatedUnderSequentialCodesLooksMisread() {
        // What Gemini Nano returned for a sideways photo: made-up codes, one description and fee.
        val made = (1..5).map { ClaimLine(id = "r$it", code = "D11${it}0", description = "Composite Fillings", fee = "150") }
        val claim = good.copy(lines = made, readBy = ReadBy.OnDevice, receipt = good.receipt.copy(totalCents = 75000))
        val issue = only(claim)
        assertEquals(Where.Read, issue.where)
        assertEquals(Level.Warning, issue.level)
        assertEquals(Fix.ReadAgain, issue.fix)
        // Typed by hand: the user wrote them, so no reading warning.
        assertTrue(issues(claim.copy(readBy = ReadBy.Hand)).none { it.where == Where.Read })
    }

    @Test fun codesCountingUpInEqualStepsLookMisread() {
        // Upright, Nano read the printed row names but numbered them itself.
        val names = listOf("Initial Exam", "Periodic Exam", "Emergency Exam", "Radiography")
        val made = names.mapIndexed { i, n -> ClaimLine(id = "m$i", code = "D15${i + 1}0", description = n, fee = "70") }
        val claim = good.copy(lines = made, readBy = ReadBy.OnDevice, receipt = good.receipt.copy(totalCents = 28000))
        assertEquals(Fix.ReadAgain, only(claim).fix)
        // Three in a row is not enough: D0210, D0220, D0230 can all be real.
        val three = listOf("D0120", "D0210", "D0220", "D0230").mapIndexed { i, c -> ClaimLine(id = "t$i", code = c, description = "Row $i", fee = "${50 + i}") }
        val real = good.copy(lines = three, readBy = ReadBy.OnDevice, receipt = good.receipt.copy(totalCents = 20600))
        assertEquals(emptyList<Issue>(), issues(real))
    }

    @Test fun oneCodeOnSeveralTeethIsNotMisread() {
        val fillings = (1..4).map { ClaimLine(id = "f$it", code = "D2391", description = "Resin filling", fee = "150") }
        val claim = good.copy(lines = fillings, readBy = ReadBy.OnDevice, receipt = good.receipt.copy(totalCents = 60000))
        assertEquals(emptyList<Issue>(), issues(claim))
    }

    @Test fun dateOverAYearAgoIsAWarning() {
        val issue = only(good.copy(dateOfService = "10/20/2010"))
        assertEquals(Where.Date, issue.where)
        assertEquals(Level.Warning, issue.level)
        assertEquals(emptyList<Issue>(), issues(good.copy(dateOfService = "11/29/2025")))
    }

    @Test fun npiWithAWrongCheckDigitIsAnError() {
        val issue = only(good.copy(dentist = good.dentist.copy(npi = "1111111111")))
        assertEquals(Where.Npi, issue.where)
        assertEquals(Level.Error, issue.level)
    }

    @Test fun profileAndFormAreNeeded() {
        val found = issues(p = Profile(family = profile.family), form = false)
        assertEquals(3, found.count { it.fix == Fix.OpenProfile && it.level == Level.Error })
    }
}
