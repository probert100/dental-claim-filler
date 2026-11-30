package org.syntheticdreams.dentalclaimfiller.ai

import android.graphics.Bitmap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import org.syntheticdreams.dentalclaimfiller.extract.DriverLicense
import org.syntheticdreams.dentalclaimfiller.extract.FullReceipt
import org.syntheticdreams.dentalclaimfiller.extract.InsuranceCard
import org.syntheticdreams.dentalclaimfiller.extract.ProcedureLines
import org.syntheticdreams.dentalclaimfiller.extract.ReceiptHeader
import org.syntheticdreams.dentalclaimfiller.pdf.FormFieldMatches
import java.util.concurrent.atomic.AtomicInteger

/** A model whose status and download flow the test controls. */
private class StatusAi(@Volatile var status: OnDeviceStatus, private val download: () -> Flow<ModelDownload>) : ClaimAi {
    val downloads = AtomicInteger()
    override suspend fun onDeviceStatus() = status
    override fun downloadOnDeviceModel(): Flow<ModelDownload> {
        downloads.incrementAndGet()
        return download()
    }
    private fun <T> unused(): AiResult<T> = AiResult.Failure(AiFailure(AiFailure.Kind.Unknown))
    override suspend fun extractHeader(receipt: Bitmap): AiResult<ReceiptHeader> = unused()
    override suspend fun extractProcedures(receipt: Bitmap, shows: ReceiptView): AiResult<ProcedureLines> = unused()
    override suspend fun extractReceiptInCloud(receipt: Bitmap): AiResult<FullReceipt> = unused()
    override suspend fun explainProcedure(code: String, description: String, cloudOnly: Boolean): AiResult<String> = unused()
    override suspend fun readInsuranceCard(photo: Bitmap, inCloud: Boolean): AiResult<InsuranceCard> = unused()
    override suspend fun readDriverLicense(photo: Bitmap, inCloud: Boolean): AiResult<DriverLicense> = unused()
    override suspend fun matchFormFields(prompt: String): AiResult<FormFieldMatches> = unused()
}

class OnDeviceModelTest {
    private val scope = CoroutineScope(Dispatchers.Default)

    private fun waitFor(condition: () -> Boolean) = runBlocking {
        withTimeout(5_000) { while (!condition()) kotlinx.coroutines.delay(10) }
    }

    @Test fun stalledDownloadIsAskedAgainWhenAiCoreIsNotDownloading() {
        val ai = StatusAi(OnDeviceStatus.Downloadable) { flow { awaitCancellation() } }
        val model = OnDeviceModel(ai, scope)
        model.refreshAndDownload()
        waitFor { ai.downloads.get() == 1 }
        model.refreshAndDownload()
        waitFor { ai.downloads.get() == 2 }
    }

    @Test fun runningDownloadIsNotStartedTwice() {
        val ai = StatusAi(OnDeviceStatus.Downloading) { flow { awaitCancellation() } }
        val model = OnDeviceModel(ai, scope)
        model.refreshAndDownload()
        waitFor { ai.downloads.get() == 1 }
        model.refreshAndDownload()
        Thread.sleep(200)
        assertEquals(1, ai.downloads.get())
    }

    @Test fun flowThatEndsWithoutAFinalEventReadsTheStatusAgain() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val ai = StatusAi(OnDeviceStatus.Downloading) { flow { emit(ModelDownload.Started(100)); gate.await() } }
        val model = OnDeviceModel(ai, scope)
        model.refreshAndDownload()
        waitFor { ai.downloads.get() == 1 }
        ai.status = OnDeviceStatus.Available
        gate.complete(Unit)
        // The flow ended after Started with no Completed: the app asks AICore.
        withTimeout(5_000) { model.state.first { it.status == OnDeviceStatus.Available } }
        Unit
    }
}
