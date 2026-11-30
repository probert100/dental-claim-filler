package org.syntheticdreams.dentalclaimfiller.ui.review

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.nullable
import org.syntheticdreams.dentalclaimfiller.DentalClaimApp
import org.syntheticdreams.dentalclaimfiller.R
import org.syntheticdreams.dentalclaimfiller.extract.CropRect
import org.syntheticdreams.dentalclaimfiller.extract.ImagePrep
import org.syntheticdreams.dentalclaimfiller.ui.components.ZoomableImage
import org.syntheticdreams.dentalclaimfiller.ui.components.rememberZoomState
import org.syntheticdreams.dentalclaimfiller.data.Claim
import org.syntheticdreams.dentalclaimfiller.data.ClaimLine
import org.syntheticdreams.dentalclaimfiller.data.ClaimsState
import org.syntheticdreams.dentalclaimfiller.data.Dentist
import org.syntheticdreams.dentalclaimfiller.data.DisplayText
import org.syntheticdreams.dentalclaimfiller.data.Profile
import org.syntheticdreams.dentalclaimfiller.data.ProfileState
import org.syntheticdreams.dentalclaimfiller.data.ReadBy
import org.syntheticdreams.dentalclaimfiller.data.patientName
import org.syntheticdreams.dentalclaimfiller.pdf.TemplateState
import org.syntheticdreams.dentalclaimfiller.ui.components.ConfirmRemoveDialog
import org.syntheticdreams.dentalclaimfiller.ui.components.DcDateField
import org.syntheticdreams.dentalclaimfiller.ui.components.DcDropdownField
import org.syntheticdreams.dentalclaimfiller.ui.components.DcIcons
import org.syntheticdreams.dentalclaimfiller.ui.components.DcTextField
import org.syntheticdreams.dentalclaimfiller.ui.components.ErrorText
import org.syntheticdreams.dentalclaimfiller.ui.components.FieldPair
import org.syntheticdreams.dentalclaimfiller.ui.components.FormScreen
import org.syntheticdreams.dentalclaimfiller.ui.components.IssueBanner
import org.syntheticdreams.dentalclaimfiller.ui.components.LoadingScreen
import org.syntheticdreams.dentalclaimfiller.ui.components.NoticeCard
import org.syntheticdreams.dentalclaimfiller.ui.components.PrimaryButton
import org.syntheticdreams.dentalclaimfiller.ui.components.SecondaryButton
import org.syntheticdreams.dentalclaimfiller.ui.components.QuietButton
import org.syntheticdreams.dentalclaimfiller.ui.components.ScreenHeader
import org.syntheticdreams.dentalclaimfiller.ui.components.jsonSaver
import org.syntheticdreams.dentalclaimfiller.ui.theme.AmountStyle
import org.syntheticdreams.dentalclaimfiller.ui.theme.BodyFont
import org.syntheticdreams.dentalclaimfiller.ui.theme.DcColors
import org.syntheticdreams.dentalclaimfiller.ui.theme.DcShapes
import org.syntheticdreams.dentalclaimfiller.ui.theme.SectionLabelStyle
import org.syntheticdreams.dentalclaimfiller.validate.ClaimRules
import org.syntheticdreams.dentalclaimfiller.validate.DateText
import org.syntheticdreams.dentalclaimfiller.validate.Fix
import org.syntheticdreams.dentalclaimfiller.validate.Issue
import org.syntheticdreams.dentalclaimfiller.validate.Level
import org.syntheticdreams.dentalclaimfiller.validate.Where
import java.time.LocalDate
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import org.syntheticdreams.dentalclaimfiller.ai.AnsweredBy
import org.syntheticdreams.dentalclaimfiller.extract.Explanation

private const val SOMEONE_ELSE = "new"
private const val AS_PRINTED = "receipt"

/**
 * Review claim (docs/design-source/Review.dc.html). Every value is editable; edits are saved
 * as the user types. Errors block "Generate PDF"; warnings do not.
 */
