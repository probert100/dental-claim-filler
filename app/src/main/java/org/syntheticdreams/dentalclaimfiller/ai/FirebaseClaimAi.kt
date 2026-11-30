package org.syntheticdreams.dentalclaimfiller.ai

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.InferenceMode
import com.google.firebase.ai.InferenceSource
import com.google.firebase.ai.OnDeviceConfig
import com.google.firebase.ai.ai
import com.google.firebase.ai.ondevice.DownloadStatus
import com.google.firebase.ai.ondevice.FirebaseAIOnDevice
import com.google.firebase.ai.ondevice.OnDeviceModelStatus
import com.google.firebase.ai.type.FirebaseAIOnDeviceNotAvailableException
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.JsonSchema
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServiceConnectionHandshakeFailedException
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import org.syntheticdreams.dentalclaimfiller.extract.DriverLicense
import org.syntheticdreams.dentalclaimfiller.extract.ExtractionPrompts
import org.syntheticdreams.dentalclaimfiller.extract.FullReceipt
import org.syntheticdreams.dentalclaimfiller.extract.InsuranceCard
import org.syntheticdreams.dentalclaimfiller.pdf.FormFieldMatches
import org.syntheticdreams.dentalclaimfiller.pdf.firebaseAISchema
import org.syntheticdreams.dentalclaimfiller.extract.ProcedureLines
import org.syntheticdreams.dentalclaimfiller.extract.ReceiptHeader
import org.syntheticdreams.dentalclaimfiller.extract.firebaseAISchema

/**
 * The only class that calls the Firebase AI Logic SDK. One [GenerativeModel] per inference
 * mode, created lazily because the config lasts for the instance's lifetime.
 */
@OptIn(PublicPreviewAPI::class)
class FirebaseClaimAi(private val context: Context) : ClaimAi {

    private val firebaseReady: Boolean
        get() = FirebaseApp.getApps(context).isNotEmpty()

