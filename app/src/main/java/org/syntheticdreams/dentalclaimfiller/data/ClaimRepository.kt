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

sealed interface ClaimsState {
    data object Loading : ClaimsState

    /** Newest first. [wasReset] as in [ProfileState.Ready]. */
    data class Ready(val claims: List<Claim>, val wasReset: Boolean = false) : ClaimsState {
        fun find(id: String): Claim? = claims.firstOrNull { it.id == id }
    }
}

/** All claims in one sealed file, the same way as the profile. */
class ClaimRepository(
    private val store: EncryptedStore<ClaimList>,
    scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val mutex = Mutex()
    private val _state = MutableStateFlow<ClaimsState>(ClaimsState.Loading)
    val state: StateFlow<ClaimsState> = _state.asStateFlow()

    init {
        scope.launch { mutex.withLock { load() } }
    }

    suspend fun upsert(claim: Claim) = change { list ->
        if (list.any { it.id == claim.id }) list.map { if (it.id == claim.id) claim else it } else listOf(claim) + list
    }

    suspend fun delete(id: String) = change { list -> list.filterNot { it.id == id } }

    private suspend fun change(edit: (List<Claim>) -> List<Claim>) {
        mutex.withLock {
            val current = (_state.value as? ClaimsState.Ready) ?: load()
            val next = edit(current.claims).sortedByDescending { it.createdAtMillis }
            withContext(io) { store.write(ClaimList(next)) }
            _state.value = ClaimsState.Ready(next)
        }
    }

    private suspend fun load(): ClaimsState.Ready {
        (_state.value as? ClaimsState.Ready)?.let { return it }
        val ready = when (val read = withContext(io) { store.read() }) {
            is StoreRead.Found -> ClaimsState.Ready(read.value.items.sortedByDescending { it.createdAtMillis })
            StoreRead.Missing -> ClaimsState.Ready(emptyList())
            StoreRead.Unreadable -> ClaimsState.Ready(emptyList(), wasReset = true)
        }
        _state.value = ready
        return ready
    }
}
