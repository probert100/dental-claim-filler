package org.syntheticdreams.dentalclaimfiller.ui.reading

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.syntheticdreams.dentalclaimfiller.DentalClaimApp
import org.syntheticdreams.dentalclaimfiller.R
import org.syntheticdreams.dentalclaimfiller.ai.AiFailure
import org.syntheticdreams.dentalclaimfiller.ai.OnDeviceModelState
import org.syntheticdreams.dentalclaimfiller.ai.OnDeviceStatus
import org.syntheticdreams.dentalclaimfiller.extract.ImagePrep
import org.syntheticdreams.dentalclaimfiller.extract.ReadState
import org.syntheticdreams.dentalclaimfiller.ui.components.FormScreen
import org.syntheticdreams.dentalclaimfiller.ui.components.NoticeCard
import org.syntheticdreams.dentalclaimfiller.ui.components.PrimaryButton
import org.syntheticdreams.dentalclaimfiller.ui.components.QuietButton
import org.syntheticdreams.dentalclaimfiller.ui.components.ScreenHeader
import org.syntheticdreams.dentalclaimfiller.ui.components.SecondaryButton
import org.syntheticdreams.dentalclaimfiller.ui.theme.DcColors
import org.syntheticdreams.dentalclaimfiller.ui.theme.DcShapes

/**
 * Extraction in progress (a state the designs do not show). Reads the saved photo on this
 * phone, then opens the review screen. If it cannot be read, the user can try again or
 * type the values; M5 adds the cloud option here.
 */
@Composable
fun ReadingScreen(app: DentalClaimApp, id: String, onRead: (String) -> Unit, onCancel: () -> Unit) {
    val reader = app.receiptReader
    val state by reader.state.collectAsState()
    val model by app.onDeviceModel.state.collectAsState()
    val scope = rememberCoroutineScope()
    var photoVersion by rememberSaveable { mutableIntStateOf(0) }
    var photo by remember { mutableStateOf<Bitmap?>(null) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(id) { reader.start(id) }
    LaunchedEffect(state) {
        if (state is ReadState.Done && (state as ReadState.Done).id == id) onRead(id)
    }
    LaunchedEffect(id, photoVersion) {
        photo = withContext(Dispatchers.IO) {
            app.receiptPhotos.read(id)?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
        }
    }

    val cancel = {
        reader.cancel()
        app.appScope.launch(Dispatchers.IO) { app.receiptPhotos.delete(id) }
        onCancel()
    }
    BackHandler(onBack = cancel)

    fun rotate() {
        if (busy) return
        busy = true
        scope.launch {
            reader.cancel()
            withContext(Dispatchers.IO) {
                app.receiptPhotos.read(id)?.let { app.receiptPhotos.save(id, ImagePrep.rotateJpeg(it)) }
            }
            photoVersion++
            busy = false
            reader.start(id, again = true)
        }
    }

    fun byHand() {
        if (busy) return
        busy = true
        scope.launch {
            reader.saveEmptyDraft(id)
            onRead(id)
        }
    }

    FormScreen {
        ScreenHeader(title = stringResource(R.string.reading_title), onBack = cancel, backLabel = stringResource(R.string.back))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(320.dp)
                .clip(DcShapes.Card)
                .background(DcColors.Surface)
                .border(1.dp, DcColors.Border, DcShapes.Card),
            contentAlignment = Alignment.Center,
        ) {
            photo?.let {
                Image(
                    bitmap = it.asImageBitmap(),
                    contentDescription = stringResource(R.string.receipt_photo),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().padding(8.dp),
                )
            }
        }

        val current = state
        val failure = (current as? ReadState.Failed)?.takeIf { it.id == id }?.failure
        if (failure == null) {
            val step = (current as? ReadState.Reading)?.takeIf { it.id == id }?.step ?: 1
            ReadingProgress(step)
            Text(
                stringResource(R.string.reading_caption),
                style = MaterialTheme.typography.bodySmall,
                color = DcColors.Muted,
            )
            SecondaryButton(stringResource(R.string.reading_rotate), onClick = ::rotate)
            QuietButton(stringResource(R.string.enter_by_hand), onClick = ::byHand)
        } else {
            NoticeCard(failureText(failure, model))
            if (canRetry(failure, model)) {
                PrimaryButton(stringResource(R.string.try_again), onClick = { reader.start(id, again = true) })
                SecondaryButton(stringResource(R.string.reading_rotate), onClick = ::rotate)
                QuietButton(stringResource(R.string.enter_by_hand), onClick = ::byHand)
            } else {
                PrimaryButton(stringResource(R.string.enter_by_hand), onClick = ::byHand)
            }
        }
    }
}

@Composable
private fun ReadingProgress(step: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(DcShapes.Card)
            .background(DcColors.PrimaryTint)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        CircularProgressIndicator(color = DcColors.Primary, strokeWidth = 2.5.dp, modifier = Modifier.size(24.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(R.string.reading_on_device), style = MaterialTheme.typography.titleMedium, color = DcColors.Primary)
            Text(
                stringResource(if (step == 1) R.string.reading_step_header else R.string.reading_step_lines),
                style = MaterialTheme.typography.bodySmall,
                color = DcColors.Ink,
            )
        }
    }
}

private fun canRetry(failure: AiFailure, model: OnDeviceModelState): Boolean = when (failure.kind) {
    AiFailure.Kind.FirebaseNotConfigured, AiFailure.Kind.QuotaExceeded -> false
    AiFailure.Kind.ModelUnavailable -> model.status == OnDeviceStatus.Downloading
    else -> true
}

@Composable
private fun failureText(failure: AiFailure, model: OnDeviceModelState): String = when (failure.kind) {
    AiFailure.Kind.FirebaseNotConfigured -> stringResource(R.string.reading_failed_no_firebase)
    AiFailure.Kind.ModelUnavailable -> {
        val total = model.bytesToDownload
        if (model.status == OnDeviceStatus.Downloading && total != null && total > 0) {
            stringResource(R.string.reading_failed_downloading_progress, (model.bytesDownloaded ?: 0) / 1_000_000, total / 1_000_000)
        } else if (model.status == OnDeviceStatus.Downloading) {
            stringResource(R.string.reading_failed_downloading)
        } else {
            stringResource(R.string.reading_failed_unavailable)
        }
    }
    AiFailure.Kind.Busy -> stringResource(R.string.reading_failed_busy)
    AiFailure.Kind.QuotaExceeded -> stringResource(R.string.reading_failed_quota)
    AiFailure.Kind.BackgroundBlocked -> stringResource(R.string.reading_failed_background)
    else -> stringResource(R.string.reading_failed_other)
}
