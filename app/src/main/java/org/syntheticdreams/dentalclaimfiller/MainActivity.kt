package org.syntheticdreams.dentalclaimfiller

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.graphics.toArgb
import org.syntheticdreams.dentalclaimfiller.ui.AppNavigation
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
        val app = application as DentalClaimApp
        setContent {
            DentalClaimTheme {
                AppNavigation(app)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // The model may have finished downloading, or been removed, while we were away.
        (application as DentalClaimApp).onDeviceModel.refreshAndDownload()
    }
}
