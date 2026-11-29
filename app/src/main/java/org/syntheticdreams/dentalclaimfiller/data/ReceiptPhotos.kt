package org.syntheticdreams.dentalclaimfiller.data

import java.io.File

/**
 * Receipt photos (already prepared: upright and downscaled), sealed with the Keystore key.
 * A larger copy of the same photo may be kept next to it, for zooming in and for reading the
 * receipt in parts. Both are kept only until the claim's PDF is made, then deleted.
 */
class ReceiptPhotos(private val dir: File, private val box: SecretBox) {
    private fun sealedFile(id: String, full: Boolean = false): File {
        require(ID.matches(id)) { "Bad id" }
        return File(dir, if (full) "$id$FULL$SUFFIX" else "$id$SUFFIX")
    }

    fun save(id: String, jpeg: ByteArray) = write(sealedFile(id), jpeg)

    /** The larger copy. Save it only together with [save], so the two show the same picture. */
    fun saveFull(id: String, jpeg: ByteArray) = write(sealedFile(id, full = true), jpeg)

    private fun write(file: File, jpeg: ByteArray) {
        writeAtomically(file, box.seal(jpeg, file.name.toByteArray()))
    }

    fun exists(id: String): Boolean = sealedFile(id).exists()

    /** The JPEG bytes, or null when there is no photo or it cannot be opened. */
    fun read(id: String): ByteArray? = open(sealedFile(id))

    /** The larger copy, or null when the photo was small enough not to need one. */
    fun readFull(id: String): ByteArray? = open(sealedFile(id, full = true))

    private fun open(file: File): ByteArray? {
        if (!file.exists()) return null
        return try {
            box.open(file.readBytes(), file.name.toByteArray())
        } catch (e: Exception) {
            null
        }
    }

    fun delete(id: String) {
        sealedFile(id).delete()
        deleteFull(id)
    }

    fun deleteFull(id: String) {
        sealedFile(id, full = true).delete()
    }

    /** Deletes photos that no claim refers to and that are older than [olderThanMillis]. */
    fun deleteOrphans(keep: Set<String>, olderThanMillis: Long) {
        dir.listFiles()?.forEach { file ->
            val id = file.name.removeSuffix(SUFFIX).removeSuffix(FULL)
            if (id !in keep && file.lastModified() < olderThanMillis) file.delete()
        }
    }

    private companion object {
        val ID = Regex("^[A-Za-z0-9-]{1,64}$")
        const val SUFFIX = ".jpg.sealed"
        /** Ids have no dots, so this cannot collide with one. */
        const val FULL = ".full"
    }
}
