package org.syntheticdreams.dentalclaimfiller.pdf

import org.syntheticdreams.dentalclaimfiller.data.Address
import org.syntheticdreams.dentalclaimfiller.data.Dentist
import org.syntheticdreams.dentalclaimfiller.data.FamilyMember
import org.syntheticdreams.dentalclaimfiller.data.Relationship
import org.syntheticdreams.dentalclaimfiller.data.Subscriber
import org.syntheticdreams.dentalclaimfiller.extract.ReceiptParser

/** One procedure row (boxes 24 to 31). */
data class FormLine(
    val code: String,
    val description: String,
    val feeCents: Long,
    val toothNumbers: String = "",
    val quantity: String = "",
)

/** Everything one claim form needs. [patient] null means the subscriber is the patient. */
data class ClaimFormInput(
    val subscriber: Subscriber,
    val patient: FamilyMember?,
    val dentist: Dentist,
    val dateOfService: String,
    val lines: List<FormLine>,
    val totalCents: Long,
    val receiptAttached: Boolean = true,
)

sealed interface FillValue {
    data class Text(val text: String) : FillValue
    data class Check(val on: Boolean) : FillValue
}

data class FieldFill(val pdfName: String, val value: FillValue, val box: String) {
    val hasContent: Boolean get() = when (value) {
        is FillValue.Text -> value.text.isNotBlank()
        is FillValue.Check -> value.on
    }
}

/**
 * Turns claim data into field values per docs/claim-form-mapping.json and HANDOFF section 7.
 * Pure Kotlin. Fields the mapping says to leave as the user set them (box 3, the payer) are
 * not touched. Boxes that must stay empty on a patient-submitted claim are cleared explicitly,
 * in case the imported form came with something in them.
 */
object ClaimFormValues {
    fun build(input: ClaimFormInput, mapping: FormMapping): List<FieldFill> {
        require(input.lines.size in 1..mapping.procedureRows) { "A claim needs 1 to ${mapping.procedureRows} procedure lines" }
        val out = mutableListOf<FieldFill>()
        fun text(key: String, value: String, row: Int? = null) {
            out += FieldFill(mapping.name(key, row), FillValue.Text(value), mapping.box(key))
        }
        fun check(key: String, on: Boolean) {
            out += FieldFill(mapping.name(key), FillValue.Check(on), mapping.box(key))
        }
        fun group(key: String, selected: String?) {
            mapping.options(key).forEach { (option, pdfName) ->
                out += FieldFill(pdfName, FillValue.Check(option == selected), mapping.box(key))
            }
        }

        // Box 1 and 2.
        check("transaction.actualServices", true)
        check("transaction.predetermination", false)
        check("transaction.epsdt", false)
        text("predeterminationNumber", "")

        // Boxes 4 to 11: no second plan in this app, so all empty.
        check("otherCoverage.dental", false)
        check("otherCoverage.medical", false)
        text("otherCoverage.dateOfBirth", "")
        group("otherCoverage.gender", null)
        text("otherCoverage.subscriberId", "")
        group("otherCoverage.relationship", null)
        text("otherCoverage.planAddress", "")

        // Boxes 12 to 17.
        val sub = input.subscriber
        text("subscriber.nameAndAddress", nameAndAddress(sub.lastName, sub.firstName, sub.address))
        text("subscriber.dateOfBirth", sub.dateOfBirth)
        group("subscriber.gender", sub.gender?.name)
        text("subscriber.id", sub.subscriberId)
        text("subscriber.groupNumber", sub.groupNumber)
        text("subscriber.employer", sub.employer)

        // Boxes 18 to 22. Family members share the subscriber's address.
        val patient = input.patient
        group("patient.relationship", relationshipOption(patient?.relationship))
        if (patient == null) {
            text("patient.nameAndAddress", nameAndAddress(sub.lastName, sub.firstName, sub.address))
            text("patient.dateOfBirth", sub.dateOfBirth)
            group("patient.gender", sub.gender?.name)
        } else {
            text("patient.nameAndAddress", nameAndAddress(patient.lastName, patient.firstName, sub.address))
            text("patient.dateOfBirth", patient.dateOfBirth)
            group("patient.gender", patient.gender?.name)
        }

        // Boxes 24 to 32. Unused rows are cleared.
        for (row in 1..mapping.procedureRows) {
            val line = input.lines.getOrNull(row - 1)
            text("procedures[n].date", if (line != null) input.dateOfService else "", row)
            text("procedures[n].toothNumbers", line?.toothNumbers.orEmpty(), row)
            text("procedures[n].code", line?.code.orEmpty(), row)
            text("procedures[n].quantity", line?.quantity.orEmpty(), row)
            text("procedures[n].description", line?.description.orEmpty(), row)
            text("procedures[n].fee", line?.let { ReceiptParser.formatCents(it.feeCents) }.orEmpty(), row)
        }
        mapping.names("otherFees").forEach { out += FieldFill(it, FillValue.Text(""), mapping.box("otherFees")) }
        text("totalFee", ReceiptParser.formatCents(input.totalCents))

        // Boxes 38 to 47.
        text("placeOfTreatment", "11")
        text("enclosures", if (input.receiptAttached) "Y" else "N")
        group("orthodontics", "no")
        text("orthodontics.datePlaced", "")
        text("orthodontics.months", "")
        group("prosthesisReplacement", null)
        text("prosthesis.priorDate", "")
        group("accident.type", null)
        text("accident.date", "")
        text("accident.state", "")

        // Boxes 48 to 52a: never filled on a patient-submitted claim.
        listOf(
            "billingDentist.nameAndAddress", "billingDentist.npi", "billingDentist.license",
            "billingDentist.taxId", "billingDentist.phone", "billingDentist.additionalId",
        ).forEach { text(it, "") }

        // Boxes 54 to 57.
        text("treatingDentist.npi", input.dentist.npi.filter { it.isDigit() })
        text("treatingDentist.license", input.dentist.license)
        text("treatingDentist.address", input.dentist.address)
        text("treatingDentist.phone", input.dentist.phone)
        return out
    }

    /** Distinct box numbers that end up with something in them, for "23 boxes filled". */
    fun filledBoxCount(fills: List<FieldFill>): Int = fills.filter { it.hasContent }.map { it.box }.toSet().size

    /** "Avery, Jordan" then street, then "Portland, OR 97201". Blank lines are left out. */
    fun nameAndAddress(last: String, first: String, address: Address): String {
        val name = listOf(last, first).filter { it.isNotBlank() }.joinToString(", ")
        val cityLine = listOf(
            address.city,
            listOf(address.state, address.zip).filter { it.isNotBlank() }.joinToString(" "),
        ).filter { it.isNotBlank() }.joinToString(", ")
        return listOf(name, address.street, cityLine).filter { it.isNotBlank() }.joinToString("\n")
    }

    private fun relationshipOption(relationship: Relationship?): String = when (relationship) {
        null -> "self"
        Relationship.Spouse -> "spouse"
        Relationship.DependentChild -> "dependentChild"
        Relationship.Other -> "other"
    }
}
