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
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import org.syntheticdreams.dentalclaimfiller.ai.AiFailure
import org.syntheticdreams.dentalclaimfiller.ai.AiResult
import org.syntheticdreams.dentalclaimfiller.ai.ClaimAi
import org.syntheticdreams.dentalclaimfiller.data.EncryptedStore
import org.syntheticdreams.dentalclaimfiller.data.writeAtomically
import java.io.File

/** Saved alongside the imported form. It holds no personal data. */
@Serializable
data class TemplateInfo(
    /** Mapping fields found under their built-in names. */
    val matchedFields: Int,
    val expectedFields: Int,
    val formFieldCount: Int,
    val form: String,
    val version: String,
    /** Identifies the form by its field names, for the cloud match cache. */
    val formKey: String = "",
    /** Further mapping fields found by the cloud match. */
    val cloudMatched: Int = 0,
) {
    val totalMatched: Int get() = matchedFields + cloudMatched

    /** Every field the mapping knows was found, so the form fills completely. */
    val fullMatch: Boolean get() = totalMatched == expectedFields
}

sealed interface TemplateState {
    data object Loading : TemplateState
    data object None : TemplateState
    data class Ready(val info: TemplateInfo) : TemplateState
}

sealed interface CloudMatchResult {
    /** [added] fields matched; 0 means the cloud found no further pairs. */
    data class Done(val added: Int) : CloudMatchResult
    data class Failed(val failure: AiFailure) : CloudMatchResult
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

    /** Built-in field name to this form's name, from the cloud match. Empty for a full match. */
    @Volatile
    var renames: Map<String, String> = emptyMap()
        private set

    val file: File get() = File(dir, "claim-form.pdf")
    private val infoFile get() = File(dir, "claim-form.json")
    private fun matchFile(formKey: String) = File(dir, "match-$formKey.json")

    init {
        scope.launch(Dispatchers.IO) {
            mutex.withLock {
                val info = readInfo()
                renames = info?.let { readMatch(it.formKey) }.orEmpty()
                _state.value = info?.let { TemplateState.Ready(it) } ?: TemplateState.None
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
                val key = FormMatch.formKey(names)
                // The same form was matched in the cloud before: use that answer again.
                val cached = readMatch(key).filterValues { it in names }
                val info = TemplateInfo(
                    matchedFields = mapping.allPdfNames.count { it in names },
                    expectedFields = mapping.allPdfNames.size,
                    formFieldCount = names.size,
                    form = mapping.form,
                    version = mapping.version,
                    formKey = key,
                    cloudMatched = cached.size,
                )
                if (!incoming.renameTo(file)) throw java.io.IOException("Could not keep the form")
                writeInfo(info)
                renames = cached
                _state.value = TemplateState.Ready(info)
                info
            } finally {
                incoming.delete()
            }
        }
    }

    /**
     * Asks the cloud to pair the mapping's fields that this form does not have with the
     * form's unused fields. Only field names and types are sent.
     */
    suspend fun matchInCloud(ai: ClaimAi): CloudMatchResult = withContext(Dispatchers.IO) {
        mutex.withLock {
            val info = (_state.value as? TemplateState.Ready)?.info
                ?: return@withLock CloudMatchResult.Failed(AiFailure(AiFailure.Kind.Unknown, "no form"))
            val form = pdf.inspect(file).fields
            val used = mapping.allPdfNames.filter { it in form }.toSet() + renames.values
            val unmatched = mapping.allPdfKinds.filterKeys { it !in form && it !in renames }
            val candidates = form.filterKeys { it !in used }.filterValues { it != FieldKind.Other }
            if (unmatched.isEmpty() || candidates.isEmpty()) return@withLock CloudMatchResult.Done(0)
            when (val answer = ai.matchFormFields(FormMatch.prompt(unmatched, candidates))) {
                is AiResult.Failure -> CloudMatchResult.Failed(answer.failure)
                is AiResult.Success -> {
                    val added = FormMatch.accept(answer.value, unmatched, candidates)
                    val next = renames + added
                    val key = info.formKey.ifEmpty { FormMatch.formKey(form.keys) }
                    writeAtomically(matchFile(key), EncryptedStore.json.encodeToString(MATCH, next).encodeToByteArray())
                    val updated = info.copy(formKey = key, cloudMatched = next.size)
                    writeInfo(updated)
                    renames = next
                    _state.value = TemplateState.Ready(updated)
                    CloudMatchResult.Done(added.size)
                }
            }
        }
    }

    private fun writeInfo(info: TemplateInfo) =
        writeAtomically(infoFile, EncryptedStore.json.encodeToString(TemplateInfo.serializer(), info).encodeToByteArray())

    private fun readInfo(): TemplateInfo? = try {
        if (file.exists() && infoFile.exists()) {
            EncryptedStore.json.decodeFromString(TemplateInfo.serializer(), infoFile.readText())
        } else {
            null
        }
    } catch (e: Exception) {
        null
    }

    private fun readMatch(formKey: String): Map<String, String> = try {
        val f = matchFile(formKey)
        if (formKey.isNotEmpty() && f.exists()) EncryptedStore.json.decodeFromString(MATCH, f.readText()) else emptyMap()
    } catch (e: Exception) {
        emptyMap()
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
        val MATCH = MapSerializer(String.serializer(), String.serializer())
    }
}
