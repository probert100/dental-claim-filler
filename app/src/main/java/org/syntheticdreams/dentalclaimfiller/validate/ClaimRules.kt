package org.syntheticdreams.dentalclaimfiller.validate

import org.syntheticdreams.dentalclaimfiller.data.Claim
import org.syntheticdreams.dentalclaimfiller.data.DisplayText
import org.syntheticdreams.dentalclaimfiller.data.Profile
import org.syntheticdreams.dentalclaimfiller.extract.ProfileMatch
import java.time.LocalDate

/** Errors block making the PDF; warnings are shown but do not. */
enum class Level { Error, Warning }

/** Where the review screen shows an issue. Field issues sit under their field; the rest are banners. */
enum class Where { Profile, Form, Patient, Relationship, Date, Npi, Lines, Line, Total }

/** A one-tap fix offered next to an issue. */
sealed interface Fix {
    data class ChoosePatient(val patientId: String) : Fix
    data object OpenProfile : Fix
}

data class Issue(
    val level: Level,
    val where: Where,
    val message: String,
    /** For [Where.Line]: which line. */
    val lineId: String? = null,
    val fix: Fix? = null,
)

/**
 * The claim rules from HANDOFF section 7 that need the user's attention. The rules that are
 * enforced automatically (boxes 1, 4 to 11, 38, 45 to 52a) live in pdf/ClaimFormValues.
 * Pure Kotlin; every rule is unit tested.
 */
object ClaimRules {
    const val MAX_LINES = 10

    fun check(claim: Claim, profile: Profile, formImported: Boolean, today: LocalDate): List<Issue> = buildList {
        val sub = profile.subscriber
        if (!sub.isSetUp) add(Issue(Level.Error, Where.Profile, "Add the subscriber's first and last name in Your details.", fix = Fix.OpenProfile))
        if (sub.subscriberId.isBlank()) add(Issue(Level.Error, Where.Profile, "Add the subscriber ID (box 15) in Your details.", fix = Fix.OpenProfile))
        if (!formImported) add(Issue(Level.Error, Where.Form, "Import your blank claim form in Your details.", fix = Fix.OpenProfile))

        checkPatient(claim, profile)

        when {
            claim.dateOfService.isBlank() -> add(Issue(Level.Error, Where.Date, "Enter the date of service."))
            else -> FieldRules.pastDate(claim.dateOfService, today)?.let { add(Issue(Level.Error, Where.Date, it)) }
        }

        when {
            claim.dentist.npi.isBlank() -> add(Issue(Level.Error, Where.Npi, "Enter the dentist's 10-digit NPI. The dentist's office can tell you."))
            else -> FieldRules.npi(claim.dentist.npi)?.let { add(Issue(Level.Error, Where.Npi, it)) }
        }

        checkLines(claim)

        val linesTotal = claim.linesTotalCents
        val receiptTotal = claim.receipt.totalCents
        if (linesTotal != null && receiptTotal != null && linesTotal != receiptTotal) {
            add(Issue(Level.Warning, Where.Total, "The receipt total is ${DisplayText.dollars(receiptTotal)}."))
        }
    }

    private fun MutableList<Issue>.checkPatient(claim: Claim, profile: Profile) {
        val id = claim.patientId
        if (id == null) {
            add(Issue(Level.Error, Where.Patient, "Choose the patient."))
            return
        }
        if (id != Claim.SUBSCRIBER && profile.family.none { it.id == id }) {
            add(Issue(Level.Error, Where.Patient, "This person is no longer in Your details. Choose the patient again."))
            return
        }

        val named = ProfileMatch.patient(claim.receipt.patientName, profile)
        if (named != null && named != id) {
            val namedName = if (named == Claim.SUBSCRIBER) profile.subscriber.fullName else profile.family.first { it.id == named }.fullName
            if (id == Claim.SUBSCRIBER) {
                // Box 18 "Self" is only for the subscriber (HANDOFF section 7).
                add(Issue(Level.Error, Where.Relationship, "Box 18 says Self, but $namedName is not the subscriber.", fix = Fix.ChoosePatient(named)))
            } else {
                add(Issue(Level.Warning, Where.Relationship, "The receipt names $namedName.", fix = Fix.ChoosePatient(named)))
            }
        }

        val (name, birth) = if (id == Claim.SUBSCRIBER) {
            profile.subscriber.fullName to profile.subscriber.dateOfBirth
        } else {
            profile.family.first { it.id == id }.let { it.fullName to it.dateOfBirth }
        }
        if (birth.isBlank()) {
            add(Issue(Level.Warning, Where.Patient, "$name has no date of birth in Your details (box 20).", fix = Fix.OpenProfile))
        }
    }

    private fun MutableList<Issue>.checkLines(claim: Claim) {
        if (claim.lines.isEmpty()) add(Issue(Level.Error, Where.Lines, "Add at least one procedure from the receipt."))
        if (claim.lines.size > MAX_LINES) {
            add(Issue(Level.Error, Where.Lines, "The form has room for $MAX_LINES procedures. Remove ${claim.lines.size - MAX_LINES} and make a second claim for them."))
        }
        claim.lines.forEach { line ->
            val problems = buildList {
                when {
                    line.code.isBlank() -> add("Enter the procedure code.")
                    line.normalizedCode == null -> add("A code is D and four digits, like D1110.")
                }
                if (line.description.isBlank()) add("Enter the description from the receipt.")
                if (line.feeCents == null) add(if (line.fee.isBlank()) "Enter the fee." else "Enter the fee as a number, like 70.00.")
            }
            problems.forEach { add(Issue(Level.Error, Where.Line, it, lineId = line.id)) }
        }
    }

    fun errorCount(issues: List<Issue>): Int = issues.count { it.level == Level.Error }
}
