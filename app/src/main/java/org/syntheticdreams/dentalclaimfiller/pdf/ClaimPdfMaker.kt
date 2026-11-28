package org.syntheticdreams.dentalclaimfiller.pdf

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.syntheticdreams.dentalclaimfiller.data.FilledForms

data class MadePdf(val id: String, val filledBoxes: Int, val missingFields: List<String>)

/** Claim data in, sealed filled PDF out. No AI is involved in this step. */
class ClaimPdfMaker(
    private val template: ClaimFormTemplate,
    private val pdf: PdfForms,
    private val mapping: FormMapping,
    private val forms: FilledForms,
) {
    suspend fun make(id: String, input: ClaimFormInput): MadePdf = withContext(Dispatchers.IO) {
        check(template.file.exists()) { "No claim form imported" }
        // A form matched in the cloud uses its own names for some fields.
        val renames = template.renames
        val fills = ClaimFormValues.build(input, mapping).map { fill ->
            renames[fill.pdfName]?.let { fill.copy(pdfName = it) } ?: fill
        }
        val filled = pdf.fill(template.file, fills)
        forms.save(id, filled.bytes)
        MadePdf(id, ClaimFormValues.filledBoxCount(fills), filled.missingFields)
    }
}
