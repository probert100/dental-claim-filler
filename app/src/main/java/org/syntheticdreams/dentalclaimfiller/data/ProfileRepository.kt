package org.syntheticdreams.dentalclaimfiller.data

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed interface ProfileState {
    data object Loading : ProfileState

    /** [wasReset] is true when a saved file existed but could not be opened, so we started empty. */
    data class Ready(val profile: Profile, val wasReset: Boolean = false) : ProfileState
}

/** The subscriber, family members and saved dentists, kept in one encrypted file. */
class ProfileRepository(
    private val store: EncryptedStore<Profile>,
    scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val mutex = Mutex()
    private val _state = MutableStateFlow<ProfileState>(ProfileState.Loading)
    val state: StateFlow<ProfileState> = _state.asStateFlow()

    init {
        scope.launch { mutex.withLock { load() } }
    }

    /** Applies [change] to the saved profile and writes it. Throws if the write fails. */
    suspend fun update(change: (Profile) -> Profile) {
        mutex.withLock {
            val current = (_state.value as? ProfileState.Ready) ?: load()
            val next = change(current.profile)
            withContext(io) { store.write(next) }
            _state.value = ProfileState.Ready(next)
        }
    }

    private suspend fun load(): ProfileState.Ready {
        (_state.value as? ProfileState.Ready)?.let { return it }
        val ready = when (val read = withContext(io) { store.read() }) {
            is StoreRead.Found -> ProfileState.Ready(read.value)
            StoreRead.Missing -> ProfileState.Ready(Profile())
            StoreRead.Unreadable -> ProfileState.Ready(Profile(), wasReset = true)
        }
        _state.value = ready
        return ready
    }
}
