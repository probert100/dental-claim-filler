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
 * phone, then opens the review screen. A phone with no on-device model goes to the consent
 * screen instead ([onNeedsConsent]); after a failure the user can try again, type the
 * values, or choose the cloud, which also goes through consent.
 */
@Composable
fun ReadingScreen(
    app: DentalClaimApp,
    id: String,
    onRead: (String) -> Unit,
    onNeedsConsent: () -> Unit,
    onCancel: () -> Unit,
) {
    val reader = app.receiptReader
    val state by reader.state.collectAsState()
    val model by app.onDeviceModel.state.collectAsState()
    val scope = rememberCoroutineScope()
    var photoVersion by rememberSaveable { mutableIntStateOf(0) }
    var photo by remember { mutableStateOf<Bitmap?>(null) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(id) { reader.start(id) }
    LaunchedEffect(state) {
        val now = state
        if (now is ReadState.Done && now.id == id) onRead(id)
        if (now is ReadState.NeedsConsent && now.id == id) onNeedsConsent()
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
            ImagePrep.turnAndCrop(app.receiptPhotos, id, quarterTurns = 1, crop = null)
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
        val failed = (current as? ReadState.Failed)?.takeIf { it.id == id }
        val reading = (current as? ReadState.Reading)?.takeIf { it.id == id }
        when {
            failed == null && reading?.cloud == true -> {
                ReadingProgress(step = 1, cloud = true, part = 0, parts = 0)
                Text(stringResource(R.string.reading_caption_cloud), style = MaterialTheme.typography.bodySmall, color = DcColors.Muted)
            }
            failed == null -> {
                ReadingProgress(reading?.step ?: 1, cloud = false, part = reading?.part ?: 0, parts = reading?.parts ?: 0)
                Text(
                    stringResource(R.string.reading_caption),
                    style = MaterialTheme.typography.bodySmall,
                    color = DcColors.Muted,
                )
                SecondaryButton(stringResource(R.string.reading_rotate), onClick = ::rotate)
                QuietButton(stringResource(R.string.enter_by_hand), onClick = ::byHand)
            }
            failed.cloud -> {
                // Trying again sends the photo again, so it goes back through consent.
                NoticeCard(cloudFailureText(failed.failure))
                PrimaryButton(stringResource(R.string.try_again), onClick = onNeedsConsent)
                SecondaryButton(stringResource(R.string.enter_by_hand), onClick = ::byHand)
            }
            else -> {
                val failure = failed.failure
                NoticeCard(failureText(failure, model))
                val cloudOffer = offersCloud(failure)
                if (canRetry(failure, model)) {
                    PrimaryButton(stringResource(R.string.try_again), onClick = { reader.start(id, again = true) })
                    if (cloudOffer) CloudOfferButton(onNeedsConsent)
                    SecondaryButton(stringResource(R.string.reading_rotate), onClick = ::rotate)
                    QuietButton(stringResource(R.string.enter_by_hand), onClick = ::byHand)
                } else {
                    PrimaryButton(stringResource(R.string.enter_by_hand), onClick = ::byHand)
                    if (cloudOffer) CloudOfferButton(onNeedsConsent)
                }
            }
        }
    }
}

/** Opens the consent screen; nothing is sent from here. Outlined in the cloud colour. */
@Composable
private fun CloudOfferButton(onClick: () -> Unit) {
    androidx.compose.material3.OutlinedButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().height(52.dp),
        shape = DcShapes.Button,
        border = androidx.compose.foundation.BorderStroke(1.dp, DcColors.Cloud),
        colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(containerColor = DcColors.Surface, contentColor = DcColors.Cloud),
    ) { Text(stringResource(R.string.reading_use_cloud), style = MaterialTheme.typography.labelLarge) }
}

@Composable
private fun ReadingProgress(step: Int, cloud: Boolean, part: Int, parts: Int) {
    val color = if (cloud) DcColors.Cloud else DcColors.Primary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(DcShapes.Card)
            .background(if (cloud) DcColors.CloudTint else DcColors.PrimaryTint)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        CircularProgressIndicator(color = color, strokeWidth = 2.5.dp, modifier = Modifier.size(24.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                stringResource(if (cloud) R.string.reading_in_cloud else R.string.reading_on_device),
                style = MaterialTheme.typography.titleMedium,
                color = color,
            )
            Text(
                when {
                    cloud -> stringResource(R.string.reading_step_cloud)
                    step == 1 -> stringResource(R.string.reading_step_header)
                    parts > 1 -> stringResource(R.string.reading_step_lines_part, part, parts)
                    else -> stringResource(R.string.reading_step_lines)
                },
                style = MaterialTheme.typography.bodySmall,
                color = DcColors.Ink,
            )
        }
    }
}

/** On-device failures where reading this receipt in the cloud is a sensible next step. */
private fun offersCloud(failure: AiFailure): Boolean = when (failure.kind) {
    AiFailure.Kind.FirebaseNotConfigured, AiFailure.Kind.BackgroundBlocked -> false
    else -> true
}

@Composable
private fun cloudFailureText(failure: AiFailure): String = when (failure.kind) {
    AiFailure.Kind.Offline -> stringResource(R.string.reading_failed_offline)
    AiFailure.Kind.FirebaseNotConfigured -> stringResource(R.string.reading_failed_no_firebase)
    else -> stringResource(R.string.reading_failed_cloud)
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
