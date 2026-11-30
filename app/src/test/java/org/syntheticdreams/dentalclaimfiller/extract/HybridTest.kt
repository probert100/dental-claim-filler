package org.syntheticdreams.dentalclaimfiller.extract

import android.graphics.Bitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.syntheticdreams.dentalclaimfiller.ai.AiFailure
import org.syntheticdreams.dentalclaimfiller.ai.AiResult
import org.syntheticdreams.dentalclaimfiller.ai.AnsweredBy
import org.syntheticdreams.dentalclaimfiller.ai.ClaimAi
import org.syntheticdreams.dentalclaimfiller.ai.ModelDownload
import org.syntheticdreams.dentalclaimfiller.ai.OnDeviceStatus
import org.syntheticdreams.dentalclaimfiller.ai.ReceiptView
import org.syntheticdreams.dentalclaimfiller.data.AesGcmBox
import org.syntheticdreams.dentalclaimfiller.data.AppSettings
import org.syntheticdreams.dentalclaimfiller.data.ClaimList
import org.syntheticdreams.dentalclaimfiller.data.ClaimRepository
import org.syntheticdreams.dentalclaimfiller.data.EncryptedStore
import org.syntheticdreams.dentalclaimfiller.data.Profile
import org.syntheticdreams.dentalclaimfiller.data.ProfileRepository
import org.syntheticdreams.dentalclaimfiller.data.ReceiptPhotos
import org.syntheticdreams.dentalclaimfiller.data.SettingsRepository
import org.syntheticdreams.dentalclaimfiller.pdf.FormFieldMatches
import javax.crypto.KeyGenerator

/** Records what was asked, so tests can check that nothing went to the cloud. */
private class FakeAi(
    var onDevice: AiFailure? = null,
    var explanation: AiResult<String> = AiResult.Success("A routine check-up.", AnsweredBy.OnDevice, 5),
) : ClaimAi {
    val calls = mutableListOf<String>()
    override suspend fun onDeviceStatus() = OnDeviceStatus.Available
    override fun downloadOnDeviceModel(): Flow<ModelDownload> = emptyFlow()
    override suspend fun extractHeader(receipt: Bitmap): AiResult<ReceiptHeader> {
        calls += "header"
        return AiResult.Failure(onDevice ?: AiFailure(AiFailure.Kind.Unknown))
    }
    override suspend fun extractProcedures(receipt: Bitmap, shows: ReceiptView): AiResult<ProcedureLines> {
        calls += "procedures"
        return AiResult.Failure(onDevice ?: AiFailure(AiFailure.Kind.Unknown))
    }
    override suspend fun extractReceiptInCloud(receipt: Bitmap): AiResult<FullReceipt> {
        calls += "cloud"
        return AiResult.Failure(AiFailure(AiFailure.Kind.Offline))
    }
    override suspend fun explainProcedure(code: String, description: String, cloudOnly: Boolean): AiResult<String> {
        calls += "explain $code ${if (cloudOnly) "cloud" else "phone"}"
        return explanation
    }
    override suspend fun readInsuranceCard(photo: Bitmap, inCloud: Boolean): AiResult<InsuranceCard> {
        calls += "card ${if (inCloud) "cloud" else "phone"}"
        return AiResult.Success(InsuranceCard("JORDAN", "AVERY", "SAMPLE-48213", "00000", "EXAMPLE CO"), if (inCloud) AnsweredBy.Cloud else AnsweredBy.OnDevice, 5)
    }
    override suspend fun readDriverLicense(photo: Bitmap, inCloud: Boolean): AiResult<DriverLicense> {
        calls += "license ${if (inCloud) "cloud" else "phone"}"
        return AiResult.Failure(onDevice ?: AiFailure(AiFailure.Kind.Unknown))
    }
    override suspend fun matchFormFields(prompt: String): AiResult<FormFieldMatches> {
        calls += "match"
        return AiResult.Failure(AiFailure(AiFailure.Kind.Offline))
    }
}

class HybridTest {
    @get:Rule val temp = TemporaryFolder()
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val box = AesGcmBox { key }
    private val scope = CoroutineScope(Dispatchers.Default)

