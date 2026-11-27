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
import com.google.firebase.ai.type.content
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import org.syntheticdreams.dentalclaimfiller.extract.ExtractionPrompts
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

    override suspend fun extractProcedures(receipt: Bitmap): AiResult<ProcedureLines> =
        generate(ProcedureLines.firebaseAISchema(), receipt, ExtractionPrompts.PROCEDURES)

    private suspend fun <T : Any> generate(schema: JsonSchema<T>, image: Bitmap, prompt: String): AiResult<T> {
        if (!firebaseReady) return AiResult.Failure(AiFailure(AiFailure.Kind.FirebaseNotConfigured))
        var backoffMillis = FIRST_BACKOFF_MILLIS
        repeat(MAX_ATTEMPTS) { attempt ->
            val started = SystemClock.elapsedRealtime()
            try {
                val response = onDeviceOnly.generateObject(schema, content { image(image); text(prompt) })
                val value: T? = response.getObject()
                val elapsed = SystemClock.elapsedRealtime() - started
                return if (value == null) {
                    AiResult.Failure(AiFailure(AiFailure.Kind.NoUsableAnswer))
                } else {
                    AiResult.Success(value, response.response.inferenceSource.toAnsweredBy(), elapsed)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val failure = classify(e)
                if (failure.kind != AiFailure.Kind.Busy || attempt == MAX_ATTEMPTS - 1) {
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
        val kind = AiCoreErrorCodes.kindOf(aiCoreCode)
            ?: if (chain.any { it is FirebaseAIOnDeviceNotAvailableException }) {
                AiFailure.Kind.ModelUnavailable
            } else {
                AiFailure.Kind.Unknown
            }
        return AiFailure(kind, detail)
    }

    private fun aiCoreErrorCode(t: Throwable): Int? {
        if (t.javaClass.name != AiCoreErrorCodes.EXCEPTION_CLASS) return null
        return runCatching { t.javaClass.getMethod("getErrorCode").invoke(t) as Int }.getOrNull()
    }

    private companion object {
        /** Used only by cloud modes (M5); stable and free of billing as of Nov 27, 2026. */
        const val CLOUD_MODEL = "gemini-3.8-flash"
        /** The docs advise staying at or under 256 output tokens on-device. */
        const val MAX_ON_DEVICE_OUTPUT_TOKENS = 256
        const val MAX_ATTEMPTS = 4
        const val FIRST_BACKOFF_MILLIS = 1_000L
    }
}
