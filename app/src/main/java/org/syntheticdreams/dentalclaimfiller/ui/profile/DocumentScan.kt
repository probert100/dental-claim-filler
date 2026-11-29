package org.syntheticdreams.dentalclaimfiller.ui.profile

import android.content.ActivityNotFoundException
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.syntheticdreams.dentalclaimfiller.DentalClaimApp
import org.syntheticdreams.dentalclaimfiller.R
import org.syntheticdreams.dentalclaimfiller.ai.AiFailure
import org.syntheticdreams.dentalclaimfiller.ai.AiResult
import org.syntheticdreams.dentalclaimfiller.ai.AnsweredBy
import org.syntheticdreams.dentalclaimfiller.extract.DetailField
import org.syntheticdreams.dentalclaimfiller.extract.DocumentAnswer
import org.syntheticdreams.dentalclaimfiller.extract.DocumentKind
import org.syntheticdreams.dentalclaimfiller.extract.ImagePrep
import org.syntheticdreams.dentalclaimfiller.ui.components.Badge
import org.syntheticdreams.dentalclaimfiller.ui.components.DcCard
import org.syntheticdreams.dentalclaimfiller.ui.components.DcIcons
import org.syntheticdreams.dentalclaimfiller.ui.theme.BodyFont
import org.syntheticdreams.dentalclaimfiller.ui.theme.DcColors
import java.io.File

private sealed interface ScanState {
    data object Idle : ScanState
    data class Reading(val kind: DocumentKind, val cloud: Boolean) : ScanState
    data class AskCloud(val kind: DocumentKind, val phoneFailed: Boolean) : ScanState
    data class Done(val kind: DocumentKind, val fields: List<DetailField>, val answeredBy: AnsweredBy) : ScanState
    data class Failed(val kind: DocumentKind, val failure: AiFailure, val cloud: Boolean, val offerCloud: Boolean) : ScanState
    data class NotOpened(val kind: DocumentKind) : ScanState
}

/**
 * "Fill in from a photo" on Your details and on a family member. The photo is read on the
 * phone; the cloud is used only after the user agrees for that photo. The photo lives in
 * memory only: the camera's file is deleted at once and nothing is sealed or kept.
 * [onAnswer] puts the values into the unsaved draft and returns which fields it filled.
 */
