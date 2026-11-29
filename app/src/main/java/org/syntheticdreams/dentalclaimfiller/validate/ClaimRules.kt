package org.syntheticdreams.dentalclaimfiller.validate

import org.syntheticdreams.dentalclaimfiller.data.Claim
import org.syntheticdreams.dentalclaimfiller.data.DisplayText
import org.syntheticdreams.dentalclaimfiller.data.Profile
import org.syntheticdreams.dentalclaimfiller.data.ReadBy
import org.syntheticdreams.dentalclaimfiller.extract.ProfileMatch
import java.time.LocalDate

/** Errors block making the PDF; warnings are shown but do not. */
enum class Level { Error, Warning }

/** Where the review screen shows an issue. Field issues sit under their field; the rest are banners. */
enum class Where { Profile, Form, Patient, Relationship, Date, Npi, Lines, Line, Total, Read }

/** A one-tap fix offered next to an issue. */
sealed interface Fix {
    data class ChoosePatient(val patientId: String) : Fix
    data object OpenProfile : Fix
    /** Turn the receipt photo, zoom in or read it in parts, and read it again. */
    data object ReadAgain : Fix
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

        val dateProblem = FieldRules.pastDate(claim.dateOfService, today)
        when {
            claim.dateOfService.isBlank() -> add(Issue(Level.Error, Where.Date, "Enter the date of service."))
            dateProblem != null -> add(Issue(Level.Error, Where.Date, dateProblem))
            isOverAYearAgo(claim.dateOfService, today) -> add(
                Issue(
                    Level.Warning,
                    Where.Date,
                    "The date of service is more than a year ago. Many insurers only accept claims " +
                        "within 12 months of the visit. Check the date on the receipt.",
                ),
            )
        }

        when {
            claim.dentist.npi.isBlank() -> add(Issue(Level.Error, Where.Npi, "Enter the dentist's 10-digit NPI. The dentist's office can tell you."))
            else -> FieldRules.npi(claim.dentist.npi)?.let { add(Issue(Level.Error, Where.Npi, it)) }
        }

        checkLines(claim)

        if (claim.readBy != ReadBy.Hand && looksMisread(claim)) {
            add(
                Issue(
                    Level.Warning,
                    Where.Read,
                    "These procedure codes look made up rather than read from the receipt. Check each " +
                        "one against the photo. Turn the photo if it is sideways and read it again " +
                        "in parts. A close-up scan from your camera's document mode reads best.",
                    fix = Fix.ReadAgain,
                ),
            )
        }

        val linesTotal = claim.linesTotalCents
        val receiptTotal = claim.receipt.totalCents
        if (linesTotal != null && receiptTotal != null && linesTotal != receiptTotal) {
            add(
                Issue(
                    Level.Warning,
                    Where.Total,
                    "These add up to ${DisplayText.dollars(linesTotal)}, but the receipt total reads ${DisplayText.dollars(receiptTotal)}.",
                ),
            )
        }
    }

    /**
     * When a small model cannot read the codes on a photo (sideways, blurry, far away, a dense
     * tick-box list) it makes them up, and made-up codes have a shape real ones don't:
     * - one description and fee repeated under three or more different codes (a real receipt
     *   repeats a code, one filling per tooth, not a description under new codes);
     * - four or more codes in a row that count up in equal steps, like D1510, D1520, D1530.
     */
    internal fun looksMisread(claim: Claim): Boolean {
        val coded = claim.lines.filter { it.normalizedCode != null }
        val repeated = coded
            .filter { it.description.isNotBlank() }
            .groupBy { it.description.trim().lowercase() to it.feeCents }
            .values
            .any { group -> group.mapNotNull { it.normalizedCode }.distinct().size >= 3 }
        return repeated || hasCountingRun(coded.mapNotNull { it.normalizedCode?.drop(1)?.toIntOrNull() })
    }

    private fun hasCountingRun(numbers: List<Int>, length: Int = 4): Boolean {
        var run = 1
        var step = 0
        for (i in 1 until numbers.size) {
            val d = numbers[i] - numbers[i - 1]
            when {
                d > 0 && d == step -> run++
                d > 0 -> { step = d; run = 2 }
                else -> { step = 0; run = 1 }
            }
            if (run >= length) return true
        }
        return false
    }

    internal fun isOverAYearAgo(date: String, today: LocalDate): Boolean {
        val digits = DateText.digitsOf(date)
        if (digits.length != DateText.MAX_DIGITS) return false
        val parsed = try {
            LocalDate.of(digits.substring(4).toInt(), digits.substring(0, 2).toInt(), digits.substring(2, 4).toInt())
        } catch (e: java.time.DateTimeException) {
            return false
        }
        return parsed.isBefore(today.minusYears(1))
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
