package org.syntheticdreams.dentalclaimfiller.ui.ready

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.syntheticdreams.dentalclaimfiller.DentalClaimApp
import org.syntheticdreams.dentalclaimfiller.ai.AnsweredBy
import org.syntheticdreams.dentalclaimfiller.R
import org.syntheticdreams.dentalclaimfiller.data.Claim
import org.syntheticdreams.dentalclaimfiller.data.ClaimsState
import org.syntheticdreams.dentalclaimfiller.data.DisplayText
import org.syntheticdreams.dentalclaimfiller.data.ReadBy
import org.syntheticdreams.dentalclaimfiller.ui.components.FormScreen
import org.syntheticdreams.dentalclaimfiller.ui.components.IssueBanner
import org.syntheticdreams.dentalclaimfiller.ui.components.LoadingScreen
import org.syntheticdreams.dentalclaimfiller.ui.components.NoticeCard
import org.syntheticdreams.dentalclaimfiller.ui.components.PrimaryButton
import org.syntheticdreams.dentalclaimfiller.ui.components.ScreenHeader
import org.syntheticdreams.dentalclaimfiller.ui.components.SecondaryButton
import org.syntheticdreams.dentalclaimfiller.ui.components.DcIcons
import org.syntheticdreams.dentalclaimfiller.ui.components.TintChip
import org.syntheticdreams.dentalclaimfiller.ui.pdf.PdfActions
import org.syntheticdreams.dentalclaimfiller.ui.theme.BodyFont
import org.syntheticdreams.dentalclaimfiller.ui.theme.DcColors
import org.syntheticdreams.dentalclaimfiller.ui.theme.DcShapes
import org.syntheticdreams.dentalclaimfiller.ui.theme.HeadingFont
import org.syntheticdreams.dentalclaimfiller.ui.theme.SectionLabelStyle
import java.io.File

/** PDF ready (docs/design-source/Done.dc.html). */
@Composable
fun PdfReadyScreen(app: DentalClaimApp, id: String, onBack: () -> Unit, onEdit: () -> Unit) {
    BackHandler(onBack = onBack)
    val claimsState by app.claimRepository.state.collectAsState()
    val claims = claimsState as? ClaimsState.Ready ?: return LoadingScreen()
    val claim = claims.find(id)
    if (claim == null) {
        LaunchedEffect(Unit) { onBack() }
        return LoadingScreen()
    }
    val form = claim.form
    FormScreen {
        ScreenHeader(title = stringResource(R.string.ready_title), onBack = onBack, backLabel = stringResource(R.string.back_to_claims))
        if (form == null) {
            NoticeCard(stringResource(R.string.ready_out_of_date))
            PrimaryButton(stringResource(R.string.ready_review), onClick = onEdit)
            return@FormScreen
        }
        Summary(app, claim)
        BeforeYouMail()
        PrivacyChip(app, claim)
        Actions(app, claim, onEdit)
    }
}

@Composable
private fun Summary(app: DentalClaimApp, claim: Claim) {
    val form = claim.form ?: return
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(claim.id, form.madeAtMillis) { preview = app.claimFinisher.preview(claim.id, 360) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(DcShapes.Hero)
            .background(DcColors.Surface)
            .border(1.dp, DcColors.Border, DcShapes.Hero)
            .padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            modifier = Modifier
                .width(120.dp)
                .height(156.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(DcColors.Surface)
                .border(1.dp, DcColors.BorderStrong, RoundedCornerShape(6.dp)),
        ) {
            val bitmap = preview
            if (bitmap != null) {
                Image(
                    bitmap.asImageBitmap(),
                    contentDescription = stringResource(R.string.ready_preview),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                PagePlaceholder()
            }
        }
        Column(Modifier.align(Alignment.CenterVertically), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(claim.patientName, fontFamily = BodyFont, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = DcColors.Ink)
            Text(DisplayText.date(claim.dateOfService), fontFamily = BodyFont, fontSize = 14.sp, color = DcColors.Muted)
            Text(
                claim.linesTotalCents?.let(DisplayText::dollars).orEmpty(),
                fontFamily = HeadingFont,
                fontWeight = FontWeight.Bold,
                fontSize = 26.sp,
                letterSpacing = (-0.01).em,
                color = DcColors.Ink,
            )
            Text(
                if (form.formVersion.isBlank()) stringResource(R.string.ready_form) else stringResource(R.string.ready_form_version, form.formVersion),
                fontFamily = BodyFont,
                fontSize = 13.sp,
                color = DcColors.Muted,
            )
            Text(
                if (form.missingFields == 0) {
                    stringResource(R.string.ready_boxes, form.filledBoxes)
                } else {
                    stringResource(R.string.ready_boxes_missing, form.filledBoxes, form.missingFields)
                },
                fontFamily = BodyFont,
                fontSize = 13.sp,
                color = DcColors.Muted,
            )
        }
    }
    if (form.missingFields > 0) {
        IssueBanner(stringResource(R.string.ready_missing_note), isError = false, fixLabel = null, onFix = null)
    }
}

/** The design's stand-in page, shown while the real page is drawn. */
@Composable
private fun PagePlaceholder() {
    Column(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth(0.7f).height(8.dp).clip(RoundedCornerShape(2.dp)).background(DcColors.Ink))
        listOf(28, 28, 40, 14).forEachIndexed { i, h ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(h.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (i == 2) DcColors.PrimaryTint else DcColors.Surface)
                    .border(1.dp, DcColors.BorderStrong, RoundedCornerShape(2.dp)),
            )
        }
    }
}

