package org.syntheticdreams.dentalclaimfiller.extract

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.syntheticdreams.dentalclaimfiller.ai.AiFailure
import org.syntheticdreams.dentalclaimfiller.ai.AiResult
import org.syntheticdreams.dentalclaimfiller.ai.AnsweredBy
import org.syntheticdreams.dentalclaimfiller.ai.ClaimAi
import org.syntheticdreams.dentalclaimfiller.ai.OnDeviceStatus
import org.syntheticdreams.dentalclaimfiller.data.ClaimRepository
import org.syntheticdreams.dentalclaimfiller.data.ProfileRepository
import org.syntheticdreams.dentalclaimfiller.data.ProfileState
import org.syntheticdreams.dentalclaimfiller.data.ReadBy
import org.syntheticdreams.dentalclaimfiller.data.ReceiptPhotos

sealed interface ReadState {
    data object Idle : ReadState
    /** [step] is 1 while reading the header, 2 while reading the procedure lines. [cloud] after consent. */
    data class Reading(val id: String, val step: Int, val cloud: Boolean = false) : ReadState
    /** This phone cannot read it; the cloud may, but only after the consent screen for this receipt. */
    data class NeedsConsent(val id: String) : ReadState
    /** Nothing could be read; the screen offers to try again or type the values. */
    data class Failed(val id: String, val failure: AiFailure, val cloud: Boolean = false) : ReadState
    /** The draft claim [id] is saved and ready for review. */
    data class Done(val id: String) : ReadState

    val claimId: String? get() = when (this) {
        Idle -> null
        is Reading -> id
        is NeedsConsent -> id
        is Failed -> id
        is Done -> id
    }
}

/**
 * Reads a saved receipt photo and saves the draft claim. On this phone first; the cloud
 * only through [startInCloud], which the consent screen calls. Lives in the app scope so a
 * rotation does not restart the read. Nothing read is logged.
 */
class ReceiptReader(
    private val ai: ClaimAi,
    private val photos: ReceiptPhotos,
    private val claims: ClaimRepository,
    private val profiles: ProfileRepository,
    private val scope: CoroutineScope,
    /** The last known on-device model status, or null before the first check. */
    private val modelStatus: () -> OnDeviceStatus?,
    /** The debug "act as a phone with no on-device model" switch. */
    private val simulateNoModel: suspend () -> Boolean,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val _state = MutableStateFlow<ReadState>(ReadState.Idle)
    val state: StateFlow<ReadState> = _state.asStateFlow()
    private var job: Job? = null

    /** Starts reading claim [id]'s photo on this phone, unless that already ran or is running (pass [again] to retry). */
    fun start(id: String, again: Boolean = false) {
        val current = _state.value
        if (current.claimId == id && !(again && current !is ReadState.Reading)) return
        job?.cancel()
        job = scope.launch { readOnDevice(id) }
    }

    /** Sends the photo to the cloud once. Only the consent screen calls this, after the user chose it. */
    fun startInCloud(id: String) {
        job?.cancel()
        _state.value = ReadState.Reading(id, 1, cloud = true)
        job = scope.launch { readInCloud(id) }
    }

    fun cancel() {
        job?.cancel()
        job = null
        _state.value = ReadState.Idle
    }

    /** Saves an empty draft for [id] so the user can type the values from the photo. */
    suspend fun saveEmptyDraft(id: String) {
        cancel()
        saveDraft(id, ReceiptDraft.EMPTY, ReadBy.Hand, partial = false)
    }

    private suspend fun readOnDevice(id: String) {
        _state.value = ReadState.Reading(id, 1)
        if (simulateNoModel() || modelStatus() == OnDeviceStatus.Unavailable) {
            _state.value = ReadState.NeedsConsent(id)
            return
        }
        val bitmap = loadPhoto(id) ?: return
        val header = ai.extractHeader(bitmap)
        if (header is AiResult.Failure && header.failure.kind in STOPS) {
            recycle(bitmap)
            _state.value = stopped(id, header.failure)
            return
        }
        _state.value = ReadState.Reading(id, 2)
        val procedures = ai.extractProcedures(bitmap)
        recycle(bitmap)
        if (header is AiResult.Failure && procedures is AiResult.Failure) {
            _state.value = stopped(id, if (procedures.failure.kind in STOPS) procedures.failure else header.failure)
            return
        }
        val answeredBy = (header as? AiResult.Success)?.answeredBy ?: (procedures as? AiResult.Success)?.answeredBy
        val draft = ReceiptParser.parse((header as? AiResult.Success)?.value, (procedures as? AiResult.Success)?.value)
        saveDraft(
            id = id,
            draft = draft,
            readBy = if (answeredBy == AnsweredBy.Cloud) ReadBy.Cloud else ReadBy.OnDevice,
            partial = header is AiResult.Failure || procedures is AiResult.Failure,
        )
        _state.value = ReadState.Done(id)
    }

    private suspend fun readInCloud(id: String) {
        val bitmap = loadPhoto(id, cloud = true) ?: return
        val result = ai.extractReceiptInCloud(bitmap)
        recycle(bitmap)
        when (result) {
            is AiResult.Failure -> _state.value = ReadState.Failed(id, result.failure, cloud = true)
            is AiResult.Success -> {
                val draft = ReceiptParser.parse(result.value.header(), result.value.lines())
                saveDraft(id, draft, ReadBy.Cloud, partial = false)
                _state.value = ReadState.Done(id)
            }
        }
    }

    /** A phone with no on-device model goes to the consent screen instead of an error. */
    private fun stopped(id: String, failure: AiFailure): ReadState {
        val status = modelStatus()
        val noModel = failure.kind == AiFailure.Kind.ModelUnavailable &&
            status != OnDeviceStatus.Downloading && status != OnDeviceStatus.Downloadable
        return if (noModel) ReadState.NeedsConsent(id) else ReadState.Failed(id, failure)
    }

    private suspend fun loadPhoto(id: String, cloud: Boolean = false): Bitmap? {
        val bitmap = withContext(Dispatchers.IO) {
            photos.read(id)?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
        }
        if (bitmap == null) _state.value = ReadState.Failed(id, AiFailure(AiFailure.Kind.Unknown, "photo"), cloud)
        return bitmap
    }

    private suspend fun saveDraft(id: String, draft: ReceiptDraft, readBy: ReadBy, partial: Boolean) {
        val profile = (profiles.state.first { it is ProfileState.Ready } as ProfileState.Ready).profile
        claims.upsert(ReceiptToClaim.build(id, draft, readBy, partial, profile, now()))
    }

    private fun recycle(bitmap: Bitmap) {
        if (!bitmap.isRecycled) bitmap.recycle()
    }

    private companion object {
        /** Failures where trying the second request, or showing a half-empty review, makes no sense. */
        val STOPS = setOf(
            AiFailure.Kind.FirebaseNotConfigured,
            AiFailure.Kind.ModelUnavailable,
            AiFailure.Kind.Busy,
            AiFailure.Kind.QuotaExceeded,
            AiFailure.Kind.BackgroundBlocked,
        )
    }
}