@Composable
fun ReviewScreen(
    app: DentalClaimApp,
    id: String,
    onBack: () -> Unit,
    onOpenProfile: () -> Unit,
    onReadAgain: (String) -> Unit,
    onMade: (String) -> Unit,
) {
    val claimsState by app.claimRepository.state.collectAsState()
    val profileState by app.profileRepository.state.collectAsState()
    val templateState by app.claimFormTemplate.state.collectAsState()
    val claims = claimsState as? ClaimsState.Ready
    val profile = (profileState as? ProfileState.Ready)?.profile
    if (claims == null || profile == null || templateState == TemplateState.Loading) return LoadingScreen()
    val saved = claims.find(id)
    if (saved == null) {
        // Deleted, or never saved: nothing to review.
        LaunchedEffect(Unit) { onBack() }
        return LoadingScreen()
    }
    ReviewContent(app, saved, profile, templateState is TemplateState.Ready, onBack, onOpenProfile, onReadAgain, onMade)
}

@Composable
private fun ReviewContent(
    app: DentalClaimApp,
    saved: Claim,
    profile: Profile,
    formImported: Boolean,
    onBack: () -> Unit,
    onOpenProfile: () -> Unit,
    onReadAgain: (String) -> Unit,
    onMade: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var draft by rememberSaveable(stateSaver = jsonSaver(Claim.serializer())) { mutableStateOf(saved) }
    var editing by rememberSaveable(stateSaver = jsonSaver(ClaimLine.serializer().nullable)) { mutableStateOf<ClaimLine?>(null) }
    var dentistOpen by rememberSaveable { mutableStateOf(false) }
    var viewing by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var making by remember { mutableStateOf(false) }
    var makeFailed by remember { mutableStateOf(false) }

    // Save as the user types, and once more when the screen goes away.
    val latest by rememberUpdatedState(draft)
    LaunchedEffect(draft) {
        delay(300)
        app.appScope.launch { app.claimFinisher.saveDraft(draft) }
    }
    DisposableEffect(Unit) {
        onDispose { app.appScope.launch { app.claimFinisher.saveDraft(latest) } }
    }
    BackHandler(onBack = onBack)

    fun choosePatient(patientId: String) {
        draft = draft.copy(patientId = patientId, patientName = patientName(patientId, profile).orEmpty())
    }

    var photo by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(draft.id) {
        photo = withContext(Dispatchers.IO) {
            app.receiptPhotos.read(draft.id)?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
        }
    }

    // A sideways or misread photo: turn it a quarter and read it again. The new reading
    // replaces this draft's values.
    var turning by rememberSaveable { mutableStateOf(false) }
    var rereading by remember { mutableStateOf(false) }
    fun readAgain(quarterTurns: Int, crop: CropRect?, inParts: Boolean) {
        if (rereading) return
        rereading = true
        turning = false
        scope.launch {
            ImagePrep.turnAndCrop(app.receiptPhotos, draft.id, quarterTurns, crop)
            app.receiptReader.start(draft.id, again = true, inParts = inParts)
            onReadAgain(draft.id)
        }
    }

    val issues = ClaimRules.check(draft, profile, formImported, LocalDate.now())
    val errors = ClaimRules.errorCount(issues)
    fun inline(where: Where) = issues.firstOrNull { it.where == where && it.level == Level.Error }?.message
    val fixLabel = stringResource(R.string.review_fix)
    val readAgainLabel = stringResource(R.string.review_fix_read_again)
    fun fixAction(issue: Issue): (() -> Unit)? = when (val fix = issue.fix) {
        is Fix.ChoosePatient -> { { choosePatient(fix.patientId) } }
        Fix.OpenProfile -> onOpenProfile
        Fix.ReadAgain -> if (photo != null) { { turning = true } } else null
        null -> null
    }

    FormScreen {
        ScreenHeader(title = stringResource(R.string.review_title), onBack = onBack, backLabel = stringResource(R.string.back_to_claims))
        ReceiptStrip(photo, draft.dentist.name, draft.readBy, onView = { viewing = true })
        if (photo != null) QuietButton(stringResource(R.string.review_read_again), onClick = { turning = true })

        if (draft.readBy == ReadBy.Hand) NoticeCard(stringResource(if (photo != null) R.string.review_by_hand_photo else R.string.review_by_hand))
        if (draft.receipt.partial) NoticeCard(stringResource(R.string.review_partial))
        if (draft.receipt.handwrittenFees) NoticeCard(stringResource(R.string.review_handwritten_fees))
        if (draft.receipt.droppedLines > 0) {
            NoticeCard(pluralStringResource(R.plurals.review_dropped_lines, draft.receipt.droppedLines, draft.receipt.droppedLines))
        }

        FieldPair {
            val patientOptions = buildList {
                if (profile.subscriber.isSetUp) add(Claim.SUBSCRIBER to profile.subscriber.fullName)
                profile.family.forEach { add(it.id to it.fullName.ifBlank { stringResource(R.string.unnamed) }) }
            }
            DcDropdownField(
                label = stringResource(R.string.review_patient),
                value = patientName(draft.patientId, profile) ?: stringResource(R.string.review_choose),
                options = patientOptions,
                onSelect = ::choosePatient,
                error = inline(Where.Patient),
                modifier = Modifier.weight(1f),
            )
            DcDateField(
                label = stringResource(R.string.review_date_of_service),
                digits = DateText.digitsOf(draft.dateOfService),
                onDigitsChange = { draft = draft.copy(dateOfService = DateText.format(it)) },
                error = inline(Where.Date),
                modifier = Modifier.weight(1f),
            )
        }

        DentistFields(
            draft = draft,
            profile = profile,
            open = dentistOpen,
            onToggle = { dentistOpen = !dentistOpen },
            npiError = inline(Where.Npi),
            onChange = { draft = draft.copy(dentist = it) },
        )

        val explained by app.explainer.state.collectAsState()
        ProceduresCard(
            claim = draft,
            issues = issues,
            onEdit = { editing = it },
            onAdd = { editing = ClaimLine() },
            explanation = { line -> app.explainer.find(explained, line.code, line.description) },
            onShown = { line -> app.explainer.request(line.code, line.description) },
        )

        issues.filter { it.where in BANNERS || (it.where in WARNING_BANNERS && it.level == Level.Warning) }.forEach { issue ->
            val action = fixAction(issue)
            val label = if (issue.fix == Fix.ReadAgain) readAgainLabel else fixLabel
            IssueBanner(issue.message, isError = issue.level == Level.Error, fixLabel = label.takeIf { action != null }, onFix = action)
        }

        if (makeFailed) IssueBanner(stringResource(R.string.review_make_failed), isError = true, fixLabel = null, onFix = null)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
            PrimaryButton(
                text = stringResource(if (making) R.string.review_making else R.string.review_generate),
                enabled = errors == 0 && !making,
                onClick = {
                    making = true
                    makeFailed = false
                    scope.launch {
                        try {
                            val done = app.claimFinisher.finish(draft.copy(form = null), profile)
                            draft = done
                            onMade(done.id)
                        } catch (e: Exception) {
                            makeFailed = true
                        } finally {
                            making = false
                        }
                    }
                },
            )
            Text(
                if (errors > 0) pluralStringResource(R.plurals.review_issues_left, errors, errors) else stringResource(R.string.review_no_issues),
                style = MaterialTheme.typography.bodySmall,
                color = DcColors.Muted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        QuietButton(stringResource(R.string.review_delete), onClick = { confirmDelete = true })
    }

    editing?.let { line ->
        LineDialog(
            line = line,
            isNew = draft.lines.none { it.id == line.id },
            onSave = { edited ->
                val lines = if (draft.lines.any { it.id == edited.id }) draft.lines.map { if (it.id == edited.id) edited else it } else draft.lines + edited
                draft = draft.copy(lines = lines)
                editing = null
            },
            onRemove = {
                draft = draft.copy(lines = draft.lines.filterNot { it.id == line.id })
                editing = null
            },
            onDismiss = { editing = null },
        )
    }
    if (viewing) photo?.let { PhotoViewer(it, onClose = { viewing = false }) }
    if (turning) {
        // A reading that looks made up is the case reading in parts is for, so it starts switched on.
        val looksMisread = issues.any { it.where == Where.Read }
        photo?.let { TurnDialog(it, suggestParts = looksMisread, onRead = ::readAgain, onClose = { turning = false }) }
    }
    if (confirmDelete) {
        ConfirmRemoveDialog(
            title = stringResource(R.string.review_delete_title),
            body = stringResource(R.string.review_delete_body),
            onConfirm = {
                confirmDelete = false
                app.appScope.launch { app.claimFinisher.delete(draft.id) }
                onBack()
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

private val BANNERS = setOf(Where.Profile, Where.Form, Where.Relationship, Where.Read)

/** Warnings with no field of their own to sit under (field rows show errors only). */
private val WARNING_BANNERS = setOf(Where.Patient, Where.Date)

@Composable
private fun ReceiptStrip(photo: Bitmap?, dentistName: String, readBy: ReadBy, onView: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(DcShapes.Card)
            .background(DcColors.Surface)
            .border(1.dp, DcColors.Border, DcShapes.Card)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier.size(52.dp).clip(DcShapes.Input).background(DcColors.Ground),
            contentAlignment = Alignment.Center,
        ) {
            photo?.let {
                Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                dentistName.ifBlank { stringResource(R.string.review_receipt) },
                fontFamily = BodyFont,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = DcColors.Ink,
                maxLines = 1,
            )
            val (label, color) = when (readBy) {
                ReadBy.OnDevice -> stringResource(R.string.read_on_device) to DcColors.Primary
                ReadBy.Cloud -> stringResource(R.string.read_in_cloud) to DcColors.Cloud
                ReadBy.Hand -> stringResource(R.string.read_by_hand) to DcColors.Muted
            }
            Text(label, fontFamily = BodyFont, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = color)
        }
        if (photo != null) {
            val viewLabel = stringResource(R.string.review_view_photo)
            Box(
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .clip(DcShapes.Input)
                    .clickable(role = Role.Button, onClick = onView)
                    .semantics { contentDescription = viewLabel }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(R.string.review_view), fontFamily = BodyFont, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = DcColors.Primary)
            }
        }
    }
}

@Composable
private fun DentistFields(
    draft: Claim,
    profile: Profile,
    open: Boolean,
    onToggle: () -> Unit,
    npiError: String?,
    onChange: (Dentist) -> Unit,
) {
    val receiptDentist = draft.receipt.dentist?.takeIf { printed -> profile.dentists.none { it.id == printed.id } }
    val options = buildList {
        profile.dentists.forEach { add(it.id to it.name.ifBlank { stringResource(R.string.unnamed) }) }
        receiptDentist?.let { add(AS_PRINTED to stringResource(R.string.review_dentist_as_printed, it.name.ifBlank { it.phone })) }
        add(SOMEONE_ELSE to stringResource(R.string.review_dentist_someone_else))
    }
    DcDropdownField(
        label = stringResource(R.string.review_dentist),
        value = draft.dentist.name.ifBlank { stringResource(R.string.review_choose) },
        options = options,
        onSelect = { key ->
            val next = when (key) {
                AS_PRINTED -> receiptDentist ?: draft.dentist
                SOMEONE_ELSE -> Dentist()
                else -> profile.dentists.first { it.id == key }
            }
            onChange(next)
        },
    )
    val dentist = draft.dentist
    DcTextField(
        label = stringResource(R.string.review_npi),
        value = dentist.npi,
        onValueChange = { onChange(dentist.copy(npi = it)) },
        error = npiError,
        keyboardType = KeyboardType.Number,
    )
    QuietButton(
        text = stringResource(if (open) R.string.review_dentist_less else R.string.review_dentist_more),
        onClick = onToggle,
    )
    if (open) {
        DcTextField(
            label = stringResource(R.string.dentist_name),
            value = dentist.name,
            onValueChange = { onChange(dentist.copy(name = it)) },
            capitalization = KeyboardCapitalization.Words,
        )
        DcTextField(
            label = stringResource(R.string.dentist_license),
            value = dentist.license,
            onValueChange = { onChange(dentist.copy(license = it)) },
            capitalization = KeyboardCapitalization.Characters,
        )
        DcTextField(
            label = stringResource(R.string.dentist_address),
            value = dentist.address,
            onValueChange = { onChange(dentist.copy(address = it)) },
            capitalization = KeyboardCapitalization.Words,
        )
        DcTextField(
            label = stringResource(R.string.dentist_phone),
            value = dentist.phone,
            onValueChange = { onChange(dentist.copy(phone = it)) },
            keyboardType = KeyboardType.Phone,
        )
    }
}

@Composable
private fun ProceduresCard(
    claim: Claim,
    issues: List<Issue>,
    onEdit: (ClaimLine) -> Unit,
    onAdd: () -> Unit,
    explanation: (ClaimLine) -> Explanation?,
    onShown: (ClaimLine) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(DcShapes.Card)
            .background(DcColors.Surface)
            .border(1.dp, DcColors.Border, DcShapes.Card)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Text(stringResource(R.string.review_procedures).uppercase(), style = SectionLabelStyle, modifier = Modifier.padding(bottom = 6.dp))
        val editLabel = stringResource(R.string.review_edit_line)
        claim.lines.forEach { line ->
            val lineErrors = issues.filter { it.where == Where.Line && it.lineId == line.id }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button, onClickLabel = editLabel) { onEdit(line) }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    val title = listOf(line.code.ifBlank { "—" }, line.description).filter { it.isNotBlank() }.joinToString(" · ")
                    Text(title, fontFamily = BodyFont, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = DcColors.Ink)
                    // Lines with errors are not explained: the code or description may be wrong.
                    if (lineErrors.isEmpty()) {
                        LaunchedEffect(line.code, line.description) { onShown(line) }
                        explanation(line)?.let { ExplanationText(it) }
                    }
                    lineErrors.forEach { ErrorText(it.message) }
                }
                Text(
                    line.feeCents?.let(DisplayText::dollars) ?: line.fee.ifBlank { "—" },
                    fontFamily = BodyFont,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (line.feeCents == null) DcColors.Error else DcColors.Ink,
                )
            }
            HorizontalDivider(color = DcColors.Divider, thickness = 1.dp)
        }
        issues.filter { it.where == Where.Lines }.forEach {
            Box(Modifier.padding(vertical = 10.dp)) { ErrorText(it.message) }
        }
        if (claim.lines.size < ClaimRules.MAX_LINES) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button, onClick = onAdd),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(DcIcons.Plus, contentDescription = null, tint = DcColors.Primary, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.review_add_line), fontFamily = BodyFont, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = DcColors.Primary)
            }
            HorizontalDivider(color = DcColors.Divider, thickness = 1.dp)
        }
        TotalRow(claim, issues.firstOrNull { it.where == Where.Total })
    }
}

