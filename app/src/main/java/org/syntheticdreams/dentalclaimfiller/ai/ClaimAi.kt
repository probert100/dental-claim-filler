package org.syntheticdreams.dentalclaimfiller.ai

import android.graphics.Bitmap
import kotlinx.coroutines.flow.Flow
import org.syntheticdreams.dentalclaimfiller.extract.DriverLicense
import org.syntheticdreams.dentalclaimfiller.extract.FullReceipt
import org.syntheticdreams.dentalclaimfiller.extract.InsuranceCard
import org.syntheticdreams.dentalclaimfiller.extract.ProcedureLines
import org.syntheticdreams.dentalclaimfiller.pdf.FormFieldMatches
import org.syntheticdreams.dentalclaimfiller.extract.ReceiptHeader

/**
 * Every model call in the app goes through this interface. [FirebaseClaimAi] is the only
 * implementation and the only file that touches the Firebase AI Logic SDK, so an SDK
 * change stays in one place. Implementations never log prompts, images or answers.
 */
interface ClaimAi {
    /** Whether the on-device model can be used right now. */
    suspend fun onDeviceStatus(): OnDeviceStatus

    /** Starts the on-device model download. The SDK never downloads it on its own. */
    fun downloadOnDeviceModel(): Flow<ModelDownload>

    /** Request 1 of receipt extraction, on this phone only. */
    suspend fun extractHeader(receipt: Bitmap): AiResult<ReceiptHeader>

    /** Request 2 of receipt extraction, on this phone only. [shows] says what [receipt] is a picture of. */
    suspend fun extractProcedures(receipt: Bitmap, shows: ReceiptView = ReceiptView.Whole): AiResult<ProcedureLines>

    /**
     * The cloud fallback: the whole receipt in one request, so the photo is sent once.
     * Call only after the user agreed on the consent screen for this receipt.
     */
    suspend fun extractReceiptInCloud(receipt: Bitmap): AiResult<FullReceipt>

    /**
     * One plain sentence about a procedure. Phone first; if the phone cannot answer, only
     * [code] and [description] go to the cloud. [cloudOnly] is the debug "no on-device model" switch.
     */
    suspend fun explainProcedure(code: String, description: String, cloudOnly: Boolean): AiResult<String>

    /** Reads an insurance card for Your details. [inCloud] only after the user agreed for this photo. */
    suspend fun readInsuranceCard(photo: Bitmap, inCloud: Boolean): AiResult<InsuranceCard>

    /** Reads a driver's license for Your details. [inCloud] only after the user agreed for this photo. */
    suspend fun readDriverLicense(photo: Bitmap, inCloud: Boolean): AiResult<DriverLicense>

    /** Matches claim form field names in the cloud. The prompt holds field names only, never user data. */
    suspend fun matchFormFields(prompt: String): AiResult<FormFieldMatches>
}

/** What the picture sent for the procedures shows. Each has its own prompt. */
enum class ReceiptView {
    Whole,
    /** One strip of the receipt (extract/Bands), which may hold no procedures at all. */
    Strip,
    /** Only the rows with a fee written on them, cut out and stacked (extract/PricedRows). */
    Rows,
}

enum class OnDeviceStatus {
    /** app/google-services.json is missing, so Firebase never started. */
    FirebaseNotConfigured,
    Unavailable,
    Downloadable,
    Downloading,
    Available,
}

sealed interface ModelDownload {
    data class Started(val bytesToDownload: Long) : ModelDownload
    data class InProgress(val bytesDownloaded: Long) : ModelDownload
    data object Completed : ModelDownload
    data class Failed(val failure: AiFailure) : ModelDownload
}

/** Which path produced an answer. Shown in the UI as "Read on this phone" or "Read in the cloud". */
enum class AnsweredBy { OnDevice, Cloud }

sealed interface AiResult<out T> {
    data class Success<T>(val value: T, val answeredBy: AnsweredBy, val elapsedMillis: Long) : AiResult<T>
    data class Failure(val failure: AiFailure) : AiResult<Nothing>
}

/**
 * Why a call failed. [detail] names the exception type and error code only, never a
 * message, because SDK messages can echo model output.
 */
data class AiFailure(val kind: Kind, val detail: String? = null) {
    enum class Kind {
        FirebaseNotConfigured,
        /** No on-device model on this phone, or it is not downloaded yet. */
        ModelUnavailable,
        /** Still BUSY after the retries. */
        Busy,
        /** The long-term (e.g. daily) on-device quota is used up. */
        QuotaExceeded,
        /** On-device inference only runs while the app is in the foreground. */
        BackgroundBlocked,
        /** The image plus prompt is over the on-device request limit. */
        RequestTooLarge,
        /**
         * AICore's check on the request refused the image or prompt before the model ran.
         * Seen on the S25 for some cut-out strips of a receipt: an almost blank one, and a
         * cleaned-up letterhead whose colour original passed.
         */
        InputRefused,
        /** The model answered, but not with an object matching the schema. */
        NoUsableAnswer,
        /** A cloud call could not reach the service: no connection, or it timed out. */
        Offline,
        /** The cloud service refused or failed: not set up, quota, blocked content, server error. */
        CloudFailed,
        Unknown,
    }
}
