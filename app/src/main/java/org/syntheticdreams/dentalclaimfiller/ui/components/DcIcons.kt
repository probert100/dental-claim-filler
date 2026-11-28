package org.syntheticdreams.dentalclaimfiller.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * Outline icons from the design source (24-unit grid, 1.8 stroke). They are drawn in
 * black and tinted by Icon(), so they take LocalContentColor or an explicit tint.
 */
object DcIcons {
    val Lock: ImageVector by lazy {
        strokeIcon(
            "Lock",
            "M7 11h10a2 2 0 0 1 2 2v5a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2v-5a2 2 0 0 1 2-2z",
            "M8 11V8a4 4 0 0 1 8 0v3",
        )
    }
    val ShieldCheck: ImageVector by lazy {
        strokeIcon(
            "ShieldCheck",
            "M12 3l7 3v5c0 4.5-3 8.3-7 10-4-1.7-7-5.5-7-10V6l7-3z",
            "M9 12l2 2 4-4",
        )
    }
    val Camera: ImageVector by lazy {
        strokeIcon(
            "Camera",
            "M4 8h3l2-3h6l2 3h3v11H4z",
            "M15.5 13a3.5 3.5 0 1 1-7 0a3.5 3.5 0 1 1 7 0z",
        )
    }
    val Person: ImageVector by lazy {
        strokeIcon(
            "Person",
            "M16 8a4 4 0 1 1-8 0a4 4 0 1 1 8 0z",
            "M4 20c1.5-3.5 4.5-5 8-5s6.5 1.5 8 5",
        )
    }

    val Back: ImageVector by lazy { strokeIcon("Back", "M15 5l-7 7 7 7") }
    val Plus: ImageVector by lazy { strokeIcon("Plus", "M12 5v14", "M5 12h14") }
    val ChevronRight: ImageVector by lazy { strokeIcon("ChevronRight", "M9 5l7 7-7 7") }
    val ChevronDown: ImageVector by lazy { strokeIcon("ChevronDown", "M6 9l6 6 6-6") }
    val Check: ImageVector by lazy { strokeIcon("Check", "M5 12.5l4.5 4.5L19 7.5") }
    val Warning: ImageVector by lazy { strokeIcon("Warning", "M12 4l9 16H3z", "M12 10v4", "M12 17v.5") }
    val Close: ImageVector by lazy { strokeIcon("Close", "M6 6l12 12", "M18 6L6 18") }
    val Share: ImageVector by lazy { strokeIcon("Share", "M12 15V4", "M8 8l4-4 4 4", "M5 13v6h14v-6") }
    val Rotate: ImageVector by lazy { strokeIcon("Rotate", "M20 11a8 8 0 1 0-2.3 5.7", "M20 4v7h-7") }
    val Cloud: ImageVector by lazy { strokeIcon("Cloud", "M7 18a4 4 0 0 1-.5-7.97A6 6 0 0 1 18 9.5a4.25 4.25 0 0 1-.5 8.5z") }
    val PhoneCheck: ImageVector by lazy {
        strokeIcon(
            "PhoneCheck",
            "M9 3h6a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H9a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z",
            "M10 12l1.5 1.5L14 11",
        )
    }
    val Alert: ImageVector by lazy {
        strokeIcon(
            "Alert",
            "M21 12a9 9 0 1 1-18 0a9 9 0 1 1 18 0z",
            "M12 7.5v5.5",
            "M12 16.5h.01",
        )
    }

    private fun strokeIcon(name: String, vararg paths: String): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            paths.forEach { d ->
                addPath(
                    pathData = addPathNodes(d),
                    fill = null,
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = 1.8f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()
}