/** The plain sentence under a procedure, with which path answered it. */
@Composable
private fun ExplanationText(explanation: Explanation) {
    val cloud = explanation.answeredBy == AnsweredBy.Cloud
    val label = stringResource(if (cloud) R.string.explained_in_cloud else R.string.explained_on_device)
    val text = buildAnnotatedString {
        append(explanation.text)
        append("  ")
        withStyle(SpanStyle(color = if (cloud) DcColors.Cloud else DcColors.Primary, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)) {
            append(label)
        }
    }
    Text(text, fontFamily = BodyFont, fontSize = 13.sp, lineHeight = 18.sp, color = DcColors.InkSoft)
}

@Composable
private fun TotalRow(claim: Claim, mismatch: Issue?) {
    val total = claim.linesTotalCents
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val (icon, text, color) = when {
            mismatch != null -> Triple(DcIcons.Alert, mismatch.message, DcColors.Ink)
            total != null && claim.receipt.totalCents != null -> Triple(DcIcons.Check, stringResource(R.string.review_fees_add_up), DcColors.Primary)
            else -> Triple(null, stringResource(R.string.review_total), DcColors.Muted)
        }
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            icon?.let { Icon(it, contentDescription = null, tint = color, modifier = Modifier.size(16.dp)) }
            Text(text, fontFamily = BodyFont, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = color)
        }
        Text(total?.let(DisplayText::dollars) ?: "—", style = AmountStyle, color = DcColors.Ink)
    }
}

