package org.syntheticdreams.dentalclaimfiller.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.syntheticdreams.dentalclaimfiller.ui.theme.BodyFont
import org.syntheticdreams.dentalclaimfiller.ui.theme.DcColors
import org.syntheticdreams.dentalclaimfiller.ui.theme.DcShapes

/** A field that looks like the text inputs and opens a menu of [options] (key to label). */
@Composable
fun <T> DcDropdownField(
    label: String,
    value: String,
    options: List<Pair<T, String>>,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    error: String? = null,
) {
    var open by remember { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            label,
            fontFamily = BodyFont,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = DcColors.Muted,
            modifier = Modifier.clearAndSetSemantics {},
        )
        Box {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .clip(DcShapes.Input)
                    .background(DcColors.Surface)
                    .border(if (error != null) 2.dp else 1.dp, if (error != null) DcColors.Error else DcColors.BorderStrong, DcShapes.Input)
                    .clickable(role = Role.DropdownList) { open = true }
                    .semantics {
                        contentDescription = label
                        stateDescription = value
                        if (error != null) error(error)
                    }
                    .padding(start = 12.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    value,
                    fontFamily = BodyFont,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = DcColors.Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(DcIcons.ChevronDown, contentDescription = null, tint = DcColors.Muted, modifier = Modifier.size(18.dp))
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = DcColors.Surface) {
                options.forEach { (key, text) ->
                    DropdownMenuItem(
                        text = { Text(text, fontFamily = BodyFont, fontSize = 15.sp, color = DcColors.Ink) },
                        onClick = {
                            open = false
                            onSelect(key)
                        },
                    )
                }
            }
        }
        error?.let { ErrorText(it) }
    }
}

/**
 * An issue that is not tied to one field. Errors use the error tint (Review.dc.html);
 * warnings are neutral, because red is only for errors.
 */
@Composable
fun IssueBanner(message: String, isError: Boolean, fixLabel: String?, onFix: (() -> Unit)?) {
    val content = if (isError) DcColors.OnErrorTint else DcColors.Ink
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(DcShapes.Card)
            .background(if (isError) DcColors.ErrorTint else DcColors.Surface)
            .then(if (isError) Modifier else Modifier.border(1.dp, DcColors.BorderStrong, DcShapes.Card))
            .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
            .heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(if (isError) DcIcons.Warning else DcIcons.Alert, contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
        Text(
            message,
            fontFamily = BodyFont,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            color = content,
            modifier = Modifier.weight(1f).padding(vertical = 6.dp),
        )
        if (fixLabel != null && onFix != null) {
            Box(
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .clip(DcShapes.Input)
                    .clickable(role = Role.Button, onClick = onFix)
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    fixLabel,
                    fontFamily = BodyFont,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = content,
                    textDecoration = TextDecoration.Underline,
                )
            }
        }
    }
}

/** A tinted chip with an icon, such as "Read on this phone" or the PDF-ready privacy note. */
@Composable
fun TintChip(text: String, icon: ImageVector, color: Color, tint: Color) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(DcShapes.Chip)
            .background(tint)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = color)
    }
}