    /** Receipt extraction: the photo never leaves the phone. */
    private val onDeviceOnly: GenerativeModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            // The SDK requires a model name in every mode. For ONLY_ON_DEVICE no cloud call is made.
            modelName = CLOUD_MODEL,
            onDeviceConfig = OnDeviceConfig(
                mode = InferenceMode.ONLY_ON_DEVICE,
                maxOutputTokens = MAX_ON_DEVICE_OUTPUT_TOKENS,
                // Extraction should copy, not create: the most likely token every time.
                temperature = 0f,
                topK = 1,
            ),
        )
    }

    /** The consent-gated receipt fallback and form field matching. */
    private val cloudOnly: GenerativeModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = CLOUD_MODEL,
            generationConfig = generationConfig { temperature = 0f },
            onDeviceConfig = OnDeviceConfig.IN_CLOUD,
        )
    }

    /** Procedure explanations: the phone answers when it can; only the code and description can leave. */
    private val explainPhoneFirst: GenerativeModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = CLOUD_MODEL,
            generationConfig = explanationConfig,
            onDeviceConfig = OnDeviceConfig(
                mode = InferenceMode.PREFER_ON_DEVICE,
                maxOutputTokens = EXPLANATION_TOKENS,
            ),
        )
    }

    /** The same request with the cloud only, for the debug "no on-device model" switch. */
    private val explainCloudOnly: GenerativeModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = CLOUD_MODEL,
            generationConfig = explanationConfig,
            onDeviceConfig = OnDeviceConfig.IN_CLOUD,
        )
    }

    /** Cloud side of an explanation. Any thinking counts against the limit, so it is above the on-device one. */
    private val explanationConfig get() = generationConfig { maxOutputTokens = CLOUD_EXPLANATION_TOKENS }

    override suspend fun onDeviceStatus(): OnDeviceStatus {
        if (!firebaseReady) return OnDeviceStatus.FirebaseNotConfigured
        return when (FirebaseAIOnDevice.checkStatus()) {
            OnDeviceModelStatus.AVAILABLE -> OnDeviceStatus.Available
            OnDeviceModelStatus.DOWNLOADING -> OnDeviceStatus.Downloading
            OnDeviceModelStatus.DOWNLOADABLE -> OnDeviceStatus.Downloadable
            else -> OnDeviceStatus.Unavailable
        }
    }

    override fun downloadOnDeviceModel(): Flow<ModelDownload> {
        if (!firebaseReady) return flowOf(ModelDownload.Failed(AiFailure(AiFailure.Kind.FirebaseNotConfigured)))
        return FirebaseAIOnDevice.download()
            .map { status ->
                when (status) {
                    is DownloadStatus.DownloadStarted -> ModelDownload.Started(status.bytesToDownload)
                    is DownloadStatus.DownloadInProgress -> ModelDownload.InProgress(status.totalBytesDownloaded)
                    is DownloadStatus.DownloadCompleted -> ModelDownload.Completed
                    // The exception's declared type lives in an SDK-internal artifact that is
                    // not on our compile classpath, so read it as a plain Throwable.
                    is DownloadStatus.DownloadFailed -> ModelDownload.Failed(
                        runCatching { status.javaClass.getMethod("getException").invoke(status) as Throwable }
                            .map(::classify)
                            .getOrDefault(AiFailure(AiFailure.Kind.Unknown, "DownloadFailed")),
                    )
                    else -> ModelDownload.Failed(AiFailure(AiFailure.Kind.Unknown, status::class.simpleName))
                }
            }
            .catch { e ->
                if (e is CancellationException) throw e
                emit(ModelDownload.Failed(classify(e)))
            }
    }

    override suspend fun extractHeader(receipt: Bitmap): AiResult<ReceiptHeader> =
        generate(ReceiptHeader.firebaseAISchema(), receipt, ExtractionPrompts.HEADER)

    override suspend fun extractProcedures(receipt: Bitmap, shows: ReceiptView): AiResult<ProcedureLines> {
        val prompt = when (shows) {
            ReceiptView.Whole -> ExtractionPrompts.PROCEDURES
            ReceiptView.Strip -> ExtractionPrompts.PROCEDURES_PART
            ReceiptView.Rows -> ExtractionPrompts.PROCEDURES_ROWS
        }
        return generate(ProcedureLines.firebaseAISchema(), receipt, prompt)
    }

    override suspend fun extractReceiptInCloud(receipt: Bitmap): AiResult<FullReceipt> =
        // No retries: a retry would send the photo again, and the user agreed to once.
        attempt(retries = false) {
            val response = cloudOnly.generateObject(FullReceipt.firebaseAISchema(), content { image(receipt); text(ExtractionPrompts.FULL) })
            response.getObject() to InferenceSource.IN_CLOUD
        }

    override suspend fun explainProcedure(code: String, description: String, cloudOnly: Boolean): AiResult<String> =
        attempt(retries = true) {
            val model = if (cloudOnly) explainCloudOnly else explainPhoneFirst
            val response = model.generateContent(ExtractionPrompts.explain(code, description))
            response.text?.trim()?.takeIf { it.isNotEmpty() } to response.inferenceSource
        }

    override suspend fun readInsuranceCard(photo: Bitmap, inCloud: Boolean): AiResult<InsuranceCard> =
        readDocument(InsuranceCard.firebaseAISchema(), photo, ExtractionPrompts.INSURANCE_CARD, inCloud)

    override suspend fun readDriverLicense(photo: Bitmap, inCloud: Boolean): AiResult<DriverLicense> =
        readDocument(DriverLicense.firebaseAISchema(), photo, ExtractionPrompts.DRIVER_LICENSE, inCloud)

    /** On the phone, or once in the cloud with no retries: the user agreed to send the photo once. */
    private suspend fun <T : Any> readDocument(schema: JsonSchema<T>, photo: Bitmap, prompt: String, inCloud: Boolean): AiResult<T> =
        if (!inCloud) {
            generate(schema, photo, prompt)
        } else {
            attempt(retries = false) {
                val response = cloudOnly.generateObject(schema, content { image(photo); text(prompt) })
                response.getObject() to InferenceSource.IN_CLOUD
            }
        }

    override suspend fun matchFormFields(prompt: String): AiResult<FormFieldMatches> =
        attempt(retries = false) {
            val response = cloudOnly.generateObject(FormFieldMatches.firebaseAISchema(), prompt)
            response.getObject() to InferenceSource.IN_CLOUD
        }

    private suspend fun <T : Any> generate(schema: JsonSchema<T>, image: Bitmap, prompt: String): AiResult<T> =
        attempt(retries = true) {
            val response = onDeviceOnly.generateObject(schema, content { image(image); text(prompt) })
            response.getObject() to response.response.inferenceSource
        }

    /**
     * Runs one model call. With [retries], BUSY is retried with exponential backoff (on-device
     * quotas, HANDOFF section 5). Nothing from the request or the answer is logged.
     */
    private suspend fun <T : Any> attempt(retries: Boolean, call: suspend () -> Pair<T?, InferenceSource?>): AiResult<T> {
        if (!firebaseReady) return AiResult.Failure(AiFailure(AiFailure.Kind.FirebaseNotConfigured))
        var backoffMillis = FIRST_BACKOFF_MILLIS
        val attempts = if (retries) MAX_ATTEMPTS else 1
        repeat(attempts) { attempt ->
            val started = SystemClock.elapsedRealtime()
            try {
                val (value, source) = call()
                val elapsed = SystemClock.elapsedRealtime() - started
                return if (value == null) {
                    AiResult.Failure(AiFailure(AiFailure.Kind.NoUsableAnswer))
                } else {
                    AiResult.Success(value, source.toAnsweredBy(), elapsed)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val failure = classify(e)
                if (failure.kind != AiFailure.Kind.Busy || attempt == attempts - 1) {
                    return AiResult.Failure(failure)
                }
                delay(backoffMillis)
                backoffMillis *= 2
            }
        }
        return AiResult.Failure(AiFailure(AiFailure.Kind.Busy))
    }

    private fun InferenceSource?.toAnsweredBy(): AnsweredBy =
        if (this == InferenceSource.IN_CLOUD) AnsweredBy.Cloud else AnsweredBy.OnDevice

    /**
     * Maps an SDK exception to a [AiFailure]. AICore error codes (BUSY, quota, ...) come from
     * the ML Kit GenAI layer under Firebase AI Logic, wrapped in Firebase exceptions. That
     * class is not on our compile classpath, so the code is read by name from the cause chain.
     */
    private fun classify(error: Throwable): AiFailure {
        val chain = generateSequence(error) { it.cause }.take(8).toList()
        val aiCoreCode = chain.firstNotNullOfOrNull(::aiCoreErrorCode)
        val detail = buildString {
            append(error::class.simpleName)
            if (aiCoreCode != null) append(" / AICore error ").append(aiCoreCode)
        }
        val kind = AiCoreErrorCodes.kindOf(aiCoreCode) ?: when {
            chain.any { it is FirebaseAIOnDeviceNotAvailableException } -> AiFailure.Kind.ModelUnavailable
            chain.any(::isNetworkProblem) -> AiFailure.Kind.Offline
            chain.any { it.javaClass.name in CLOUD_REFUSALS } -> AiFailure.Kind.CloudFailed
            else -> AiFailure.Kind.Unknown
        }
        return AiFailure(kind, detail)
    }

    private fun isNetworkProblem(t: Throwable): Boolean =
        t is java.net.UnknownHostException || t is java.net.ConnectException ||
            t is java.net.SocketTimeoutException || t is java.net.NoRouteToHostException ||
            t is java.nio.channels.UnresolvedAddressException || t is RequestTimeoutException ||
            t is ServiceConnectionHandshakeFailedException ||
            t.javaClass.simpleName.contains("Timeout")

    private fun aiCoreErrorCode(t: Throwable): Int? {
        if (t.javaClass.name != AiCoreErrorCodes.EXCEPTION_CLASS) return null
        return runCatching { t.javaClass.getMethod("getErrorCode").invoke(t) as Int }.getOrNull()
    }

    private companion object {
        /**
         * Used by the cloud modes. Timed on Nov 28, 2026 with the same one-sentence request:
         * gemini-3.8-flash about 60 s, gemini-3.5-flash about 13 s, gemini-3.5-flash-lite under
         * 2 s. Works without billing on this project.
         */
        const val CLOUD_MODEL = "gemini-3.5-flash-lite"
        /** The docs advise staying at or under 256 output tokens on-device. */
        const val MAX_ON_DEVICE_OUTPUT_TOKENS = 256
        const val MAX_ATTEMPTS = 4
        const val FIRST_BACKOFF_MILLIS = 1_000L
        /** One sentence of about 20 words. */
        const val EXPLANATION_TOKENS = 64
        const val CLOUD_EXPLANATION_TOKENS = 256

        /** Cloud errors that are not about the connection. Matched by name to keep the list in one place. */
        val CLOUD_REFUSALS = listOf(
            "ServerException", "QuotaExceededException", "ServiceDisabledException",
            "APINotConfiguredException", "InvalidAPIKeyException", "PermissionMissingException",
            "UnsupportedUserLocationException", "PromptBlockedException", "ContentBlockedException",
            "ResponseStoppedException", "InvalidLocationException", "SerializationException",
        ).map { "com.google.firebase.ai.type.$it" }.toSet()
    }
}
