package org.syntheticdreams.dentalclaimfiller.data

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Writes to a synced temporary file, then moves it over [file], so readers see old or new, never half. */
fun writeAtomically(file: File, bytes: ByteArray) {
    file.parentFile?.mkdirs()
    val temp = File(file.parentFile, "${file.name}.tmp")
    FileOutputStream(temp).use { out ->
        out.write(bytes)
        out.fd.sync()
    }
    Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
}

/** What a read found. Values are never logged. */
sealed interface StoreRead<out T> {
    data object Missing : StoreRead<Nothing>
    data class Found<T>(val value: T) : StoreRead<T>

    /** The file exists but could not be opened: the key is gone or the file was changed. */
    data object Unreadable : StoreRead<Nothing>
}

/**
 * One value kept as an encrypted JSON file. Writes go to a temporary file that is synced
 * and then moved over the old one, so a crash leaves either the old or the new version.
 * Not thread safe on its own; callers serialize access (see [ProfileRepository]).
 */
class EncryptedStore<T>(
    private val file: File,
    private val serializer: KSerializer<T>,
    private val box: SecretBox,
) {
    private val associatedData = file.name.toByteArray()

    fun read(): StoreRead<T> {
        if (!file.exists()) return StoreRead.Missing
        return try {
            val plain = box.open(file.readBytes(), associatedData)
            StoreRead.Found(json.decodeFromString(serializer, plain.decodeToString()))
        } catch (e: Exception) {
            // GeneralSecurityException, a Keystore error, or JSON we cannot parse.
            StoreRead.Unreadable
        }
    }

    fun write(value: T) {
        writeAtomically(file, box.seal(json.encodeToString(serializer, value).encodeToByteArray(), associatedData))
    }

    companion object {
        val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    }
}
