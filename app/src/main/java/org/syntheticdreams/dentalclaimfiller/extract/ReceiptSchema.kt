package org.syntheticdreams.dentalclaimfiller.extract

import com.google.firebase.ai.annotations.Generable
import com.google.firebase.ai.annotations.Guide
import kotlinx.serialization.Serializable

// Structured output for receipt extraction (docs/HANDOFF.md section 6). On-device structured
// output only works through @Generable classes: the firebase-ai KSP processor generates
// `firebaseAISchema()` on each companion object. Extraction is split in two requests so
// each answer stays under the on-device output budget.

/** Request 1: the receipt header. Values are returned as printed; parsing happens later. */
@Serializable
@Generable(description = "Header fields of a dental receipt")
data class ReceiptHeader(
    @Guide(description = "Date of service as MM/DD/YYYY")
    val dateOfService: String,
    @Guide(description = "Patient name as written on the receipt, or empty if none")
    val patientName: String,
    @Guide(description = "Name of the dentist or dental practice")
    val dentistName: String,
    @Guide(description = "Dentist street address, city, state and ZIP")
    val dentistAddress: String,
    @Guide(description = "Dentist phone number")
    val dentistPhone: String,
    @Guide(description = "Dentist license number, or empty if none")
    val dentistLicense: String,
    @Guide(description = "Total amount charged, digits and a decimal point only, e.g. 125.00")
    val totalCharged: String,
) {
    companion object
}

/** One procedure row that the dentist marked or wrote a fee on. */
@Serializable
@Generable(description = "One procedure performed, from a marked row of a dental receipt")
data class ProcedureLine(
    @Guide(description = "Procedure code: the letter D followed by four digits, e.g. D1110")
    val code: String,
    @Guide(description = "Procedure description as printed on the receipt")
    val description: String,
    @Guide(description = "Fee for this procedure, digits and a decimal point only, e.g. 95.00")
    val fee: String,
) {
    companion object
}

/** Request 2: only the rows that are ticked, slashed or have a handwritten fee. */
@Serializable
@Generable(description = "Procedures performed, from the marked rows of a dental receipt")
data class ProcedureLines(
    @Guide(description = "Only rows that are ticked, slashed or have a fee written on them", maxItems = 10)
    val procedures: List<ProcedureLine>,
) {
    companion object
}

/**
 * The cloud fallback reads the whole receipt in one request, so the photo is sent once.
 * The fields are the same as [ReceiptHeader] plus [ProcedureLines].
 */
@Serializable
@Generable(description = "Everything needed from a dental receipt")
data class FullReceipt(
    @Guide(description = "Date of service as MM/DD/YYYY")
    val dateOfService: String,
    @Guide(description = "Patient name as written on the receipt, or empty if none")
    val patientName: String,
    @Guide(description = "Name of the dentist or dental practice")
    val dentistName: String,
    @Guide(description = "Dentist street address, city, state and ZIP")
    val dentistAddress: String,
    @Guide(description = "Dentist phone number")
    val dentistPhone: String,
    @Guide(description = "Dentist license number, or empty if none")
    val dentistLicense: String,
    @Guide(description = "Total amount charged, digits and a decimal point only, e.g. 125.00")
    val totalCharged: String,
    @Guide(description = "Only rows that are ticked, slashed or have a fee written on them", maxItems = 10)
    val procedures: List<ProcedureLine>,
) {
    companion object
}

// Outside the class: the KSP processor would treat member properties as schema fields.
fun FullReceipt.header(): ReceiptHeader =
    ReceiptHeader(dateOfService, patientName, dentistName, dentistAddress, dentistPhone, dentistLicense, totalCharged)

fun FullReceipt.lines(): ProcedureLines = ProcedureLines(procedures)
