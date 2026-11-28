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
import org.syntheticdreams.dentalclaimfiller.data.ClaimRepository
import org.syntheticdreams.dentalclaimfiller.data.ProfileRepository
import org.syntheticdreams.dentalclaimfiller.data.ProfileState
import org.syntheticdreams.dentalclaimfiller.data.ReadBy
import org.syntheticdreams.dentalclaimfiller.data.ReceiptPhotos

sealed interface ReadState {
    data object Idle : ReadState
    /** [step] is 1 while reading the header, 2 while reading the procedure lines. */
    data class Reading(val id: String, val step: Int) : ReadState
    /** Nothing could be read; the screen offers to try again or type the values. */
    data class Failed(val id: String, val failure: AiFailure) : ReadState
    /** The draft claim [id] is saved and ready for review. */
    data class Done(val id: String) : ReadState
}

/**
 * Reads a saved receipt photo with the on-device model and saves the draft claim. Lives in
 * the app scope so a rotation does not restart the read. Nothing read is logged.
 */
class ReceiptReader(
    private val ai: ClaimAi,
    private val photos: ReceiptPhotos,
    private val claims: ClaimRepository,
    private val profiles: ProfileRepository,
    private val scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val _state = MutableStateFlow<ReadState>(ReadState.Idle)
    val state: StateFlow<ReadState> = _state.asStateFlow()
    private var job: Job? = null

    /** Starts reading claim [id]'s photo, unless that already ran or is running (pass [again] to retry). */
    fun start(id: String, again: Boolean = false) {
        val current = _state.value
        val sameId = when (current) {
            ReadState.Idle -> false
            is ReadState.Reading -> current.id == id
            is ReadState.Failed -> current.id == id
            is ReadState.Done -> current.id == id
        }
        if (sameId && !(again && current !is ReadState.Reading)) return
        job?.cancel()
        job = scope.launch { read(id) }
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

    private suspend fun read(id: String) {
        _state.value = ReadState.Reading(id, 1)
        val bitmap = withContext(Dispatchers.IO) {
            photos.read(id)?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
        }
        if (bitmap == null) {
            _state.value = ReadState.Failed(id, AiFailure(AiFailure.Kind.Unknown, "photo"))
            return
        }
        val header = ai.extractHeader(bitmap)
        if (header is AiResult.Failure && header.failure.kind in STOPS) {
            _state.value = ReadState.Failed(id, header.failure)
            return
        }
        _state.value = ReadState.Reading(id, 2)
        val procedures = ai.extractProcedures(bitmap)
        recycle(bitmap)
        if (header is AiResult.Failure && procedures is AiResult.Failure) {
            _state.value = ReadState.Failed(id, if (procedures.failure.kind in STOPS) procedures.failure else header.failure)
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
