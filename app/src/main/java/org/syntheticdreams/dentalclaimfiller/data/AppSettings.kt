package org.syntheticdreams.dentalclaimfiller.data

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

/** The switches on the Where your data goes screen. */
@Serializable
data class AppSettings(
    val deletePhotoAfterPdf: Boolean = true,
    /** Debug builds only: behave as a phone with no on-device model, to show the cloud path. */
    val simulateNoOnDeviceModel: Boolean = false,
)

/** Kept in its own sealed file. Until it is read, the defaults apply. */
class SettingsRepository(
    private val store: EncryptedStore<AppSettings>,
    scope: CoroutineScope,
    /** False in release builds, so the demo switch can never be on there. */
    private val allowSimulation: Boolean,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val mutex = Mutex()
    private val _state = MutableStateFlow(AppSettings())
    val state: StateFlow<AppSettings> = _state.asStateFlow()

    /** True once the saved file has been read (or found missing). */
    private val loaded = MutableStateFlow(false)

    init {
        scope.launch {
            mutex.withLock {
                val read = withContext(io) { store.read() }
                if (read is StoreRead.Found) _state.value = clean(read.value)
                loaded.value = true
            }
        }
    }

    /** The settings, after waiting for the saved file to be read. */
    suspend fun current(): AppSettings {
        loaded.first { it }
        return _state.value
    }

    val simulatingNoModel: Boolean get() = _state.value.simulateNoOnDeviceModel

    suspend fun update(change: (AppSettings) -> AppSettings) {
        mutex.withLock {
            val next = clean(change(_state.value))
            withContext(io) { store.write(next) }
            _state.value = next
        }
    }

    private fun clean(settings: AppSettings) =
        if (allowSimulation) settings else settings.copy(simulateNoOnDeviceModel = false)
}