@Composable
private fun BeforeYouMail() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(DcShapes.Card)
            .background(DcColors.Surface)
            .border(1.dp, DcColors.Border, DcShapes.Card)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(stringResource(R.string.ready_before_mail).uppercase(), style = SectionLabelStyle, modifier = Modifier.padding(bottom = 6.dp))
        listOf(R.string.ready_step_sign, R.string.ready_step_37, R.string.ready_step_attach).forEachIndexed { i, text ->
            Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(24.dp).clip(CircleShape).background(DcColors.Ink), contentAlignment = Alignment.Center) {
                    Text("${i + 1}", fontFamily = BodyFont, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                }
                Text(stringResource(text), fontFamily = BodyFont, fontSize = 15.sp, lineHeight = 21.sp, color = DcColors.Ink)
            }
        }
    }
}

/**
 * Says what actually happened: where the photo is, and what left the phone. A claim read on
 * this phone may still have had its procedure codes explained in the cloud.
 */
@Composable
private fun PrivacyChip(app: DentalClaimApp, claim: Claim) {
    var photoKept by remember { mutableStateOf(false) }
    LaunchedEffect(claim.id) { photoKept = withContext(Dispatchers.IO) { app.receiptPhotos.exists(claim.id) } }
    val explained by app.explainer.state.collectAsState()
    val readInCloud = claim.readBy == ReadBy.Cloud
    val explainedInCloud = claim.lines.any { app.explainer.find(explained, it.code, it.description)?.answeredBy == AnsweredBy.Cloud }
    val text = when {
        readInCloud && photoKept -> stringResource(R.string.ready_photo_kept_cloud)
        readInCloud -> stringResource(R.string.ready_photo_deleted_cloud)
        explainedInCloud && photoKept -> stringResource(R.string.ready_photo_kept_explained)
        explainedInCloud -> stringResource(R.string.ready_photo_deleted_explained)
        photoKept -> stringResource(R.string.ready_photo_kept)
        else -> stringResource(R.string.ready_photo_deleted)
    }
    if (readInCloud || explainedInCloud) {
        TintChip(text, DcIcons.Cloud, DcColors.Cloud, DcColors.CloudTint)
    } else {
        TintChip(text, DcIcons.Lock, DcColors.Primary, DcColors.PrimaryTint)
    }
}

@Composable
private fun Actions(app: DentalClaimApp, claim: Claim, onEdit: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var failed by remember { mutableStateOf(false) }
    val fileName = "Dental claim ${claim.patientName} ${isoDate(claim.dateOfService)}"
    val chooserTitle = stringResource(R.string.ready_share_title)
    val jobName = stringResource(R.string.ready_print_job)

    fun withCopy(action: (File) -> Unit) {
        scope.launch {
            failed = false
            val file = try {
                withContext(Dispatchers.IO) { app.filledForms.exportForSharing(claim.id, fileName) }
            } catch (e: Exception) {
                failed = true
                return@launch
            }
            action(file)
        }
    }

    if (failed) IssueBanner(stringResource(R.string.ready_open_failed), isError = true, fixLabel = null, onFix = null)
    Spacer(Modifier.height(4.dp))
    Button(
        onClick = { withCopy { PdfActions.share(context, it, chooserTitle) } },
        modifier = Modifier.fillMaxWidth().height(52.dp),
        shape = DcShapes.Button,
        colors = ButtonDefaults.buttonColors(containerColor = DcColors.Primary, contentColor = Color.White),
        elevation = null,
    ) {
        Icon(DcIcons.Share, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(stringResource(R.string.ready_share), style = MaterialTheme.typography.labelLarge)
    }
    SecondaryButton(stringResource(R.string.ready_print), onClick = { withCopy { PdfActions.print(context, it, jobName) } })
    TextButton(
        onClick = onEdit,
        modifier = Modifier.fillMaxWidth().height(44.dp),
        colors = ButtonDefaults.textButtonColors(contentColor = DcColors.Primary),
    ) { Text(stringResource(R.string.ready_edit), fontFamily = BodyFont, fontSize = 15.sp, fontWeight = FontWeight.Medium) }
}

/** "11/24/2026" to "2026-11-24", so shared files sort by date. */
private fun isoDate(mmddyyyy: String): String {
    val parts = mmddyyyy.split("/")
    return if (parts.size == 3) "${parts[2]}-${parts[0]}-${parts[1]}" else ""
}
