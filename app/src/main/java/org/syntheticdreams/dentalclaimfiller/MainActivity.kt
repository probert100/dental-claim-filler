package org.syntheticdreams.dentalclaimfiller

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import org.syntheticdreams.dentalclaimfiller.ui.debug.ExtractDebugScreen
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
        val app = application as DentalClaimApp
        setContent {
            DentalClaimTheme {
                // Simple screen switch until the real flow lands (M4).
                var showExtractDebug by rememberSaveable { mutableStateOf(false) }
                if (showExtractDebug && BuildConfig.DEBUG) {
                    ExtractDebugScreen(app.claimAi, app.onDeviceModel, onBack = { showExtractDebug = false })
                } else {
                    // Until M4, both receipt actions open the debug extraction screen in debug builds.
                    val openDebug = { if (BuildConfig.DEBUG) showExtractDebug = true }
                    HomeScreen(
                        onPhotographReceipt = openDebug,
                        onChooseFromGallery = openDebug,
                        onOpenPrivacy = {},
                        onOpenProfile = {},
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // The model may have finished downloading, or been removed, while we were away.
        (application as DentalClaimApp).onDeviceModel.refreshAndDownload()
    }
}