@Composable
private fun LineDialog(line: ClaimLine, isNew: Boolean, onSave: (ClaimLine) -> Unit, onRemove: () -> Unit, onDismiss: () -> Unit) {
    var edited by rememberSaveable(line.id, stateSaver = jsonSaver(ClaimLine.serializer())) { mutableStateOf(line) }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(DcShapes.Hero)
                .background(DcColors.Surface)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                stringResource(if (isNew) R.string.review_add_line else R.string.review_edit_line),
                style = MaterialTheme.typography.titleLarge,
                color = DcColors.Ink,
            )
            FieldPair {
                DcTextField(
                    label = stringResource(R.string.review_code),
                    value = edited.code,
                    // Uppercased on save: changing the text while the keyboard is composing drops characters.
                    onValueChange = { edited = edited.copy(code = it) },
                    placeholder = "D0120",
                    capitalization = KeyboardCapitalization.Characters,
                    modifier = Modifier.weight(1f),
                )
                DcTextField(
                    label = stringResource(R.string.review_fee),
                    value = edited.fee,
                    onValueChange = { edited = edited.copy(fee = it) },
                    placeholder = "0.00",
                    keyboardType = KeyboardType.Decimal,
                    modifier = Modifier.weight(1f),
                )
            }
            DcTextField(
                label = stringResource(R.string.review_description),
                value = edited.description,
                onValueChange = { edited = edited.copy(description = it) },
                capitalization = KeyboardCapitalization.Sentences,
            )
            PrimaryButton(
                stringResource(R.string.review_line_done),
                onClick = { onSave(edited.copy(code = edited.code.trim().uppercase(), description = edited.description.trim(), fee = edited.fee.trim())) },
            )
            if (!isNew) QuietButton(stringResource(R.string.review_remove_line), onClick = onRemove)
            QuietButton(stringResource(R.string.cancel), onClick = onDismiss)
        }
    }
}

