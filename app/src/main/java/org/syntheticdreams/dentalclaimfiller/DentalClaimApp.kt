package org.syntheticdreams.dentalclaimfiller

import android.app.Application
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.syntheticdreams.dentalclaimfiller.ai.ClaimAi
import org.syntheticdreams.dentalclaimfiller.ai.FirebaseClaimAi
import org.syntheticdreams.dentalclaimfiller.ai.OnDeviceModel
import org.syntheticdreams.dentalclaimfiller.data.AesGcmBox
import org.syntheticdreams.dentalclaimfiller.data.EncryptedStore
import org.syntheticdreams.dentalclaimfiller.data.KeystoreKey
import org.syntheticdreams.dentalclaimfiller.data.Profile
import org.syntheticdreams.dentalclaimfiller.data.ProfileRepository
import java.io.File

class DentalClaimApp : Application() {
    /** Lives as long as the process; used for work that outlives a screen, like the model download. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val claimAi: ClaimAi by lazy { FirebaseClaimAi(this) }
    val onDeviceModel: OnDeviceModel by lazy { OnDeviceModel(claimAi, appScope) }

    /** Encrypted with a Keystore key; the file is unreadable without it. */
    val profileRepository: ProfileRepository by lazy {
        val box = AesGcmBox(key = KeystoreKey::getOrCreate)
        ProfileRepository(EncryptedStore(File(filesDir, "profile.bin"), Profile.serializer(), box), appScope)
    }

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
