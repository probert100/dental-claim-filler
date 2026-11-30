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
import org.syntheticdreams.dentalclaimfiller.ai.ReceiptView
import org.syntheticdreams.dentalclaimfiller.data.ClaimRepository
import org.syntheticdreams.dentalclaimfiller.data.ProfileRepository
import org.syntheticdreams.dentalclaimfiller.data.ProfileState
import org.syntheticdreams.dentalclaimfiller.data.ReadBy
import org.syntheticdreams.dentalclaimfiller.data.ReceiptPhotos

sealed interface ReadState {
    data object Idle : ReadState
    /**
     * [step] is 1 while reading the header, 2 while reading the procedure lines. [cloud] after
     * consent. When the receipt is read in parts, step 2 is on strip [part] of [parts].
     */
    data class Reading(val id: String, val step: Int, val cloud: Boolean = false, val part: Int = 0, val parts: Int = 0) : ReadState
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
    /** The claim whose photo is being read in parts, so a retry or a rotation keeps doing that. */
    private var inPartsId: String? = null

    /**
     * Starts reading claim [id]'s photo on this phone, unless that already ran or is running
     * (pass [again] to retry). [inParts] cleans the photo up and reads it strip by strip:
     * slower, for long or faint receipts. Null keeps what the last read of this claim did.
     */
    fun start(id: String, again: Boolean = false, inParts: Boolean? = null) {
        val current = _state.value
        if (current.claimId == id && !(again && current !is ReadState.Reading)) return
        when (inParts) {
            true -> inPartsId = id
            false -> if (inPartsId == id) inPartsId = null
            null -> Unit
        }
        job?.cancel()
        job = scope.launch { readOnDevice(id, inParts = inPartsId == id) }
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

    private suspend fun readOnDevice(id: String, inParts: Boolean) {
        _state.value = ReadState.Reading(id, 1)
        if (simulateNoModel() || modelStatus() == OnDeviceStatus.Unavailable) {
            _state.value = ReadState.NeedsConsent(id)
            return
        }
        val bitmap = loadPhoto(id) ?: return
        if (inParts) return readInParts(id, bitmap)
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

    /**
     * The same two steps on a cleaned-up photo ([InkCleanup]). On a tick-box receipt only the
     * rows with a fee written on them are shown to the model ([PricedRows]); any other receipt
     * is read strip by strip ([Bands]). Rows and strips are cut from the larger copy of the
     * photo when there is one. Still on this phone only.
     */
    private suspend fun readInParts(id: String, photo: Bitmap) {
        val page = withContext(Dispatchers.Default) { ImagePrep.cleaned(photo) }
        val header = ai.extractHeader(page.bitmap).orIfRefused { ai.extractHeader(photo) }
        recycle(page.bitmap)
        if (header is AiResult.Failure && header.failure.kind in STOPS) {
            recycle(photo)
            _state.value = stopped(id, header.failure)
            return
        }

        val bands = Bands.split(page.rowInk, photo.width, Bands.count(photo.width, photo.height))
        val source = loadLargerCopy(id, photo) ?: photo
        val read = mutableListOf<Pair<Band, List<ProcedureLine>>>()
        var answeredBy = (header as? AiResult.Success)?.answeredBy
        var failed: AiFailure? = null
        try {
            when (val rows = readPricedRows(id, source)) {
                is RowsRead.Stopped -> {
                    _state.value = stopped(id, rows.failure)
                    return
                }
                is RowsRead.Lines -> {
                    val draft = ReceiptParser.parse((header as? AiResult.Success)?.value, ProcedureLines(rows.lines))
                    val by = answeredBy ?: rows.answeredBy
                    saveDraft(
                        id = id,
                        draft = draft,
                        readBy = if (by == AnsweredBy.Cloud) ReadBy.Cloud else ReadBy.OnDevice,
                        partial = header is AiResult.Failure || rows.partial,
                        handwrittenFees = true,
                    )
                    _state.value = ReadState.Done(id)
                    return
                }
                null -> Unit // Not a tick-box receipt, or its rows could not be read: strip by strip.
            }
            for ((index, band) in bands.withIndex()) {
                _state.value = ReadState.Reading(id, 2, part = index + 1, parts = bands.size)
                val shows = if (bands.size > 1) ReceiptView.Strip else ReceiptView.Whole
                val strip = withContext(Dispatchers.Default) { ImagePrep.bandOf(source, band, photo.height) }
                val result = ai.extractProcedures(strip, shows).orIfRefused {
                    val asTaken = withContext(Dispatchers.Default) { ImagePrep.bandOf(source, band, photo.height, clean = false) }
                    ai.extractProcedures(asTaken, shows).also { recycle(asTaken) }
                }
                recycle(strip)
                when (result) {
                    is AiResult.Success -> {
                        answeredBy = answeredBy ?: result.answeredBy
                        read += band to result.value.procedures
                    }
                    is AiResult.Failure -> {
                        if (result.failure.kind in STOPS) {
                            _state.value = stopped(id, result.failure)
                            return
                        }
                        failed = result.failure
                        read += band to emptyList()
                    }
                }
            }
        } finally {
            recycle(source)
            recycle(photo)
        }

        val lastFailure = failed
        if (header is AiResult.Failure && lastFailure != null && read.all { it.second.isEmpty() }) {
            _state.value = stopped(id, lastFailure)
            return
        }
        val draft = ReceiptParser.parse((header as? AiResult.Success)?.value, ProcedureLines(Bands.merge(read)))
        saveDraft(
            id = id,
            draft = draft,
            readBy = if (answeredBy == AnsweredBy.Cloud) ReadBy.Cloud else ReadBy.OnDevice,
            partial = header is AiResult.Failure || lastFailure != null,
        )
        _state.value = ReadState.Done(id)
    }

    private sealed interface RowsRead {
        /** [partial] when a picture failed or the model returned a different number of rows than it was shown. */
        class Lines(val lines: List<ProcedureLine>, val answeredBy: AnsweredBy?, val partial: Boolean) : RowsRead
        class Stopped(val failure: AiFailure) : RowsRead
    }

    /**
     * Finds the rows of [source] with a fee written on them and reads only those. Null when
     * there are none (the receipt is not a tick-box form) or nothing could be read from them.
     */
    private suspend fun readPricedRows(id: String, source: Bitmap): RowsRead? {
        val pictures = withContext(Dispatchers.Default) {
            try {
                ImagePrep.pricedRows(source)
            } catch (e: OutOfMemoryError) {
                emptyList()
            }
        }
        if (pictures.isEmpty()) return null
        val lines = mutableListOf<ProcedureLine>()
        var answeredBy: AnsweredBy? = null
        var partial = false
        try {
            for ((index, picture) in pictures.withIndex()) {
                _state.value = ReadState.Reading(id, 2, part = index + 1, parts = pictures.size)
                val result = ai.extractProcedures(picture.clean, ReceiptView.Rows)
                    .orIfRefused { ai.extractProcedures(picture.asTaken, ReceiptView.Rows) }
                when (result) {
                    is AiResult.Success -> {
                        answeredBy = answeredBy ?: result.answeredBy
                        lines += result.value.procedures
                        if (result.value.procedures.size != picture.rows) partial = true
                    }
                    is AiResult.Failure -> {
                        if (result.failure.kind in STOPS) return RowsRead.Stopped(result.failure)
                        partial = true
                    }
                }
            }
        } finally {
            pictures.forEach {
                recycle(it.clean)
                recycle(it.asTaken)
            }
        }
        return if (lines.isEmpty()) null else RowsRead.Lines(lines, answeredBy, partial)
    }

    /**
     * AICore's input check sometimes refuses a cleaned-up picture whose original it accepts
     * (seen on the S25), so a refused request is tried once more with the picture as taken.
     */
    private suspend fun <T> AiResult<T>.orIfRefused(asTaken: suspend () -> AiResult<T>): AiResult<T> =
        if (this is AiResult.Failure && failure.kind == AiFailure.Kind.InputRefused) asTaken() else this

    /** The larger copy of [photo], or null when there is none or it shows a different shape. */
    private suspend fun loadLargerCopy(id: String, photo: Bitmap): Bitmap? = withContext(Dispatchers.IO) {
        val larger = try {
            photos.readFull(id)?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
        } catch (e: OutOfMemoryError) {
            null
        } ?: return@withContext null
        val sameShape = larger.height > photo.height &&
            Math.abs(larger.width.toFloat() / larger.height - photo.width.toFloat() / photo.height) < 0.02f
        if (sameShape) larger else null.also { larger.recycle() }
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

    private suspend fun saveDraft(id: String, draft: ReceiptDraft, readBy: ReadBy, partial: Boolean, handwrittenFees: Boolean = false) {
        val profile = (profiles.state.first { it is ProfileState.Ready } as ProfileState.Ready).profile
        claims.upsert(ReceiptToClaim.build(id, draft, readBy, partial, profile, now(), handwrittenFees))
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