@Composable
fun DocumentScanCard(
    app: DentalClaimApp,
    kinds: List<DocumentKind>,
    onAnswer: (DocumentAnswer) -> List<DetailField>,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val reader = app.documentReader
    val answer by rememberUpdatedState(onAnswer)
    var state by remember { mutableStateOf<ScanState>(ScanState.Idle) }
    var photo by remember { mutableStateOf<Bitmap?>(null) }
    // Kept across process death: the camera app may run long enough for this app to be stopped.
    var pendingCapture by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingKind by rememberSaveable { mutableStateOf<DocumentKind?>(null) }

    fun dropPhoto() {
        photo?.recycle()
        photo = null
    }
    DisposableEffect(Unit) { onDispose { dropPhoto() } }

    fun read(kind: DocumentKind, cloud: Boolean) {
        val image = photo ?: return
        state = ScanState.Reading(kind, cloud)
        scope.launch {
            state = when (val result = reader.read(kind, image, agreedToCloud = cloud)) {
                is AiResult.Success -> {
                    dropPhoto()
                    ScanState.Done(kind, answer(result.value), result.answeredBy)
                }
                is AiResult.Failure -> {
                    val offer = !cloud && reader.cloudCanHelp(result.failure)
                    if (!offer) dropPhoto()
                    ScanState.Failed(kind, result.failure, cloud, offerCloud = offer)
                }
            }
        }
    }

    fun open(kind: DocumentKind, uri: Uri, cleanup: File?) {
        dropPhoto()
        state = ScanState.Reading(kind, cloud = false)
        scope.launch {
            val image = try {
                ImagePrep.load(context, uri)
            } catch (e: Exception) {
                null
            } finally {
                withContext(Dispatchers.IO) { cleanup?.delete() }
            }
            if (image == null) {
                state = ScanState.NotOpened(kind)
                return@launch
            }
            photo = image
            if (reader.asksBeforeReading()) state = ScanState.AskCloud(kind, phoneFailed = false) else read(kind, cloud = false)
        }
    }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val file = pendingCapture?.let(::File)
        val kind = pendingKind
        pendingCapture = null
        if (taken && file != null && file.length() > 0 && kind != null) open(kind, Uri.fromFile(file), cleanup = file) else file?.delete()
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { picked ->
        val kind = pendingKind
        if (picked != null && kind != null) open(kind, picked, cleanup = null)
    }

    fun openGallery(kind: DocumentKind) {
        pendingKind = kind
        gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    fun takePhoto(kind: DocumentKind) {
        pendingKind = kind
        val file = File(app.captureDir.apply { mkdirs() }, "document-${System.currentTimeMillis()}.jpg")
        pendingCapture = file.absolutePath
        try {
            camera.launch(FileProvider.getUriForFile(context, "${context.packageName}.files", file))
        } catch (e: ActivityNotFoundException) {
            pendingCapture = null
            openGallery(kind)
        }
    }

    val busy = state is ScanState.Reading || state is ScanState.AskCloud
    DcCard(stringResource(R.string.scan_title)) {
        Text(stringResource(R.string.scan_caption), style = MaterialTheme.typography.bodyMedium, color = DcColors.Muted)
        kinds.forEach { kind ->
            val name = kindName(kind)
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(name, fontFamily = BodyFont, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = DcColors.Ink, modifier = Modifier.weight(1f))
                val photoLabel = stringResource(R.string.scan_photo_of, name.lowercase())
                TextButton(
                    onClick = { takePhoto(kind) },
                    enabled = !busy,
                    modifier = Modifier.semantics { contentDescription = photoLabel },
                ) {
                    Icon(DcIcons.Camera, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(" " + stringResource(R.string.scan_camera))
                }
                val galleryLabel = stringResource(R.string.scan_gallery_of, name.lowercase())
                TextButton(
                    onClick = { openGallery(kind) },
                    enabled = !busy,
                    modifier = Modifier.semantics { contentDescription = galleryLabel },
                ) { Text(stringResource(R.string.scan_gallery)) }
            }
            HorizontalDivider(color = DcColors.Divider, thickness = 1.dp)
        }
        ScanStatus(state, onCloud = { kind -> state = ScanState.AskCloud(kind, phoneFailed = true) })
    }

    (state as? ScanState.AskCloud)?.let { ask ->
        CloudConsentDialog(
            kind = ask.kind,
            phoneFailed = ask.phoneFailed,
            onSend = { read(ask.kind, cloud = true) },
            onDecline = {
                dropPhoto()
                state = ScanState.Idle
            },
        )
    }
}

@Composable
private fun kindName(kind: DocumentKind): String = stringResource(
    when (kind) {
        DocumentKind.InsuranceCard -> R.string.scan_insurance_card
        DocumentKind.DriverLicense -> R.string.scan_driver_license
    },
)

@Composable
private fun ScanStatus(state: ScanState, onCloud: (DocumentKind) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (state) {
            ScanState.Idle, is ScanState.AskCloud -> return@Column
            is ScanState.Reading -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = if (state.cloud) DcColors.Cloud else DcColors.Primary,
                )
                Text(
                    stringResource(if (state.cloud) R.string.scan_reading_cloud else R.string.scan_reading_phone, kindName(state.kind).lowercase()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = DcColors.InkSoft,
                )
            }
            is ScanState.Done -> {
                val cloud = state.answeredBy == AnsweredBy.Cloud
                Badge(
                    text = stringResource(if (cloud) R.string.scan_read_cloud else R.string.scan_read_phone),
                    color = if (cloud) DcColors.Cloud else DcColors.Primary,
                    tint = if (cloud) DcColors.CloudTint else DcColors.PrimaryTint,
                )
                val text = if (state.fields.isEmpty()) {
                    stringResource(R.string.scan_nothing_found, kindName(state.kind).lowercase())
                } else {
                    stringResource(R.string.scan_filled, kindName(state.kind).lowercase(), state.fields.map { fieldName(it) }.joinToString(", "))
                }
                Text(text, style = MaterialTheme.typography.bodyMedium, color = DcColors.InkSoft)
            }
            is ScanState.Failed -> {
                Text(failureText(state), style = MaterialTheme.typography.bodyMedium, color = DcColors.Error)
                if (state.offerCloud) {
                    TextButton(
                        onClick = { onCloud(state.kind) },
                        colors = ButtonDefaults.textButtonColors(contentColor = DcColors.Cloud),
                    ) { Text(stringResource(R.string.scan_use_cloud)) }
                }
            }
            is ScanState.NotOpened -> Text(stringResource(R.string.scan_not_opened), style = MaterialTheme.typography.bodyMedium, color = DcColors.Error)
        }
    }
}

@Composable
private fun failureText(state: ScanState.Failed): String = stringResource(
    when {
        state.failure.kind == AiFailure.Kind.Offline -> R.string.scan_failed_offline
        state.cloud -> R.string.scan_failed_cloud
        state.failure.kind == AiFailure.Kind.FirebaseNotConfigured -> R.string.scan_failed_no_ai
        state.failure.kind == AiFailure.Kind.ModelUnavailable -> R.string.scan_failed_no_model
        else -> R.string.scan_failed_phone
    },
)

@Composable
private fun fieldName(field: DetailField): String = stringResource(
    when (field) {
        DetailField.Name -> R.string.scan_field_name
        DetailField.DateOfBirth -> R.string.scan_field_dob
        DetailField.Gender -> R.string.scan_field_gender
        DetailField.SubscriberId -> R.string.scan_field_subscriber_id
        DetailField.GroupNumber -> R.string.scan_field_group
        DetailField.Employer -> R.string.scan_field_employer
        DetailField.Address -> R.string.scan_field_address
    },
)

/** Asked every time, before a card or license photo is sent anywhere. */
@Composable
private fun CloudConsentDialog(kind: DocumentKind, phoneFailed: Boolean, onSend: () -> Unit, onDecline: () -> Unit) {
    val name = kindName(kind).lowercase()
    AlertDialog(
        onDismissRequest = onDecline,
        title = { Text(stringResource(R.string.scan_consent_title, name)) },
        text = {
            Text(
                stringResource(if (phoneFailed) R.string.scan_consent_body_failed else R.string.scan_consent_body, name),
            )
        },
        confirmButton = {
            TextButton(onClick = onSend, colors = ButtonDefaults.textButtonColors(contentColor = DcColors.Cloud)) {
                Text(stringResource(R.string.consent_send))
            }
        },
        dismissButton = { TextButton(onClick = onDecline) { Text(stringResource(R.string.scan_consent_decline)) } },
        containerColor = DcColors.Surface,
    )
}
