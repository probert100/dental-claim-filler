package org.syntheticdreams.dentalclaimfiller.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.syntheticdreams.dentalclaimfiller.ui.theme.BodyFont
import org.syntheticdreams.dentalclaimfiller.ui.theme.DcColors
import org.syntheticdreams.dentalclaimfiller.ui.theme.DcShapes
import org.syntheticdreams.dentalclaimfiller.ui.theme.SectionLabelStyle
import org.syntheticdreams.dentalclaimfiller.validate.DateText

private val InputTextStyle = TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.Medium, fontSize = 15.sp, color = DcColors.Ink)

/** Back arrow, screen title and an optional caption (Setup.dc.html header). */
@Composable
fun ScreenHeader(title: String, onBack: () -> Unit, backLabel: String, caption: String? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            modifier = Modifier
                .offset(x = (-10).dp)
                .size(44.dp)
                .clip(DcShapes.Chip)
                .clickable(role = Role.Button, onClick = onBack)
                .semantics { contentDescription = backLabel },
            contentAlignment = Alignment.Center,
        ) {
            Icon(DcIcons.Back, contentDescription = null, tint = DcColors.Ink, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.offset(x = (-10).dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.headlineSmall, color = DcColors.Ink)
            caption?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = DcColors.Muted) }
        }
    }
}

/** Label above a 46 dp input. An error draws a 2 dp red border plus an icon and text. */
@Composable
fun DcTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    error: String? = null,
    placeholder: String? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // The field itself carries the label for screen readers, so the visible label is hidden from them.
        Text(
            label,
            fontFamily = BodyFont,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = DcColors.Muted,
            modifier = Modifier.clearAndSetSemantics {},
        )
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = InputTextStyle,
            cursorBrush = SolidColor(DcColors.Primary),
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType, capitalization = capitalization),
            visualTransformation = visualTransformation,
            modifier = Modifier
                .fillMaxWidth()
                .semantics {
                    contentDescription = label
                    if (error != null) error(error)
                },
            decorationBox = { inner ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .clip(DcShapes.Input)
                        .background(DcColors.Surface)
                        .border(
                            width = if (error != null) 2.dp else 1.dp,
                            color = if (error != null) DcColors.Error else DcColors.BorderStrong,
                            shape = DcShapes.Input,
                        )
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (value.isEmpty() && placeholder != null) {
                        Text(placeholder, style = InputTextStyle.copy(fontWeight = FontWeight.Normal), color = DcColors.Muted)
                    }
                    inner()
                }
            },
        )
        error?.let { ErrorText(it) }
    }
}

/** Date input that holds digits only and shows MM/DD/YYYY. */
@Composable
fun DcDateField(
    label: String,
    digits: String,
    onDigitsChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    error: String? = null,
) {
    DcTextField(
        label = label,
        value = digits,
        onValueChange = { onDigitsChange(DateText.digitsOf(it)) },
        modifier = modifier,
        error = error,
        placeholder = "MM/DD/YYYY",
        keyboardType = KeyboardType.Number,
        visualTransformation = DateVisualTransformation,
    )
}

private object DateVisualTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val digits = text.text
        return TransformedText(
            AnnotatedString(DateText.format(digits)),
            object : OffsetMapping {
                override fun originalToTransformed(offset: Int) = DateText.originalToTransformed(offset, digits.length)
                override fun transformedToOriginal(offset: Int) = DateText.transformedToOriginal(offset, digits.length)
            },
        )
    }
}

@Composable
fun ErrorText(message: String) {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(DcIcons.Alert, contentDescription = null, tint = DcColors.Error, modifier = Modifier.size(16.dp).offset(y = 1.dp))
        Text(message, style = MaterialTheme.typography.bodySmall, color = DcColors.Error)
    }
}

/** A row of equal options, one selected; used for gender and relationship. */
@Composable
fun <T> ChoiceRow(
    label: String,
    options: List<Pair<T, String>>,
    selected: T?,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, fontFamily = BodyFont, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = DcColors.Muted)
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (value, text) ->
                val isSelected = value == selected
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(DcShapes.Input)
                        .background(if (isSelected) DcColors.PrimaryTint else DcColors.Surface)
                        .border(1.dp, if (isSelected) DcColors.Primary else DcColors.BorderStrong, DcShapes.Input)
                        .selectable(selected = isSelected, role = Role.RadioButton, onClick = { onSelect(value) })
                        .padding(horizontal = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        lineHeight = 16.sp,
                        fontFamily = BodyFont,
                        fontSize = 14.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (isSelected) DcColors.Primary else DcColors.Ink,
                    )
                }
            }
        }
    }
}