@Composable
private fun TurnDialog(
    photo: Bitmap,
    suggestParts: Boolean,
    onRead: (quarterTurns: Int, crop: CropRect?, inParts: Boolean) -> Unit,
    onClose: () -> Unit,
) {
    var turns by rememberSaveable { mutableIntStateOf(0) }
    var inParts by rememberSaveable { mutableStateOf(suggestParts) }
    var shown by remember { mutableStateOf(photo) }
    // Turning starts from the whole photo again.
    val zoom = rememberZoomState(turns)
    LaunchedEffect(turns) {
        shown = withContext(Dispatchers.Default) { ImagePrep.turn(photo, turns) }
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(R.string.review_turn_title),
                fontFamily = BodyFont,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
            )
            ZoomableImage(
                shown,
                zoom,
                contentDescription = stringResource(R.string.receipt_photo),
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SecondaryButton(stringResource(R.string.review_turn_left), onClick = { turns -= 1 }, modifier = Modifier.weight(1f))
                SecondaryButton(stringResource(R.string.review_turn_right), onClick = { turns += 1 }, modifier = Modifier.weight(1f))
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .toggleable(value = inParts, role = Role.Switch, onValueChange = { inParts = it }),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(stringResource(R.string.review_turn_parts), fontFamily = BodyFont, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = Color.White)
                    Text(stringResource(R.string.review_turn_parts_caption), style = MaterialTheme.typography.bodySmall, color = DcColors.OnDark)
                }
                Switch(
                    checked = inParts,
                    onCheckedChange = null,
                    colors = SwitchDefaults.colors(checkedTrackColor = DcColors.Primary, checkedThumbColor = Color.White),
                )
            }
            PrimaryButton(
                stringResource(if (zoom.zoomed) R.string.review_turn_read_part else R.string.review_turn_read),
                onClick = { onRead(turns, zoom.visibleRect(shown.width, shown.height), inParts) },
            )
            QuietButton(stringResource(R.string.cancel), onClick = onClose, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun PhotoViewer(photo: Bitmap, onClose: () -> Unit) {
    val closeLabel = stringResource(R.string.close)
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
            ZoomableImage(
                photo,
                rememberZoomState(photo),
                contentDescription = stringResource(R.string.receipt_photo),
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(12.dp)
                    .size(48.dp)
                    .clip(DcShapes.Chip)
                    .background(DcColors.Surface)
                    .clickable(role = Role.Button, onClick = onClose)
                    .semantics { contentDescription = closeLabel },
                contentAlignment = Alignment.Center,
            ) {
                Icon(DcIcons.Close, contentDescription = null, tint = DcColors.Ink, modifier = Modifier.size(22.dp))
            }
        }
    }
}
