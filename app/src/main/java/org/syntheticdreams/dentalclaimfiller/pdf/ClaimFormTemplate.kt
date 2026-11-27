package org.syntheticdreams.dentalclaimfiller.pdf

import android.content.ContentResolver
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import org.syntheticdreams.dentalclaimfiller.data.EncryptedStore
import org.syntheticdreams.dentalclaimfiller.data.writeAtomically
import java.io.File

/** Saved alongside the imported form. It holds no personal data. */
@Serializable
data class TemplateInfo(
    val matchedFields: Int,
    val expectedFields: Int,
    val formFieldCount: Int,
    val form: String,
    val version: String,
) {
    /** Every field the mapping knows was found, so the built-in mapping fills this form. */
    val fullMatch: Boolean get() = matchedFields == expectedFields
}

sealed interface TemplateState {
    data object Loading : TemplateState
    data object None : TemplateState
    data class Ready(val info: TemplateInfo) : TemplateState
}

/**
 * The user's blank claim form, imported once with the system file picker and kept in
 * app-private storage. The ADA form is never bundled with the app.
 */
class ClaimFormTemplate(
    private val dir: File,
    private val pdf: PdfForms,
    private val mapping: FormMapping,
    scope: CoroutineScope,
) {
    private val mutex = Mutex()
    private val _state = MutableStateFlow<TemplateState>(TemplateState.Loading)
    val state: StateFlow<TemplateState> = _state.asStateFlow()

    val file: File get() = File(dir, "claim-form.pdf")
    private val infoFile get() = File(dir, "claim-form.json")

    init {
        scope.launch(Dispatchers.IO) {
            mutex.withLock {
                _state.value = readInfo()?.let { TemplateState.Ready(it) } ?: TemplateState.None
            }
        }
    }

    /** Copies the picked PDF in, checks its fields, and replaces any earlier form. */
    suspend fun import(resolver: ContentResolver, uri: Uri): TemplateInfo = withContext(Dispatchers.IO) {
        mutex.withLock {
            dir.mkdirs()
            val incoming = File(dir, "incoming.pdf")
            try {
                resolver.openInputStream(uri)?.use { input ->
                    incoming.outputStream().use { output -> copyLimited(input, output) }
                } ?: throw FormProblem(FormProblem.Kind.NotAPdf)
                val names = pdf.inspect(incoming).fieldNames
                val info = TemplateInfo(
                    matchedFields = mapping.allPdfNames.count { it in names },
                    expectedFields = mapping.allPdfNames.size,
                    formFieldCount = names.size,
                    form = mapping.form,
                    version = mapping.version,
                )
                if (!incoming.renameTo(file)) throw java.io.IOException("Could not keep the form")
                writeAtomically(infoFile, EncryptedStore.json.encodeToString(TemplateInfo.serializer(), info).encodeToByteArray())
                _state.value = TemplateState.Ready(info)
                info
            } finally {
                incoming.delete()
            }
        }
    }

    private fun readInfo(): TemplateInfo? = try {
        if (file.exists() && infoFile.exists()) {
            EncryptedStore.json.decodeFromString(TemplateInfo.serializer(), infoFile.readText())
        } else {
            null
        }
    } catch (e: Exception) {
        null
    }

    private fun copyLimited(input: java.io.InputStream, output: java.io.OutputStream) {
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > MAX_BYTES) throw FormProblem(FormProblem.Kind.NotAPdf)
            output.write(buffer, 0, read)
        }
    }

    private companion object {
        const val MAX_BYTES = 25L * 1024 * 1024
    }
}
