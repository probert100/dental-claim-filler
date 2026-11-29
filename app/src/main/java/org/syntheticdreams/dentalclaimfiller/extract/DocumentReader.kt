package org.syntheticdreams.dentalclaimfiller.extract

import android.graphics.Bitmap
import org.syntheticdreams.dentalclaimfiller.ai.AiFailure
import org.syntheticdreams.dentalclaimfiller.ai.AiResult
import org.syntheticdreams.dentalclaimfiller.ai.ClaimAi
import org.syntheticdreams.dentalclaimfiller.ai.OnDeviceStatus

/** The photos that can fill Your details. */
enum class DocumentKind { InsuranceCard, DriverLicense }

/** What a photo produced, already as a typed answer from the model. */
sealed interface DocumentAnswer {
    data class Card(val card: InsuranceCard) : DocumentAnswer
    data class License(val license: DriverLicense) : DocumentAnswer
}

/**
 * Reads an insurance card or driver's license the same way as a receipt: on the phone,
 * and in the cloud only after the user agreed for that one photo. The photo is never
 * saved; the caller holds the Bitmap in memory and drops it when done.
 */
class DocumentReader(
    private val ai: ClaimAi,
    private val modelStatus: () -> OnDeviceStatus?,
    private val simulateNoModel: suspend () -> Boolean,
) {
    /** True when this phone cannot read the photo, so the user is asked before the cloud is used. */
    suspend fun asksBeforeReading(): Boolean =
        simulateNoModel() || modelStatus() == OnDeviceStatus.Unavailable

    /**
     * Reads [photo]. [agreedToCloud] is true only from the consent prompt. Without it, a
     * phone that has no model (or the demo switch) gets a ModelUnavailable failure and no request.
     */
    suspend fun read(kind: DocumentKind, photo: Bitmap, agreedToCloud: Boolean): AiResult<DocumentAnswer> {
        if (!agreedToCloud && asksBeforeReading()) return AiResult.Failure(AiFailure(AiFailure.Kind.ModelUnavailable))
        return when (kind) {
            DocumentKind.InsuranceCard -> ai.readInsuranceCard(photo, agreedToCloud).map { DocumentAnswer.Card(it) }
            DocumentKind.DriverLicense -> ai.readDriverLicense(photo, agreedToCloud).map { DocumentAnswer.License(it) }
        }
    }

    /** Whether to offer the cloud after the phone failed. Not when Firebase is off or the app was in the background. */
    fun cloudCanHelp(failure: AiFailure): Boolean = failure.kind !in setOf(
        AiFailure.Kind.FirebaseNotConfigured,
        AiFailure.Kind.BackgroundBlocked,
        AiFailure.Kind.Offline,
        AiFailure.Kind.CloudFailed,
    )
}

private inline fun <T, R> AiResult<T>.map(transform: (T) -> R): AiResult<R> = when (this) {
    is AiResult.Success -> AiResult.Success(transform(value), answeredBy, elapsedMillis)
    is AiResult.Failure -> this
}
