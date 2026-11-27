package org.syntheticdreams.dentalclaimfiller.ui.debug

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.syntheticdreams.dentalclaimfiller.DentalClaimApp
import org.syntheticdreams.dentalclaimfiller.data.ProfileState
import org.syntheticdreams.dentalclaimfiller.pdf.ClaimFormInput
import org.syntheticdreams.dentalclaimfiller.pdf.FormLine
import org.syntheticdreams.dentalclaimfiller.pdf.MadePdf
import org.syntheticdreams.dentalclaimfiller.pdf.TemplateState
import org.syntheticdreams.dentalclaimfiller.ui.pdf.PdfActions
import org.syntheticdreams.dentalclaimfiller.ui.theme.DcColors
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Debug-only M3 check: fills the imported form from the saved profile with made-up
 * procedure rows (codes D9901 and up, "Test row n"), then opens, shares or prints it.
 */
@Composable
fun PdfTestScreen(app: DentalClaimApp, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val profileState by app.profileRepository.state.collectAsState()
    val templateState by app.claimFormTemplate.state.collectAsState()
    val profile = (profileState as? ProfileState.Ready)?.profile

    var rows by rememberSaveable { mutableIntStateOf(10) }
    var patientIndex by rememberSaveable { mutableIntStateOf(-1) }
    var busy by remember { mutableStateOf(false) }
    var made by remember { mutableStateOf<MadePdf?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    val blockers = buildList {
        if (templateState !is TemplateState.Ready) add("Import a claim form on the profile screen.")
        if (profile?.subscriber?.isSetUp != true) add("Save the subscriber's name on the profile screen.")
        if (profile?.dentists.isNullOrEmpty()) add("Add a dentist on the profile screen.")
    }

    fun withExport(action: (File) -> Unit) {
        val id = made?.id ?: return
        scope.launch {
            try {
                action(withContext(Dispatchers.IO) { app.filledForms.exportForSharing(id, "claim-form-test.pdf") })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = "Could not export: ${e::class.simpleName}"
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DcColors.Ground)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TextButton(onClick = onBack) { Text("Back") }
        Text("PDF fill test", style = MaterialTheme.typography.headlineSmall, color = DcColors.Ink)
        Text("Debug build only. Rows use made-up codes.", style = MaterialTheme.typography.bodySmall, color = DcColors.Muted)
        blockers.forEach { Text(it, color = DcColors.Error) }

        if (profile != null) {
            val patients = listOf(-1 to "${profile.subscriber.fullName} (self)") +
                profile.family.mapIndexed { i, m -> i to m.fullName }
            Text("Patient", style = MaterialTheme.typography.labelLarge)
            patients.forEach { (index, name) ->
                val selected = index == patientIndex
                OutlinedButton(onClick = { patientIndex = index }) { Text(if (selected) "● $name" else name) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(2, 10).forEach { n ->
                OutlinedButton(onClick = { rows = n }) { Text(if (rows == n) "● $n rows" else "$n rows") }
            }
        }

        Button(
            enabled = blockers.isEmpty() && !busy && profile != null,
            onClick = {
                val p = profile ?: return@Button
                busy = true
                message = null
                scope.launch {
                    try {
                        val lines = (1..rows).map { FormLine("D99%02d".format(it), "Test row $it", 1_000L * it) }
                        val input = ClaimFormInput(
                            subscriber = p.subscriber,
                            patient = p.family.getOrNull(patientIndex),
                            dentist = p.dentists.first(),
                            dateOfService = LocalDate.now().format(DateTimeFormatter.ofPattern("MM/dd/yyyy")),
                            lines = lines,
                            totalCents = lines.sumOf { it.feeCents },
                        )
                        made = app.claimPdfMaker.make("debug-test", input)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        message = "Fill failed: ${e::class.simpleName}"
                    } finally {
                        busy = false
                    }
                }
            },
        ) { Text(if (busy) "Filling…" else "Fill test claim") }

        made?.let {
            Text("${it.filledBoxes} boxes filled · ${it.missingFields.size} mapped fields missing from this form", color = DcColors.Ink)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { withExport { f -> if (!PdfActions.open(context, f)) message = "No PDF viewer on this phone." } }) { Text("Open") }
                OutlinedButton(onClick = { withExport { f -> PdfActions.share(context, f, "Share claim form") } }) { Text("Share") }
                OutlinedButton(onClick = { withExport { f -> PdfActions.print(context, f, "Claim form") } }) { Text("Print") }
            }
        }
        message?.let { Text(it, color = DcColors.Error) }
    }
}
