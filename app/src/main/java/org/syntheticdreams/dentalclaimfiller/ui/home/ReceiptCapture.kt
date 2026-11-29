package org.syntheticdreams.dentalclaimfiller.ui.home

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.syntheticdreams.dentalclaimfiller.DentalClaimApp
import org.syntheticdreams.dentalclaimfiller.data.newId
import org.syntheticdreams.dentalclaimfiller.extract.ImagePrep
import java.io.File

/** The two ways to start a claim, plus whether a photo is being prepared or failed to open. */
class ReceiptCapture(
    val takePhoto: () -> Unit,
    val chooseFromGallery: () -> Unit,
    val preparing: Boolean,
    val failed: Boolean,
)

/**
 * Camera and gallery for a new receipt. The photo is made upright and small (ImagePrep),
 * sealed under a new claim id with a larger copy beside it, and the camera's own file is deleted straight away. Then
 * [onSaved] gets the id. No camera permission is needed: the system camera app takes the
 * photo and writes it to a file this app shares with it for that one capture.
 */
@Composable
fun rememberReceiptCapture(app: DentalClaimApp, onSaved: (String) -> Unit): ReceiptCapture {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var preparing by rememberSaveable { mutableStateOf(false) }
    var failed by rememberSaveable { mutableStateOf(false) }
    // Kept across process death: the camera app may run long enough for this app to be stopped.
    var pendingCapture by rememberSaveable { mutableStateOf<String?>(null) }

    fun prepare(uri: Uri, cleanup: File?) {
        preparing = true
        failed = false
        scope.launch {
            val id = try {
                withContext(Dispatchers.IO) {
                    val full = ImagePrep.load(context, uri, longEdge = ImagePrep.FULL_LONG_EDGE_PX)
                    val small = ImagePrep.scaled(full)
                    val id = newId()
                    app.receiptPhotos.save(id, ImagePrep.toJpeg(small))
                    // The larger copy is for zooming in and reading in parts; a small photo is its own.
                    if (small !== full) {
                        app.receiptPhotos.saveFull(id, ImagePrep.toJpeg(full))
                        small.recycle()
                    }
                    full.recycle()
                    id
                }
            } catch (e: Exception) {
                null
            } finally {
                withContext(Dispatchers.IO) { cleanup?.delete() }
                preparing = false
            }
            if (id == null) failed = true else onSaved(id)
        }
    }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val file = pendingCapture?.let(::File)
        pendingCapture = null
        if (taken && file != null && file.length() > 0) {
            prepare(Uri.fromFile(file), cleanup = file)
        } else {
            file?.delete()
        }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { picked ->
        if (picked != null) prepare(picked, cleanup = null)
    }

    fun openGallery() {
        gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    return ReceiptCapture(
        takePhoto = {
            failed = false
            val dir = app.captureDir.apply { mkdirs() }
            val file = File(dir, "receipt-${System.currentTimeMillis()}.jpg")
            pendingCapture = file.absolutePath
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
            try {
                camera.launch(uri)
            } catch (e: ActivityNotFoundException) {
                // No camera app on this phone: fall back to the gallery.
                pendingCapture = null
                openGallery()
            }
        },
        chooseFromGallery = {
            failed = false
            openGallery()
        },
        preparing = preparing,
        failed = failed,
    )
}
