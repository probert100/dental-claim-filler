package org.syntheticdreams.dentalclaimfiller

import android.app.Application
import com.google.firebase.FirebaseApp

class DentalClaimApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // FirebaseInitProvider sets up Firebase only when the build had google-services.json.
        // Without it the app runs with every AI feature off.
        if (FirebaseApp.getApps(this).isNotEmpty()) {
            installAppCheck()
        }
    }
}
