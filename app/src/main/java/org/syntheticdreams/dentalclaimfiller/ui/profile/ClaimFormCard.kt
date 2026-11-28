package org.syntheticdreams.dentalclaimfiller.ui.profile

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.syntheticdreams.dentalclaimfiller.R
import org.syntheticdreams.dentalclaimfiller.ai.AiFailure
import org.syntheticdreams.dentalclaimfiller.ai.ClaimAi
import org.syntheticdreams.dentalclaimfiller.pdf.ClaimFormTemplate
import org.syntheticdreams.dentalclaimfiller.pdf.CloudMatchResult
import org.syntheticdreams.dentalclaimfiller.pdf.FormProblem
import org.syntheticdreams.dentalclaimfiller.pdf.TemplateState
import org.syntheticdreams.dentalclaimfiller.ui.components.ErrorText
import org.syntheticdreams.dentalclaimfiller.ui.theme.BodyFont
import org.syntheticdreams.dentalclaimfiller.ui.theme.DcColors
import org.syntheticdreams.dentalclaimfiller.ui.theme.DcShapes

/** "Claim form imported" card from Setup.dc.html, plus the not-yet-imported and error states. */
@Composable
fun ClaimFormCard(template: ClaimFormTemplate, ai: ClaimAi) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by template.state.collectAsState()
    var importing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    var matching by remember { mutableStateOf(false) }
    var matchNote by remember { mutableStateOf<String?>(null) }
    val resources = LocalContext.current.resources

    fun matchInCloud() {
        if (matching) return
        matching = true
        matchNote = null
        scope.launch {
            matchNote = when (val result = template.matchInCloud(ai)) {
                is CloudMatchResult.Done ->
                    if (result.added == 0) resources.getString(R.string.form_match_none)
                    else resources.getQuantityString(R.plurals.form_match_done, result.added, result.added)
                is CloudMatchResult.Failed -> resources.getString(
                    if (result.failure.kind == AiFailure.Kind.Offline) R.string.form_match_offline else R.string.form_match_failed,
                )
            }
            matching = false
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        importing = true
        error = null
        matchNote = null
        scope.launch {
            try {
                template.import(context.contentResolver, uri)
            } catch (e: CancellationException) {
                throw e
            } catch (e: FormProblem) {
                error = when (e.kind) {
                    FormProblem.Kind.NotAPdf -> R.string.form_error_not_pdf
                    FormProblem.Kind.PasswordProtected -> R.string.form_error_password
                    FormProblem.Kind.NoFormFields -> R.string.form_error_no_fields
                }
            } catch (e: Exception) {
                error = R.string.form_error_other
            } finally {
                importing = false
            }
        }
    }

    val ready = state as? TemplateState.Ready
    val title: String
    val body: String
    when {
        importing -> {
            title = stringResource(R.string.form_checking)
            body = ""
        }
        ready == null -> {
            title = stringResource(R.string.form_card_none_title)
            body = stringResource(R.string.form_card_none_body)
        }
        ready.info.fullMatch && ready.info.cloudMatched == 0 -> {
            title = stringResource(R.string.form_card_title)
            body = stringResource(R.string.form_card_full, ready.info.version, ready.info.matchedFields)
        }
        ready.info.fullMatch -> {
            title = stringResource(R.string.form_card_title)
            body = stringResource(R.string.form_card_cloud, ready.info.version, ready.info.totalMatched, ready.info.cloudMatched)
        }
        ready.info.cloudMatched > 0 -> {
            title = stringResource(R.string.form_card_title)
            body = stringResource(R.string.form_card_partial_cloud, ready.info.totalMatched, ready.info.expectedFields, ready.info.cloudMatched)
        }
        else -> {
            title = stringResource(R.string.form_card_title)
            body = stringResource(R.string.form_card_partial, ready.info.matchedFields, ready.info.expectedFields)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(DcShapes.Card)
            .background(DcColors.Surface)
            .border(1.dp, DcColors.Border, DcShapes.Card)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, fontFamily = BodyFont, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = DcColors.Ink)
                if (body.isNotEmpty()) Text(body, style = MaterialTheme.typography.bodySmall, color = DcColors.Muted)
            }
            OutlinedButton(
                onClick = { picker.launch(arrayOf("application/pdf")) },
                enabled = !importing && state != TemplateState.Loading,
                modifier = Modifier.height(44.dp),
                shape = DcShapes.Input,
                border = BorderStroke(1.dp, DcColors.BorderStrong),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = DcColors.Surface, contentColor = DcColors.Ink),
            ) {
                Text(
                    stringResource(if (ready == null) R.string.form_import else R.string.form_replace),
                    fontFamily = BodyFont,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        error?.let { ErrorText(stringResource(it)) }
        if (ready != null && !ready.info.fullMatch && !importing) {
            // Only the blank form's field names are sent, and only when the user taps this.
            Text(stringResource(R.string.form_match_caption), style = MaterialTheme.typography.bodySmall, color = DcColors.Muted)
            OutlinedButton(
                onClick = ::matchInCloud,
                enabled = !matching,
                modifier = Modifier.fillMaxWidth().height(44.dp),
                shape = DcShapes.Input,
                border = BorderStroke(1.dp, DcColors.Cloud),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = DcColors.CloudTint, contentColor = DcColors.Cloud),
            ) {
                Text(
                    stringResource(if (matching) R.string.form_matching else R.string.form_match_cloud),
                    fontFamily = BodyFont,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        matchNote?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = DcColors.InkSoft) }
    }
}
