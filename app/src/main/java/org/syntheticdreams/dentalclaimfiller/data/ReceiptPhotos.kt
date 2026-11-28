package org.syntheticdreams.dentalclaimfiller.data

import java.io.File

/**
 * Receipt photos (already prepared: upright and downscaled), sealed with the Keystore key.
 * A photo is kept only until the claim's PDF is made, then deleted.
 */
class ReceiptPhotos(private val dir: File, private val box: SecretBox) {
    private fun sealedFile(id: String): File {
        require(ID.matches(id)) { "Bad id" }
        return File(dir, "$id.jpg.sealed")
    }

    fun save(id: String, jpeg: ByteArray) {
        val file = sealedFile(id)
        writeAtomically(file, box.seal(jpeg, file.name.toByteArray()))
    }

    fun exists(id: String): Boolean = sealedFile(id).exists()

    /** The JPEG bytes, or null when there is no photo or it cannot be opened. */
    fun read(id: String): ByteArray? {
        val file = sealedFile(id)
        if (!file.exists()) return null
        return try {
            box.open(file.readBytes(), file.name.toByteArray())
        } catch (e: Exception) {
            null
        }
    }

    fun delete(id: String) {
        sealedFile(id).delete()
    }

    /** Deletes photos that no claim refers to and that are older than [olderThanMillis]. */
    fun deleteOrphans(keep: Set<String>, olderThanMillis: Long) {
        dir.listFiles()?.forEach { file ->
            val id = file.name.removeSuffix(".jpg.sealed")
            if (id !in keep && file.lastModified() < olderThanMillis) file.delete()
        }
    }

    private companion object {
        val ID = Regex("^[A-Za-z0-9-]{1,64}$")
    }
}
