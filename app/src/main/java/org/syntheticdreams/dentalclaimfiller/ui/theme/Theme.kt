package org.syntheticdreams.dentalclaimfiller.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

/** Corner radii from docs/DESIGN.md. */
object DcShapes {
    val Input = RoundedCornerShape(10.dp)
    val Chip = RoundedCornerShape(12.dp)
    val Card = RoundedCornerShape(14.dp)
    val Button = RoundedCornerShape(14.dp)
    val Hero = RoundedCornerShape(18.dp)
}

private val DcColorScheme = lightColorScheme(
    primary = DcColors.Primary,
    onPrimary = DcColors.Surface,
    primaryContainer = DcColors.PrimaryTint,
    onPrimaryContainer = DcColors.Primary,
    secondary = DcColors.Ink,
    onSecondary = DcColors.Surface,
    tertiary = DcColors.Cloud,
    onTertiary = DcColors.Surface,
    tertiaryContainer = DcColors.CloudTint,
    onTertiaryContainer = DcColors.Cloud,
    background = DcColors.Ground,
    onBackground = DcColors.Ink,
    surface = DcColors.Surface,
    onSurface = DcColors.Ink,
    surfaceVariant = DcColors.Ground,
    onSurfaceVariant = DcColors.Muted,
    surfaceContainerLowest = DcColors.Surface,
    surfaceContainerLow = DcColors.Surface,
    surfaceContainer = DcColors.Surface,
    surfaceContainerHigh = DcColors.Surface,
    surfaceContainerHighest = DcColors.Surface,
    outline = DcColors.BorderStrong,
    outlineVariant = DcColors.Divider,
    error = DcColors.Error,
    onError = DcColors.Surface,
    errorContainer = DcColors.ErrorTint,
    onErrorContainer = DcColors.OnErrorTint,
)

@Composable
fun DentalClaimTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DcColorScheme,
        typography = DcTypography,
        shapes = Shapes(
            small = DcShapes.Input,
            medium = DcShapes.Card,
            large = DcShapes.Hero,
        ),
        content = content,
    )
}
