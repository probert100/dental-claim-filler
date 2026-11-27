package org.syntheticdreams.dentalclaimfiller

import android.app.Application
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.syntheticdreams.dentalclaimfiller.ai.ClaimAi
import org.syntheticdreams.dentalclaimfiller.ai.FirebaseClaimAi
import org.syntheticdreams.dentalclaimfiller.ai.OnDeviceModel

class DentalClaimApp : Application() {
    /** Lives as long as the process; used for work that outlives a screen, like the model download. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val claimAi: ClaimAi by lazy { FirebaseClaimAi(this) }
    val onDeviceModel: OnDeviceModel by lazy { OnDeviceModel(claimAi, appScope) }

    override fun onCreate() {
        super.onCreate()
        // FirebaseInitProvider sets up Firebase only when the build had google-services.json.
        // Without it the app runs with every AI feature off.
        if (FirebaseApp.getApps(this).isNotEmpty()) {
            installAppCheck()
        }
        onDeviceModel.refreshAndDownload()
    }
}
