package org.syntheticdreams.dentalclaimfiller

import android.app.Application
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.syntheticdreams.dentalclaimfiller.ai.ClaimAi
import org.syntheticdreams.dentalclaimfiller.ai.FirebaseClaimAi
import org.syntheticdreams.dentalclaimfiller.ai.OnDeviceModel
import org.syntheticdreams.dentalclaimfiller.data.AesGcmBox
import org.syntheticdreams.dentalclaimfiller.data.EncryptedStore
import org.syntheticdreams.dentalclaimfiller.data.FilledForms
import org.syntheticdreams.dentalclaimfiller.data.KeystoreKey
import org.syntheticdreams.dentalclaimfiller.data.Profile
import org.syntheticdreams.dentalclaimfiller.data.ProfileRepository
import org.syntheticdreams.dentalclaimfiller.pdf.ClaimFormTemplate
import org.syntheticdreams.dentalclaimfiller.pdf.ClaimPdfMaker
import org.syntheticdreams.dentalclaimfiller.pdf.FormMapping
import org.syntheticdreams.dentalclaimfiller.pdf.PdfForms
import java.io.File

class DentalClaimApp : Application() {
    /** Lives as long as the process; used for work that outlives a screen, like the model download. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val claimAi: ClaimAi by lazy { FirebaseClaimAi(this) }
    val onDeviceModel: OnDeviceModel by lazy { OnDeviceModel(claimAi, appScope) }

    /** One Keystore key seals the profile and the filled forms; files are unreadable without it. */
    private val storageBox by lazy { AesGcmBox(key = KeystoreKey::getOrCreate) }

    val profileRepository: ProfileRepository by lazy {
        ProfileRepository(EncryptedStore(File(filesDir, "profile.bin"), Profile.serializer(), storageBox), appScope)
    }

    val formMapping: FormMapping by lazy {
        FormMapping.parse(assets.open(FormMapping.ASSET).bufferedReader().use { it.readText() })
    }
    private val pdfForms by lazy { PdfForms(this) }
    val claimFormTemplate: ClaimFormTemplate by lazy {
        ClaimFormTemplate(File(filesDir, "template"), pdfForms, formMapping, appScope)
    }
    val filledForms: FilledForms by lazy {
        FilledForms(File(filesDir, "claims"), File(cacheDir, "shared"), storageBox)
    }
    val claimPdfMaker: ClaimPdfMaker by lazy {
        ClaimPdfMaker(claimFormTemplate, pdfForms, formMapping, filledForms)
    }

    override fun onCreate() {
        super.onCreate()
        // FirebaseInitProvider sets up Firebase only when the build had google-services.json.
        // Without it the app runs with every AI feature off.
        if (FirebaseApp.getApps(this).isNotEmpty()) {
            installAppCheck()
        }
        onDeviceModel.refreshAndDownload()
        // Plain copies made for sharing or printing last only until the next start.
        appScope.launch(Dispatchers.IO) { filledForms.clearShared() }
    }
}
