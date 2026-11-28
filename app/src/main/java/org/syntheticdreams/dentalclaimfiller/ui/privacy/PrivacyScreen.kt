package org.syntheticdreams.dentalclaimfiller.ui.privacy

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.syntheticdreams.dentalclaimfiller.BuildConfig
import org.syntheticdreams.dentalclaimfiller.DentalClaimApp
import org.syntheticdreams.dentalclaimfiller.R
import org.syntheticdreams.dentalclaimfiller.ai.OnDeviceModelState
import org.syntheticdreams.dentalclaimfiller.ai.OnDeviceStatus
import org.syntheticdreams.dentalclaimfiller.ui.components.Badge
import org.syntheticdreams.dentalclaimfiller.ui.components.DcIcons
import org.syntheticdreams.dentalclaimfiller.ui.components.FormScreen
import org.syntheticdreams.dentalclaimfiller.ui.components.ScreenHeader
import org.syntheticdreams.dentalclaimfiller.ui.theme.BodyFont
import org.syntheticdreams.dentalclaimfiller.ui.theme.DcColors
import org.syntheticdreams.dentalclaimfiller.ui.theme.DcShapes

/** Where your data goes (docs/design-source/Privacy.dc.html). */
@Composable
fun PrivacyScreen(app: DentalClaimApp, onBack: () -> Unit) {
    val model by app.onDeviceModel.state.collectAsState()
    val settings by app.settings.state.collectAsState()

    FormScreen {
        ScreenHeader(title = stringResource(R.string.privacy_title), onBack = onBack, backLabel = stringResource(R.string.back))
        ModelCard(model, settings.simulateNoOnDeviceModel)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(DcShapes.Card)
                .background(DcColors.Surface)
                .border(1.dp, DcColors.Border, DcShapes.Card),
        ) {
            Feature(R.string.privacy_reading, R.string.privacy_reading_body, R.string.badge_this_phone, DcColors.Primary, DcColors.PrimaryTint)
            HorizontalDivider(color = DcColors.Divider, thickness = 1.dp)
            Feature(R.string.privacy_explaining, R.string.privacy_explaining_body, R.string.badge_phone_first, DcColors.Primary, DcColors.PrimaryTint)
            HorizontalDivider(color = DcColors.Divider, thickness = 1.dp)
            Feature(R.string.privacy_matching, R.string.privacy_matching_body, R.string.badge_cloud, DcColors.Cloud, DcColors.CloudTint)
            HorizontalDivider(color = DcColors.Divider, thickness = 1.dp)
            Feature(R.string.privacy_filling, R.string.privacy_filling_body, R.string.badge_no_ai, DcColors.Ink, DcColors.Divider)
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(DcShapes.Card)
                .background(DcColors.Surface)
                .border(1.dp, DcColors.Border, DcShapes.Card),
        ) {
            SettingRow(
                title = stringResource(R.string.privacy_delete_photo),
                caption = null,
                checked = settings.deletePhotoAfterPdf,
                onChange = { on ->
                    app.appScope.launch {
                        app.settings.update { it.copy(deletePhotoAfterPdf = on) }
                        if (on) app.claimFinisher.deleteFinishedPhotos()
                    }
                },
            )
            if (BuildConfig.DEBUG) {
                HorizontalDivider(color = DcColors.Divider, thickness = 1.dp)
                SettingRow(
                    title = stringResource(R.string.privacy_simulate),
                    caption = stringResource(R.string.privacy_simulate_caption),
                    checked = settings.simulateNoOnDeviceModel,
                    onChange = { on -> app.appScope.launch { app.settings.update { it.copy(simulateNoOnDeviceModel = on) } } },
                )
            }
        }
    }
}

@Composable
private fun ModelCard(model: OnDeviceModelState, simulating: Boolean) {
    val status = when {
        simulating -> stringResource(R.string.privacy_model_simulated)
        else -> when (model.status) {
            null -> stringResource(R.string.privacy_model_checking)
            OnDeviceStatus.Available -> stringResource(R.string.privacy_model_ready)
            OnDeviceStatus.Downloading, OnDeviceStatus.Downloadable -> {
                val total = model.bytesToDownload
                if (total != null && total > 0) {
                    stringResource(R.string.privacy_model_downloading_progress, (model.bytesDownloaded ?: 0) / 1_000_000, total / 1_000_000)
                } else {
                    stringResource(R.string.privacy_model_downloading)
                }
            }
            OnDeviceStatus.Unavailable -> stringResource(R.string.privacy_model_unavailable)
            OnDeviceStatus.FirebaseNotConfigured -> stringResource(R.string.privacy_model_no_firebase)
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(DcShapes.Card)
            .background(DcColors.Ink)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(stringResource(R.string.privacy_model_label), fontFamily = BodyFont, fontSize = 13.sp, color = DcColors.OnDark)
            Text(status, style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp), color = Color.White)
        }
        Icon(
            if (!simulating && model.status == OnDeviceStatus.Available) DcIcons.PhoneCheck else DcIcons.Cloud,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(26.dp),
        )
    }
}

@Composable
private fun Feature(title: Int, body: Int, badge: Int, color: Color, tint: Color) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                stringResource(title),
                fontFamily = BodyFont,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = DcColors.Ink,
                modifier = Modifier.weight(1f),
            )
            Badge(stringResource(badge), color, tint)
        }
        Text(stringResource(body), style = MaterialTheme.typography.bodySmall, color = DcColors.Muted)
    }
}

@Composable
private fun SettingRow(title: String, caption: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontFamily = BodyFont, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = DcColors.Ink)
            caption?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = DcColors.Muted) }
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedTrackColor = DcColors.Primary,
                checkedThumbColor = Color.White,
                uncheckedTrackColor = DcColors.Divider,
                uncheckedBorderColor = DcColors.BorderStrong,
                uncheckedThumbColor = DcColors.Muted,
            ),
        )
    }
}