    private fun reader(ai: ClaimAi, status: OnDeviceStatus?, simulate: Boolean = false): ReceiptReader {
        val claims = ClaimRepository(EncryptedStore(temp.root.resolve("claims.bin"), ClaimList.serializer(), box), scope)
        val profiles = ProfileRepository(EncryptedStore(temp.root.resolve("profile.bin"), Profile.serializer(), box), scope)
        val photos = ReceiptPhotos(temp.root.resolve("receipts"), box)
        return ReceiptReader(ai, photos, claims, profiles, scope, modelStatus = { status }, simulateNoModel = { simulate })
    }

    private fun ReceiptReader.settle(): ReadState = runBlocking {
        withTimeout(5_000) { state.first { it !is ReadState.Reading && it != ReadState.Idle } }
    }

    @Test fun phoneWithNoModelAsksForConsentWithoutCallingAnyModel() {
        val ai = FakeAi()
        val reader = reader(ai, OnDeviceStatus.Unavailable)
        reader.start("r1")
        assertEquals(ReadState.NeedsConsent("r1"), reader.settle())
        assertTrue(ai.calls.isEmpty())
    }

    @Test fun demoSwitchAsksForConsentEvenWithAModel() {
        val ai = FakeAi()
        val reader = reader(ai, OnDeviceStatus.Available, simulate = true)
        reader.start("r1")
        assertEquals(ReadState.NeedsConsent("r1"), reader.settle())
        assertTrue(ai.calls.isEmpty())
    }

    @Test fun missingPhotoFailsOnThePhoneAndSendsNothing() {
        val ai = FakeAi()
        val reader = reader(ai, OnDeviceStatus.Available)
        reader.start("r1")
        val state = reader.settle()
        assertTrue(state is ReadState.Failed && !state.cloud)
        assertFalse("cloud" in ai.calls)
    }

    @Test fun cloudReadOnlyStartsWhenAskedAndRemembersItWasTheCloud() {
        val ai = FakeAi()
        val reader = reader(ai, OnDeviceStatus.Unavailable)
        reader.startInCloud("r1")
        // No photo is saved in this test, so it fails before any request; the state says cloud.
        val state = reader.settle()
        assertTrue(state is ReadState.Failed && state.cloud)
    }

    @Test fun settingsKeepTheDemoSwitchOutOfReleaseBuilds() = runBlocking {
        val store = EncryptedStore(temp.root.resolve("settings.bin"), AppSettings.serializer(), box)
        store.write(AppSettings(deletePhotoAfterPdf = false, simulateNoOnDeviceModel = true))
        val release = SettingsRepository(store, scope, allowSimulation = false).current()
        assertFalse(release.simulateNoOnDeviceModel)
        assertFalse(release.deletePhotoAfterPdf)
        val debug = SettingsRepository(store, scope, allowSimulation = true).current()
        assertTrue(debug.simulateNoOnDeviceModel)
    }

    @Test fun settingsDefaultToDeletingThePhoto() = runBlocking {
        val store = EncryptedStore(temp.root.resolve("none.bin"), AppSettings.serializer(), box)
        val settings = SettingsRepository(store, scope, allowSimulation = true)
        assertTrue(settings.current().deletePhotoAfterPdf)
        settings.update { it.copy(deletePhotoAfterPdf = false) }
        assertFalse(SettingsRepository(store, scope, allowSimulation = true).current().deletePhotoAfterPdf)
    }

    private fun explainer(ai: ClaimAi, simulate: Boolean = false) = Explainer(
        ai,
        EncryptedStore(temp.root.resolve("explanations.bin"), ExplanationCache.serializer(), box),
        simulateNoModel = { simulate },
        scope = scope,
    )

    private fun Explainer.await(code: String, description: String): Explanation = runBlocking {
        withTimeout(5_000) { state.first { find(it, code, description) != null } }.let { find(it, code, description)!! }
    }

