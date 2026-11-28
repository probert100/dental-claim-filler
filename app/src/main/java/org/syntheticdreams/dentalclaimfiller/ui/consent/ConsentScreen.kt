package org.syntheticdreams.dentalclaimfiller.ui.consent

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.syntheticdreams.dentalclaimfiller.DentalClaimApp
import org.syntheticdreams.dentalclaimfiller.R
import org.syntheticdreams.dentalclaimfiller.ui.components.CloudButton
import org.syntheticdreams.dentalclaimfiller.ui.components.DcIcons
import org.syntheticdreams.dentalclaimfiller.ui.components.FormScreen
import org.syntheticdreams.dentalclaimfiller.ui.components.LinkButton
import org.syntheticdreams.dentalclaimfiller.ui.components.SecondaryButton
import org.syntheticdreams.dentalclaimfiller.ui.theme.BodyFont
import org.syntheticdreams.dentalclaimfiller.ui.theme.DcColors
import org.syntheticdreams.dentalclaimfiller.ui.theme.DcShapes
import org.syntheticdreams.dentalclaimfiller.ui.theme.SectionLabelStyle

/**
 * Cloud consent (docs/design-source/Consent.dc.html), shown for every receipt before its
 * photo can go to the cloud. Nothing is sent from here unless the user taps the cloud button.
 * [phoneFailed] is true when the phone has a model but could not read this receipt.
 */
@Composable
fun ConsentScreen(
    app: DentalClaimApp,
    id: String,
    phoneFailed: Boolean,
    onSend: () -> Unit,
    onByHand: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onClose: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }

    val close = {
        app.receiptReader.cancel()
        app.appScope.launch(Dispatchers.IO) { app.receiptPhotos.delete(id) }
        onClose()
    }
    BackHandler(onBack = close)

    FormScreen {
        Box(
            modifier = Modifier
                .offset(x = (-10).dp)
                .size(44.dp)
                .clip(DcShapes.Chip)
                .clickable(role = Role.Button, onClick = close),
            contentAlignment = Alignment.Center,
        ) {
            Icon(DcIcons.Close, contentDescription = stringResource(R.string.close), tint = DcColors.Ink, modifier = Modifier.size(22.dp))
        }
        Box(
            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)).background(DcColors.CloudTint),
            contentAlignment = Alignment.Center,
        ) {
            Icon(DcIcons.Cloud, contentDescription = null, tint = DcColors.Cloud, modifier = Modifier.size(28.dp))
        }
        Text(
            stringResource(if (phoneFailed) R.string.consent_title_failed else R.string.consent_title),
            style = MaterialTheme.typography.headlineSmall.copy(fontSize = 26.sp, lineHeight = 31.sp),
            color = DcColors.Ink,
        )
        Text(
            stringResource(if (phoneFailed) R.string.consent_body_failed else R.string.consent_body),
            fontFamily = BodyFont,
            fontSize = 16.sp,
            lineHeight = 24.sp,
            color = DcColors.InkSoft,
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(DcShapes.Card)
                .background(DcColors.Surface)
                .border(1.dp, DcColors.Border, DcShapes.Card),
        ) {
            ConsentPart(stringResource(R.string.consent_sent_title), stringResource(R.string.consent_sent_body), DcColors.Cloud)
            HorizontalDivider(color = DcColors.Divider, thickness = 1.dp)
            ConsentPart(stringResource(R.string.consent_stays_title), stringResource(R.string.consent_stays_body), DcColors.Primary)
        }
        Text(stringResource(R.string.consent_caption), style = MaterialTheme.typography.bodySmall, color = DcColors.Muted)
        Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CloudButton(stringResource(R.string.consent_send), onClick = {
                if (!busy) {
                    busy = true
                    app.receiptReader.startInCloud(id)
                    onSend()
                }
            })
            SecondaryButton(stringResource(R.string.enter_by_hand), onClick = {
                if (!busy) {
                    busy = true
                    scope.launch {
                        app.receiptReader.saveEmptyDraft(id)
                        onByHand()
                    }
                }
            })
            LinkButton(stringResource(R.string.privacy_title), onClick = onOpenPrivacy)
        }
    }
}

@Composable
private fun ConsentPart(title: String, body: String, color: Color) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title.uppercase(), style = SectionLabelStyle, color = color, fontWeight = FontWeight.SemiBold)
        Text(body, fontFamily = BodyFont, fontSize = 15.sp, lineHeight = 21.sp, color = DcColors.Ink)
    }
}
