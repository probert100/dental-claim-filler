package org.syntheticdreams.dentalclaimfiller.extract

import org.syntheticdreams.dentalclaimfiller.data.Claim
import org.syntheticdreams.dentalclaimfiller.data.ClaimLine
import org.syntheticdreams.dentalclaimfiller.data.Dentist
import org.syntheticdreams.dentalclaimfiller.data.Profile
import org.syntheticdreams.dentalclaimfiller.data.ReadBy
import org.syntheticdreams.dentalclaimfiller.data.ReceiptFacts
import org.syntheticdreams.dentalclaimfiller.data.newId
import org.syntheticdreams.dentalclaimfiller.data.patientName

/** Matches what a receipt says against Your details. Pure Kotlin. */
object ProfileMatch {
    /**
     * [Claim.SUBSCRIBER] or a family member id when exactly one person matches the name on the
     * receipt. A person matches when their last name and their first name (or its initial)
     * both appear, in any order, so "Avery, Sam" and "S. Avery" match Sam Avery.
     */
    fun patient(receiptName: String, profile: Profile): String? {
        val words = words(receiptName)
        if (words.isEmpty()) return null
        val people = buildList {
            if (profile.subscriber.isSetUp) add(Triple(Claim.SUBSCRIBER, profile.subscriber.firstName, profile.subscriber.lastName))
            profile.family.forEach { add(Triple(it.id, it.firstName, it.lastName)) }
        }
        val matches = people.filter { (_, first, last) -> nameMatches(words, first, last) }
        return matches.singleOrNull()?.first
    }

    private fun nameMatches(words: List<String>, first: String, last: String): Boolean {
        val firstWords = words(first)
        val lastWords = words(last)
        if (firstWords.isEmpty() || lastWords.isEmpty()) return false
        if (!words.containsAll(lastWords)) return false
        val rest = words - lastWords.toSet()
        return rest.containsAll(firstWords) || rest.contains(firstWords.first().take(1))
    }

    /**
     * The one saved dentist whose name matches the receipt's (ignoring case, punctuation and
     * words like "dental"), or whose phone number has the same ten digits.
     */
    fun dentist(receipt: Dentist, saved: List<Dentist>): Dentist? {
        val name = practiceKey(receipt.name)
        val phone = phoneKey(receipt.phone)
        val matches = saved.filter { candidate ->
            val candidateName = practiceKey(candidate.name)
            val nameMatch = name.length >= 3 && candidateName.length >= 3 &&
                (name == candidateName || name.contains(candidateName) || candidateName.contains(name))
            val phoneMatch = phone.length == 10 && phone == phoneKey(candidate.phone)
            nameMatch || phoneMatch
        }
        return matches.singleOrNull()
    }

    private fun words(text: String): List<String> =
        text.lowercase().split(Regex("[^\\p{L}]+")).filter { it.isNotEmpty() }

    private val FILLER = setOf("dental", "dentistry", "dds", "dmd", "the", "office", "clinic", "care", "group", "pc", "llc", "inc")

    private fun practiceKey(text: String): String =
        text.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() && it !in FILLER }.joinToString("")

    private fun phoneKey(text: String): String = text.filter { it.isDigit() }.takeLast(10)
}

/** Turns a parsed receipt into a draft claim for the review screen. Pure Kotlin. */
object ReceiptToClaim {
    fun build(
        id: String,
        draft: ReceiptDraft,
        readBy: ReadBy,
        partial: Boolean,
        profile: Profile,
        nowMillis: Long,
        handwrittenFees: Boolean = false,
    ): Claim {
        val receiptDentist = Dentist(
            id = newId(),
            name = draft.dentistName,
            address = draft.dentistAddress,
            phone = draft.dentistPhone,
            license = draft.dentistLicense,
        )
        val hasReceiptDentist = receiptDentist.name.isNotBlank() || receiptDentist.phone.isNotBlank()
        val dentist = ProfileMatch.dentist(receiptDentist, profile.dentists)
            ?: if (hasReceiptDentist) receiptDentist else Dentist()

        // With no family members, the subscriber is the only possible patient.
        val patientId = ProfileMatch.patient(draft.patientName, profile)
            ?: if (profile.family.isEmpty() && profile.subscriber.isSetUp) Claim.SUBSCRIBER else null

        return Claim(
            id = id,
            createdAtMillis = nowMillis,
            readBy = readBy,
            patientId = patientId,
            patientName = patientName(patientId, profile).orEmpty(),
            dateOfService = draft.dateOfService,
            dentist = dentist,
            lines = draft.lines.map { line ->
                ClaimLine(
                    code = line.code,
                    description = line.description,
                    fee = line.feeCents?.let(ReceiptParser::formatCents) ?: line.feeText,
                )
            },
            receipt = ReceiptFacts(
                patientName = draft.patientName,
                dentist = receiptDentist.takeIf { hasReceiptDentist },
                totalCents = draft.totalChargedCents,
                droppedLines = draft.droppedLineCount,
                partial = partial,
                handwrittenFees = handwrittenFees,
            ),
        )
    }
}
