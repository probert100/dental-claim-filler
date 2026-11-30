package org.syntheticdreams.dentalclaimfiller.data

import kotlinx.serialization.Serializable
import org.syntheticdreams.dentalclaimfiller.extract.ReceiptParser
import org.syntheticdreams.dentalclaimfiller.pdf.ClaimFormInput
import org.syntheticdreams.dentalclaimfiller.pdf.FormLine

/** One procedure row as the user sees it on the review screen. Values stay as typed. */
@Serializable
data class ClaimLine(
    val id: String = newId(),
    val code: String = "",
    val description: String = "",
    /** As typed, for example "70.00" or "$70". */
    val fee: String = "",
) {
    val feeCents: Long? get() = ReceiptParser.parseCents(fee)
    val normalizedCode: String? get() = ReceiptParser.normalizeCode(code)
}

/** Which path read the receipt. Shown on the review and PDF-ready screens. */
@Serializable
enum class ReadBy { OnDevice, Cloud, Hand }

/** What the receipt itself said, kept for cross-checks on the review screen. */
@Serializable
data class ReceiptFacts(
    val patientName: String = "",
    val dentist: Dentist? = null,
    val totalCents: Long? = null,
    /** Lines left out because their code was not D plus four digits. */
    val droppedLines: Int = 0,
    /** Part of the receipt could not be read (for example the second request failed). */
    val partial: Boolean = false,
    /**
     * The fees were read from handwriting on a tick-box receipt (extract/PricedRows). The
     * on-device model misreads handwritten digits often enough that the review says so.
     */
    val handwrittenFees: Boolean = false,
)

/** Set once the PDF has been made from the claim as it is now. */
@Serializable
data class MadeForm(
    val filledBoxes: Int,
    val missingFields: Int,
    val formVersion: String,
    val madeAtMillis: Long,
)

/**
 * A claim, draft or finished. Stored sealed on the phone with the profile key. The patient
 * is [SUBSCRIBER], a family member id, or null until chosen. [dentist] is a copy: its id is
 * a saved dentist's id when it came from Your details, so making the PDF can update or add it.
 */
@Serializable
data class Claim(
    val id: String = newId(),
    val createdAtMillis: Long = 0,
    val readBy: ReadBy = ReadBy.Hand,
    val patientId: String? = null,
    /** Kept so the list still shows a name after a family member is removed. */
    val patientName: String = "",
    val dateOfService: String = "",
    val dentist: Dentist = Dentist(),
    val lines: List<ClaimLine> = emptyList(),
    val receipt: ReceiptFacts = ReceiptFacts(),
    val form: MadeForm? = null,
) {
    /** Sum of the line fees, or null while any fee is missing or unreadable. */
    val linesTotalCents: Long?
        get() = if (lines.isEmpty() || lines.any { it.feeCents == null }) null else lines.sumOf { it.feeCents!! }

    /** The same claim without the PDF, to tell whether an edit made the PDF out of date. */
    fun content(): Claim = copy(form = null)

    companion object {
        const val SUBSCRIBER = "subscriber"
    }
}

@Serializable
data class ClaimList(val items: List<Claim> = emptyList())

/** The patient's display name, from the profile when possible. */
fun patientName(patientId: String?, profile: Profile): String? = when (patientId) {
    null -> null
    Claim.SUBSCRIBER -> profile.subscriber.fullName.ifBlank { null }
    else -> profile.family.firstOrNull { it.id == patientId }?.fullName?.ifBlank { null }
}

/**
 * Builds the form input. Only call this when the claim rules found no errors: it expects a
 * chosen patient that still exists and lines whose codes and fees parse.
 */
fun Claim.toFormInput(profile: Profile): ClaimFormInput {
    val patient = when (patientId) {
        Claim.SUBSCRIBER -> null
        else -> profile.family.first { it.id == patientId }
    }
    val formLines = lines.map {
        FormLine(code = it.normalizedCode!!, description = it.description.trim(), feeCents = it.feeCents!!)
    }
    return ClaimFormInput(
        subscriber = profile.subscriber,
        patient = patient,
        dentist = dentist,
        dateOfService = dateOfService.trim(),
        lines = formLines,
        totalCents = formLines.sumOf { it.feeCents },
    )
}
