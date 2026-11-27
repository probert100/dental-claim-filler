package org.syntheticdreams.dentalclaimfiller.ui.debug

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import org.syntheticdreams.dentalclaimfiller.ai.AiResult
import org.syntheticdreams.dentalclaimfiller.ai.AnsweredBy
import org.syntheticdreams.dentalclaimfiller.ai.ClaimAi
import org.syntheticdreams.dentalclaimfiller.ai.OnDeviceModel
import org.syntheticdreams.dentalclaimfiller.ai.OnDeviceModelState
import org.syntheticdreams.dentalclaimfiller.extract.ImagePrep
import org.syntheticdreams.dentalclaimfiller.extract.ProcedureLines
import org.syntheticdreams.dentalclaimfiller.extract.ReceiptHeader
import org.syntheticdreams.dentalclaimfiller.extract.ReceiptParser
import org.syntheticdreams.dentalclaimfiller.ui.theme.DcColors
import org.syntheticdreams.dentalclaimfiller.ui.theme.DcShapes
import org.syntheticdreams.dentalclaimfiller.ui.theme.SectionLabelStyle

private val prettyJson = Json { prettyPrint = true }

/**
 * Debug-only M1 screen: pick a receipt photo, run both extraction requests on this phone,
 * and show the raw objects, which path answered and how long it took. Results are only
 * shown on screen, never logged. Replaced by the real flow in M4.
 */
@Composable
fun ExtractDebugScreen(ai: ClaimAi, model: OnDeviceModel, onBack: () -> Unit, onOpenPdfTest: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val modelState by model.state.collectAsState()

    var uri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var quarterTurns by rememberSaveable { mutableIntStateOf(0) }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var imageError by remember { mutableStateOf<String?>(null) }
    var running by remember { mutableStateOf(false) }
    var header by remember { mutableStateOf<AiResult<ReceiptHeader>?>(null) }
    var procedures by remember { mutableStateOf<AiResult<ProcedureLines>?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { picked ->
        if (picked != null) {
            uri = picked
            quarterTurns = 0
            header = null
            procedures = null
        }
    }

    LaunchedEffect(uri, quarterTurns) {
        val current = uri ?: return@LaunchedEffect
        imageError = null
        bitmap = try {
            ImagePrep.load(context, current, quarterTurns)
        } catch (e: Exception) {
            imageError = e::class.simpleName
            null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DcColors.Ground)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row {
            TextButton(onClick = onBack) { Text("Back") }
            TextButton(onClick = onOpenPdfTest) { Text("PDF fill test") }
        }
        Text("Extraction test", style = MaterialTheme.typography.headlineSmall, color = DcColors.Ink)
        Text(
            "Debug build only. Runs both requests with ONLY_ON_DEVICE.",
            style = MaterialTheme.typography.bodySmall,
            color = DcColors.Muted,
        )

        Section("On-device model") {
            Text(describe(modelState), style = MaterialTheme.typography.bodyMedium, color = DcColors.Ink)
            OutlinedButton(onClick = { model.refreshAndDownload() }) { Text("Check again") }
        }

        Section("Receipt photo") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) { Text("Pick photo") }
                OutlinedButton(enabled = uri != null, onClick = {
                    quarterTurns = (quarterTurns + 1) % 4
                    header = null
                    procedures = null
                }) { Text("Rotate 90°") }
            }
            imageError?.let { Text("Could not open image: $it", color = DcColors.Error) }
            bitmap?.let { bmp ->
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Prepared receipt photo",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                )
                Text("Sent to the model: ${bmp.width} × ${bmp.height} px", style = MaterialTheme.typography.bodySmall, color = DcColors.Muted)
            }
        }

        Button(
            enabled = bitmap != null && !running,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                val bmp = bitmap ?: return@Button
                running = true
                header = null
                procedures = null
                scope.launch {
                    try {
                        header = ai.extractHeader(bmp)
                        procedures = ai.extractProcedures(bmp)
                    } finally {
                        running = false
                    }
                }
            },
        ) { Text(if (running) "Reading…" else "Read receipt on this phone") }

        header?.let { result ->
            Section("Request 1: header") {
                ResultBody(result) { prettyJson.encodeToString(ReceiptHeader.serializer(), it) }
            }
        }
        procedures?.let { result ->
            Section("Request 2: procedures") {
                ResultBody(result) { prettyJson.encodeToString(ProcedureLines.serializer(), it) }
            }
        }
        if (header != null && procedures != null) {
            val draft = ReceiptParser.parse(
                (header as? AiResult.Success)?.value,
                (procedures as? AiResult.Success)?.value,
            )
            Section("After parsing") {
                Mono(
                    buildString {
                        appendLine("date: ${draft.dateOfService}")
                        draft.lines.forEach { appendLine("${it.code}  ${it.feeCents?.let(ReceiptParser::formatCents) ?: "? (${it.feeText})"}  ${it.description}") }
                        appendLine("dropped lines (bad code): ${draft.droppedLineCount}")
                        appendLine("lines total: ${draft.linesTotalCents?.let(ReceiptParser::formatCents) ?: "unknown"}")
                        append("total charged: ${draft.totalChargedCents?.let(ReceiptParser::formatCents) ?: "unknown"}")
                    },
                )
                if (draft.totalMismatch) Text("Warning: line fees do not add up to the total.", color = DcColors.Error)
            }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Surface(color = DcColors.Surface, shape = DcShapes.Card, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title.uppercase(), style = SectionLabelStyle)
            content()
        }
    }
}

@Composable
private fun <T> ResultBody(result: AiResult<T>, toJson: (T) -> String) {
    when (result) {
        is AiResult.Success -> {
            val path = if (result.answeredBy == AnsweredBy.OnDevice) "ON_DEVICE" else "IN_CLOUD"
            Text(
                "$path in ${"%.1f".format(result.elapsedMillis / 1000.0)} s",
                color = if (result.answeredBy == AnsweredBy.OnDevice) DcColors.Primary else DcColors.Cloud,
                style = MaterialTheme.typography.labelLarge,
            )
            Mono(toJson(result.value))
        }
        is AiResult.Failure -> Text(
            "Failed: ${result.failure.kind}" + (result.failure.detail?.let { " ($it)" } ?: ""),
            color = DcColors.Error,
        )
    }
}

@Composable
private fun Mono(text: String) {
    Text(text, fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 16.sp, color = DcColors.Ink)
}

private fun describe(state: OnDeviceModelState): String = buildString {
    append(state.status?.name ?: "Checking…")
    val total = state.bytesToDownload
    val done = state.bytesDownloaded
    if (total != null && total > 0) {
        append(" · ${(done ?: 0) / 1_000_000} of ${total / 1_000_000} MB")
    }
    state.downloadFailure?.let { append(" · download failed: ${it.kind}") }
}
