package org.syntheticdreams.dentalclaimfiller.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.syntheticdreams.dentalclaimfiller.R
import org.syntheticdreams.dentalclaimfiller.ui.components.DcIcons
import org.syntheticdreams.dentalclaimfiller.ui.theme.DcColors
import org.syntheticdreams.dentalclaimfiller.ui.theme.DcShapes
import org.syntheticdreams.dentalclaimfiller.ui.theme.DentalClaimTheme
import org.syntheticdreams.dentalclaimfiller.ui.theme.SectionLabelStyle

/** Home screen (docs/design-source/Main.dc.html), first-run state with no claims yet. */
@Composable
fun HomeScreen(
    onPhotographReceipt: () -> Unit,
    onChooseFromGallery: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenProfile: () -> Unit,
    modifier: Modifier = Modifier,
    subscriberName: String? = null,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(DcColors.Ground)
            .safeDrawingPadding()
            .padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        HomeHeader(onOpenPrivacy)
        OnDeviceStatusChip()
        NewClaimCard(onPhotographReceipt, onChooseFromGallery)
        RecentClaimsEmpty()
        Spacer(Modifier.weight(1f))
        ProfileRow(onOpenProfile, subscriberName)
    }
}

@Composable
private fun HomeHeader(onOpenPrivacy: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(DcColors.Primary),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.logo_mark),
                    contentDescription = stringResource(R.string.logo_description),
                    modifier = Modifier.size(28.dp),
                )
            }
            Text(stringResource(R.string.home_title), style = MaterialTheme.typography.displaySmall, color = DcColors.Ink)
        }
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(DcShapes.Chip)
                .background(DcColors.Surface)
                .border(1.dp, DcColors.Border, DcShapes.Chip)
                .clickable(role = Role.Button, onClick = onOpenPrivacy),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = DcIcons.ShieldCheck,
                contentDescription = stringResource(R.string.home_privacy_button),
                tint = DcColors.Ink,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun OnDeviceStatusChip() {
    // M5 switches this to the cloud colours when no on-device model is available.
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(DcShapes.Chip)
            .background(DcColors.PrimaryTint)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(DcIcons.Lock, contentDescription = null, tint = DcColors.Primary, modifier = Modifier.size(18.dp))
        Text(stringResource(R.string.home_status_on_device), style = MaterialTheme.typography.labelMedium, color = DcColors.Primary)
    }
}

@Composable
private fun NewClaimCard(onPhotographReceipt: () -> Unit, onChooseFromGallery: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(DcShapes.Hero)
            .background(DcColors.Ink)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(stringResource(R.string.home_new_claim_title), style = MaterialTheme.typography.titleLarge, color = DcColors.Surface)
        Text(
            stringResource(R.string.home_new_claim_body),
            style = MaterialTheme.typography.bodyMedium,
            color = DcColors.OnDark,
        )
        Button(
            onClick = onPhotographReceipt,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            shape = DcShapes.Button,
            colors = ButtonDefaults.buttonColors(containerColor = DcColors.Surface, contentColor = DcColors.Ink),
            elevation = null,
        ) {
            Icon(DcIcons.Camera, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text(stringResource(R.string.home_photograph_receipt), style = MaterialTheme.typography.labelLarge)
        }
        TextButton(
            onClick = onChooseFromGallery,
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp),
            colors = ButtonDefaults.textButtonColors(contentColor = DcColors.Surface),
        ) {
            Text(stringResource(R.string.home_choose_from_gallery), fontSize = 15.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun RecentClaimsEmpty() {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.home_recent_claims).uppercase(), style = SectionLabelStyle)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(DcShapes.Card)
                .background(DcColors.Surface)
                .border(1.dp, DcColors.Border, DcShapes.Card)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(stringResource(R.string.home_empty_title), style = MaterialTheme.typography.titleMedium, color = DcColors.Ink)
            Text(stringResource(R.string.home_empty_body), style = MaterialTheme.typography.bodySmall, color = DcColors.Muted)
        }
    }
}

@Composable
private fun ProfileRow(onOpenProfile: () -> Unit, subscriberName: String?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(DcShapes.Card)
            .border(1.dp, DcColors.Border, DcShapes.Card)
            .clickable(role = Role.Button, onClick = onOpenProfile)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(DcIcons.Person, contentDescription = null, tint = DcColors.Ink, modifier = Modifier.size(20.dp))
            Text(stringResource(R.string.home_profile_row), fontSize = 15.sp, fontWeight = FontWeight.Medium, color = DcColors.Ink)
        }
        Text(
            subscriberName ?: stringResource(R.string.home_profile_not_set_up),
            style = MaterialTheme.typography.bodySmall,
            color = DcColors.Muted,
            maxLines = 1,
        )
    }
}

@Preview(widthDp = 390, heightDp = 844)
@Composable
private fun HomeScreenPreview() {
    DentalClaimTheme {
        HomeScreen(onPhotographReceipt = {}, onChooseFromGallery = {}, onOpenPrivacy = {}, onOpenProfile = {})
    }
}
