package org.syntheticdreams.dentalclaimfiller.ui.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.res.pluralStringResource
import org.syntheticdreams.dentalclaimfiller.ui.components.NoticeCard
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

/** One row of "Recent claims". */
data class ClaimRowData(
    val id: String,
    val patient: String,
    val detail: String,
    val amount: String,
    val status: ClaimRowStatus,
)

sealed interface ClaimRowStatus {
    data object PdfReady : ClaimRowStatus
    data class Issues(val count: Int) : ClaimRowStatus
    data object ReadyToMake : ClaimRowStatus
}

/** What the status chip says about reading receipts. */
enum class ReadingStatus { OnDevice, Downloading, Cloud }

/** Home screen (docs/design-source/Main.dc.html). */
@Composable
fun HomeScreen(
    onPhotographReceipt: () -> Unit,
    onChooseFromGallery: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenProfile: () -> Unit,
    modifier: Modifier = Modifier,
    readingStatus: ReadingStatus = ReadingStatus.OnDevice,
    subscriberName: String? = null,
    claims: List<ClaimRowData> = emptyList(),
    onOpenClaim: (String) -> Unit = {},
    notice: String? = null,
    preparing: Boolean = false,
    onLogoLongPress: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(DcColors.Ground)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        HomeHeader(onOpenPrivacy, onLogoLongPress)
        ReadingStatusChip(readingStatus)
        notice?.let { NoticeCard(it) }
        NewClaimCard(onPhotographReceipt, onChooseFromGallery, preparing)
        if (claims.isEmpty()) RecentClaimsEmpty() else RecentClaims(claims, onOpenClaim)
        ProfileRow(onOpenProfile, subscriberName)
    }
}

@Composable
private fun RecentClaims(claims: List<ClaimRowData>, onOpenClaim: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.home_recent_claims).uppercase(), style = SectionLabelStyle)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(DcShapes.Card)
                .background(DcColors.Surface)
                .border(1.dp, DcColors.Border, DcShapes.Card),
        ) {
            claims.forEachIndexed { i, row ->
                if (i > 0) HorizontalDivider(color = DcColors.Divider, thickness = 1.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button) { onOpenClaim(row.id) }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(row.patient, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = DcColors.Ink, maxLines = 1)
                        Text(row.detail, style = MaterialTheme.typography.bodySmall, color = DcColors.Muted, maxLines = 1)
                    }
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(row.amount, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = DcColors.Ink)
                        val (text, color) = when (val status = row.status) {
                            ClaimRowStatus.PdfReady -> stringResource(R.string.home_status_ready) to DcColors.Primary
                            ClaimRowStatus.ReadyToMake -> stringResource(R.string.home_status_to_make) to DcColors.Muted
                            is ClaimRowStatus.Issues -> pluralStringResource(R.plurals.home_status_issues, status.count, status.count) to DcColors.Error
                        }
                        Text(text, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = color)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomeHeader(onOpenPrivacy: () -> Unit, onLogoLongPress: (() -> Unit)?) {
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
                    .background(DcColors.Primary)
                    .then(if (onLogoLongPress != null) Modifier.combinedClickable(onClick = {}, onLongClick = onLogoLongPress) else Modifier),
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

/** Blue while receipts are read on this phone; the cloud colours when they cannot be. */
@Composable
private fun ReadingStatusChip(status: ReadingStatus) {
    val cloud = status == ReadingStatus.Cloud
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(DcShapes.Chip)
            .background(if (cloud) DcColors.CloudTint else DcColors.PrimaryTint)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val color = if (cloud) DcColors.Cloud else DcColors.Primary
        Icon(if (cloud) DcIcons.Cloud else DcIcons.Lock, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
        Text(
            stringResource(
                when (status) {
                    ReadingStatus.OnDevice -> R.string.home_status_on_device
                    ReadingStatus.Downloading -> R.string.home_status_downloading
                    ReadingStatus.Cloud -> R.string.home_status_cloud
                },
            ),
            style = MaterialTheme.typography.labelMedium,
            color = color,
        )
    }
}

@Composable
private fun NewClaimCard(onPhotographReceipt: () -> Unit, onChooseFromGallery: () -> Unit, preparing: Boolean) {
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
            enabled = !preparing,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            shape = DcShapes.Button,
            colors = ButtonDefaults.buttonColors(
                containerColor = DcColors.Surface,
                contentColor = DcColors.Ink,
                disabledContainerColor = DcColors.OnDark,
                disabledContentColor = DcColors.Ink,
            ),
            elevation = null,
        ) {
            Icon(DcIcons.Camera, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                stringResource(if (preparing) R.string.home_preparing else R.string.home_photograph_receipt),
                style = MaterialTheme.typography.labelLarge,
            )
        }
        TextButton(
            onClick = onChooseFromGallery,
            enabled = !preparing,
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp),
            colors = ButtonDefaults.textButtonColors(contentColor = DcColors.Surface),
        ) {
            Text(stringResource(R.string.home_choose_from_gallery), fontSize = 15.sp, fontWeight = FontWeight.Medium)
        }
        // The phone's own document scanner (outside this app) crops and flattens the page,
        // which helps the on-device model most with long, crowded receipts.
        Text(
            stringResource(R.string.home_scan_tip),
            style = MaterialTheme.typography.bodySmall,
            color = DcColors.OnDark,
        )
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