    @Test fun explanationsAreCachedAndAskedOnce() = runBlocking {
        val ai = FakeAi()
        val first = explainer(ai)
        first.request("d0120", "Periodic exam")
        first.request("D0120", " periodic  EXAM ")
        assertEquals("A routine check-up.", first.await("D0120", "Periodic exam").text)
        assertEquals(listOf("explain D0120 phone"), ai.calls)

        // A new run reads the sealed cache and does not ask again.
        val again = explainer(ai)
        assertEquals(AnsweredBy.OnDevice, again.await("D0120", "Periodic exam").answeredBy)
        again.request("D0120", "Periodic exam")
        assertEquals(1, ai.calls.size)
    }

    @Test fun demoSwitchExplainsInTheCloudOnly() {
        val ai = FakeAi(explanation = AiResult.Success("Cleaning.", AnsweredBy.Cloud, 5))
        val explainer = explainer(ai, simulate = true)
        explainer.request("D1110", "Adult prophy")
        assertEquals(AnsweredBy.Cloud, explainer.await("D1110", "Adult prophy").answeredBy)
        assertEquals(listOf("explain D1110 cloud"), ai.calls)
    }

    /** The fakes never look at the image, so an instance without a constructor call is enough. */
    private val photo: Bitmap = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe")
        .apply { isAccessible = true }.get(null)
        .let { unsafe -> unsafe.javaClass.getMethod("allocateInstance", Class::class.java).invoke(unsafe, Bitmap::class.java) as Bitmap }

    @Test fun documentsAreReadOnThePhoneWhenItHasAModel() = runBlocking {
        val ai = FakeAi()
        val reader = DocumentReader(ai, modelStatus = { OnDeviceStatus.Available }, simulateNoModel = { false })
        assertFalse(reader.asksBeforeReading())
        val result = reader.read(DocumentKind.InsuranceCard, photo, agreedToCloud = false)
        assertTrue(result is AiResult.Success && result.answeredBy == AnsweredBy.OnDevice)
        assertEquals(listOf("card phone"), ai.calls)
    }

    @Test fun documentsAreNotSentWithoutConsentOnAPhoneWithNoModel() = runBlocking {
        val ai = FakeAi()
        val reader = DocumentReader(ai, modelStatus = { OnDeviceStatus.Unavailable }, simulateNoModel = { false })
        assertTrue(reader.asksBeforeReading())
        val refused = reader.read(DocumentKind.DriverLicense, photo, agreedToCloud = false)
        assertEquals(AiFailure.Kind.ModelUnavailable, (refused as AiResult.Failure).failure.kind)
        assertTrue(ai.calls.isEmpty())
        reader.read(DocumentKind.InsuranceCard, photo, agreedToCloud = true)
        assertEquals(listOf("card cloud"), ai.calls)
    }

    @Test fun demoSwitchAsksBeforeReadingDocuments() = runBlocking {
        val reader = DocumentReader(FakeAi(), modelStatus = { OnDeviceStatus.Available }, simulateNoModel = { true })
        assertTrue(reader.asksBeforeReading())
    }

    @Test fun cloudIsNotOfferedWhenItCannotHelp() {
        val reader = DocumentReader(FakeAi(), modelStatus = { OnDeviceStatus.Available }, simulateNoModel = { false })
        assertTrue(reader.cloudCanHelp(AiFailure(AiFailure.Kind.NoUsableAnswer)))
        assertTrue(reader.cloudCanHelp(AiFailure(AiFailure.Kind.ModelUnavailable)))
        assertFalse(reader.cloudCanHelp(AiFailure(AiFailure.Kind.FirebaseNotConfigured)))
        assertFalse(reader.cloudCanHelp(AiFailure(AiFailure.Kind.BackgroundBlocked)))
    }

    @Test fun badCodesAndBlankDescriptionsAreNotExplained() {
        val ai = FakeAi()
        val explainer = explainer(ai)
        explainer.request("X123", "Exam")
        explainer.request("D0120", "  ")
        assertNull(explainer.find(explainer.state.value, "X123", "Exam"))
        Thread.sleep(200)
        assertTrue(ai.calls.isEmpty())
    }
}
