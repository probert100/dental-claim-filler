package org.syntheticdreams.dentalclaimfiller

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.graphics.toArgb
import org.syntheticdreams.dentalclaimfiller.ui.home.HomeScreen
import org.syntheticdreams.dentalclaimfiller.ui.theme.DcColors
import org.syntheticdreams.dentalclaimfiller.ui.theme.DentalClaimTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val ground = DcColors.Ground.toArgb()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(ground, ground),
            navigationBarStyle = SystemBarStyle.light(ground, ground),
        )
        setContent {
            DentalClaimTheme {
                // Navigation arrives with the other screens (M1 to M5).
                HomeScreen(
                    onPhotographReceipt = {},
                    onChooseFromGallery = {},
                    onOpenPrivacy = {},
                    onOpenProfile = {},
                )
            }
        }
    }
}
