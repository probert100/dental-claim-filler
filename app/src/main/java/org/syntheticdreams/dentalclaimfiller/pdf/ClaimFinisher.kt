package org.syntheticdreams.dentalclaimfiller.pdf

import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.syntheticdreams.dentalclaimfiller.data.Claim
import org.syntheticdreams.dentalclaimfiller.data.ClaimRepository
import org.syntheticdreams.dentalclaimfiller.data.ClaimsState
import org.syntheticdreams.dentalclaimfiller.data.FilledForms
import org.syntheticdreams.dentalclaimfiller.data.MadeForm
import org.syntheticdreams.dentalclaimfiller.data.Profile
import org.syntheticdreams.dentalclaimfiller.data.ProfileRepository
import org.syntheticdreams.dentalclaimfiller.data.ReceiptPhotos
import org.syntheticdreams.dentalclaimfiller.data.patientName
import org.syntheticdreams.dentalclaimfiller.data.toFormInput

/**
 * The last step of a claim: fill the PDF, remember the dentist for next time, and delete the
 * receipt photo unless the user chose to keep it. No AI is involved. Call only when the claim rules found no errors.
 */
class ClaimFinisher(
    private val maker: ClaimPdfMaker,
    private val template: ClaimFormTemplate,
    private val pdf: PdfForms,
    private val forms: FilledForms,
    private val claims: ClaimRepository,
    private val profiles: ProfileRepository,
    private val photos: ReceiptPhotos,
    /** The "Delete receipt photo after the PDF is made" switch. */
    private val deletePhotoAfterPdf: suspend () -> Boolean,
    private val now: () -> Long = System::currentTimeMillis,
) {
    suspend fun finish(claim: Claim, profile: Profile): Claim {
        val made = maker.make(claim.id, claim.toFormInput(profile))
        val version = (template.state.value as? TemplateState.Ready)?.info?.version.orEmpty()
        val done = claim.copy(
            patientName = patientName(claim.patientId, profile) ?: claim.patientName,
            form = MadeForm(made.filledBoxes, made.missingFields.size, version, now()),
        )
        claims.upsert(done)
        // A saved dentist gets the values from this claim; a new one is added to Your details.
        profiles.update { it.upsertDentist(claim.dentist) }
        if (deletePhotoAfterPdf()) withContext(Dispatchers.IO) { photos.delete(claim.id) }
        return done
    }

    /** When the delete switch is turned back on: photos of claims that already have a PDF go. */
    suspend fun deleteFinishedPhotos() {
        val finished = (claims.state.value as? ClaimsState.Ready)?.claims.orEmpty().filter { it.form != null }
        withContext(Dispatchers.IO) { finished.forEach { photos.delete(it.id) } }
    }

    /**
     * Saves an edited draft. If the claim had a PDF and the edit changed anything, the PDF no
     * longer matches, so it is deleted and the claim becomes a draft again.
     */
    suspend fun saveDraft(draft: Claim) {
        // A claim that is gone was deleted on purpose; a late save must not bring it back.
        val current = (claims.state.value as? ClaimsState.Ready)?.find(draft.id) ?: return
        if (current.content() == draft.content()) return
        if (current.form != null) withContext(Dispatchers.IO) { forms.delete(draft.id) }
        claims.upsert(draft.copy(form = null))
    }

    /** Deletes the claim, its PDF and its photo. */
    suspend fun delete(id: String) {
        withContext(Dispatchers.IO) {
            forms.delete(id)
            photos.delete(id)
        }
        claims.delete(id)
    }

    /** Page 1 of the filled form, [widthPx] wide, or null if it cannot be drawn. */
    suspend fun preview(id: String, widthPx: Int): Bitmap? = withContext(Dispatchers.IO) {
        try {
            pdf.renderFirstPage(forms.read(id), widthPx)
        } catch (e: Exception) {
            null
        }
    }
}