/** Two equal columns, as in the design's two-column grid. */
@Composable
fun FieldPair(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top, content = content)
}

/** White card with a hairline border and an uppercase heading. */
@Composable
fun DcCard(title: String?, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(DcShapes.Card)
            .background(DcColors.Surface)
            .border(1.dp, DcColors.Border, DcShapes.Card)
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
    ) {
        title?.let { Text(it.uppercase(), style = SectionLabelStyle, modifier = Modifier.padding(bottom = 4.dp)) }
        content()
    }
}

/** A tappable row inside a card: main text on the left, secondary text and a chevron on the right. */
@Composable
fun CardRow(primary: String, secondary: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(primary, fontFamily = BodyFont, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = DcColors.Ink, modifier = Modifier.weight(1f))
        Text(secondary, fontFamily = BodyFont, fontSize = 14.sp, color = DcColors.Muted, maxLines = 1)
        Icon(DcIcons.ChevronRight, contentDescription = null, tint = DcColors.Muted, modifier = Modifier.size(18.dp))
    }
    HorizontalDivider(color = DcColors.Divider, thickness = 1.dp)
}

/** "Add a family member" style action at the bottom of a card. */
@Composable
fun CardAddButton(text: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(DcIcons.Plus, contentDescription = null, tint = DcColors.Primary, modifier = Modifier.size(18.dp))
        Text(text, fontFamily = BodyFont, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = DcColors.Primary)
    }
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().height(52.dp),
        shape = DcShapes.Button,
        colors = ButtonDefaults.buttonColors(containerColor = DcColors.Primary, contentColor = Color.White),
        elevation = null,
    ) { Text(text, style = MaterialTheme.typography.labelLarge) }
}

@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().height(52.dp),
        shape = DcShapes.Button,
        border = androidx.compose.foundation.BorderStroke(1.dp, DcColors.BorderStrong),
        colors = ButtonDefaults.outlinedButtonColors(containerColor = DcColors.Surface, contentColor = DcColors.Ink),
    ) { Text(text, style = MaterialTheme.typography.labelLarge) }
}

/** Filled in the cloud colour: only for actions that send something to the cloud. */
@Composable
fun CloudButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().height(52.dp),
        shape = DcShapes.Button,
        colors = ButtonDefaults.buttonColors(containerColor = DcColors.Cloud, contentColor = Color.White),
        elevation = null,
    ) { Text(text, style = MaterialTheme.typography.labelLarge) }
}

/** A 44 dp text button in the link colour, such as "Where your data goes". */
@Composable
fun LinkButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = DcColors.Primary) {
    TextButton(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().height(44.dp),
        colors = ButtonDefaults.textButtonColors(contentColor = color),
    ) { Text(text, fontFamily = BodyFont, fontSize = 15.sp, fontWeight = FontWeight.Medium) }
}

/** Small tinted label such as "This phone" or "Cloud". */
@Composable
fun Badge(text: String, color: Color, tint: Color) {
    Text(
        text,
        fontFamily = BodyFont,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        color = color,
        maxLines = 1,
        modifier = Modifier
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
            .background(tint)
            .padding(horizontal = 9.dp, vertical = 3.dp),
    )
}

@Composable
fun QuietButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    TextButton(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().height(44.dp),
        colors = ButtonDefaults.textButtonColors(contentColor = DcColors.Muted),
    ) { Text(text, fontFamily = BodyFont, fontSize = 15.sp, fontWeight = FontWeight.Medium) }
}

/** Neutral notice on the ground colour; not for errors and not for cloud. */
@Composable
fun NoticeCard(text: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(DcShapes.Card)
            .background(DcColors.Surface)
            .border(1.dp, DcColors.BorderStrong, DcShapes.Card)
            .padding(14.dp),
    ) { Text(text, style = MaterialTheme.typography.bodyMedium, color = DcColors.InkSoft) }
}
