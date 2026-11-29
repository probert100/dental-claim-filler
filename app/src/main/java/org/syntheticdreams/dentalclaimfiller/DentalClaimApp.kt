package org.syntheticdreams.dentalclaimfiller

import android.app.Application
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.syntheticdreams.dentalclaimfiller.ai.ClaimAi
import org.syntheticdreams.dentalclaimfiller.ai.FirebaseClaimAi
import org.syntheticdreams.dentalclaimfiller.ai.OnDeviceModel
import org.syntheticdreams.dentalclaimfiller.data.AesGcmBox
import org.syntheticdreams.dentalclaimfiller.data.AppSettings
import org.syntheticdreams.dentalclaimfiller.data.SettingsRepository
import org.syntheticdreams.dentalclaimfiller.data.ClaimList
import org.syntheticdreams.dentalclaimfiller.data.ClaimRepository
import org.syntheticdreams.dentalclaimfiller.data.ClaimsState
import org.syntheticdreams.dentalclaimfiller.data.EncryptedStore
import org.syntheticdreams.dentalclaimfiller.data.FilledForms
import org.syntheticdreams.dentalclaimfiller.data.KeystoreKey
import org.syntheticdreams.dentalclaimfiller.data.Profile
import org.syntheticdreams.dentalclaimfiller.data.ProfileRepository
import org.syntheticdreams.dentalclaimfiller.data.ReceiptPhotos
import org.syntheticdreams.dentalclaimfiller.extract.DocumentReader
import org.syntheticdreams.dentalclaimfiller.extract.Explainer
import org.syntheticdreams.dentalclaimfiller.extract.ExplanationCache
import org.syntheticdreams.dentalclaimfiller.extract.ReceiptReader
import org.syntheticdreams.dentalclaimfiller.pdf.ClaimFinisher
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

    val settings: SettingsRepository by lazy {
        SettingsRepository(
            EncryptedStore(File(filesDir, "settings.bin"), AppSettings.serializer(), storageBox),
            appScope,
            allowSimulation = BuildConfig.DEBUG,
        )
    }
    val explainer: Explainer by lazy {
        Explainer(
            claimAi,
            EncryptedStore(File(filesDir, "explanations.bin"), ExplanationCache.serializer(), storageBox),
            simulateNoModel = { settings.simulatingNoModel },
            scope = appScope,
        )
    }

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

    val claimRepository: ClaimRepository by lazy {
        ClaimRepository(EncryptedStore(File(filesDir, "claims.bin"), ClaimList.serializer(), storageBox), appScope)
    }
    val receiptPhotos: ReceiptPhotos by lazy { ReceiptPhotos(File(filesDir, "receipts"), storageBox) }
    val receiptReader: ReceiptReader by lazy {
        ReceiptReader(
            claimAi, receiptPhotos, claimRepository, profileRepository, appScope,
            modelStatus = { onDeviceModel.state.value.status },
            simulateNoModel = { settings.current().simulateNoOnDeviceModel },
        )
    }
    val claimFinisher: ClaimFinisher by lazy {
        ClaimFinisher(
            claimPdfMaker, claimFormTemplate, pdfForms, filledForms, claimRepository, profileRepository, receiptPhotos,
            deletePhotoAfterPdf = { settings.current().deletePhotoAfterPdf },
        )
    }

    /** Where the camera app writes a new photo. It is deleted as soon as the photo is prepared. */
    val captureDir: File get() = File(cacheDir, "capture")
    val documentReader: DocumentReader by lazy {
        DocumentReader(
            claimAi,
            modelStatus = { onDeviceModel.state.value.status },
            simulateNoModel = { settings.current().simulateNoOnDeviceModel },
        )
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
        appScope.launch(Dispatchers.IO) {
            filledForms.clearShared()
            captureDir.listFiles()?.forEach { it.delete() }
            // A photo whose claim was never saved (the app was closed while reading) is dropped after a day.
            val claims = claimRepository.state.first { it is ClaimsState.Ready } as ClaimsState.Ready
            receiptPhotos.deleteOrphans(claims.claims.map { it.id }.toSet(), System.currentTimeMillis() - DAY_MILLIS)
        }
    }

    private companion object {
        const val DAY_MILLIS = 24L * 60 * 60 * 1000
    }
}
