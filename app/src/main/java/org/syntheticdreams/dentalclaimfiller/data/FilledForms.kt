package org.syntheticdreams.dentalclaimfiller.data

import java.io.File

/**
 * Filled claim forms, sealed with the same Keystore key as the profile. A readable copy is
 * written to the cache only when the user shares or prints, because the receiving app needs
 * a plain file; those copies are deleted the next time the app starts.
 */
class FilledForms(
    private val dir: File,
    private val shareDir: File,
    private val box: SecretBox,
) {
    private fun sealedFile(id: String): File {
        require(ID.matches(id)) { "Bad id" }
        return File(dir, "$id.pdf.sealed")
    }

    fun save(id: String, pdf: ByteArray) {
        val file = sealedFile(id)
        writeAtomically(file, box.seal(pdf, file.name.toByteArray()))
    }

    fun exists(id: String): Boolean = sealedFile(id).exists()

    fun delete(id: String) {
        sealedFile(id).delete()
    }

    /** Opens the sealed PDF. Throws if it is missing or cannot be opened. */
    fun read(id: String): ByteArray {
        val file = sealedFile(id)
        return box.open(file.readBytes(), file.name.toByteArray())
    }

    /** Writes a plain copy for sharing or printing and returns it. */
    fun exportForSharing(id: String, fileName: String): File {
        shareDir.mkdirs()
        val safeName = fileName.replace(Regex("[^A-Za-z0-9 ._-]"), "_").ifBlank { "claim-form" }
        val out = File(shareDir, if (safeName.endsWith(".pdf")) safeName else "$safeName.pdf")
        writeAtomically(out, read(id))
        return out
    }

    fun clearShared() {
        shareDir.listFiles()?.forEach { it.delete() }
    }

    private companion object {
        val ID = Regex("^[A-Za-z0-9-]{1,64}$")
    }
}
