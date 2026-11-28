package org.syntheticdreams.dentalclaimfiller.extract

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import org.syntheticdreams.dentalclaimfiller.ai.AiFailure
import org.syntheticdreams.dentalclaimfiller.ai.AiResult
import org.syntheticdreams.dentalclaimfiller.ai.AnsweredBy
import org.syntheticdreams.dentalclaimfiller.ai.ClaimAi
import org.syntheticdreams.dentalclaimfiller.data.EncryptedStore
import org.syntheticdreams.dentalclaimfiller.data.StoreRead

@Serializable
data class Explanation(val text: String, val answeredBy: AnsweredBy)

@Serializable
data class ExplanationCache(val items: Map<String, Explanation> = emptyMap())

/**
 * Plain-language explanations of procedure lines (PREFER_ON_DEVICE). Only the code and the
 * description from the receipt are used, and they leave the phone only if the phone cannot
 * answer. Requests run one at a time so the on-device quota is not hit in a burst. Answers
 * are kept in a sealed file so a line is explained once.
 */
class Explainer(
    private val ai: ClaimAi,
    private val store: EncryptedStore<ExplanationCache>,
    private val simulateNoModel: () -> Boolean,
    scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val mutex = Mutex()
    private val _state = MutableStateFlow<Map<String, Explanation>>(emptyMap())
    val state: StateFlow<Map<String, Explanation>> = _state.asStateFlow()

    private val queue = Channel<Pair<String, String>>(Channel.UNLIMITED)
    private val asked = mutableSetOf<String>()

    init {
        scope.launch {
            mutex.withLock {
                val read = withContext(io) { store.read() }
                if (read is StoreRead.Found) _state.value = read.value.items
            }
            for ((code, description) in queue) explain(code, description)
        }
    }

    /** The explanation for this line in [known] (a value of [state]), if any. */
    fun find(known: Map<String, Explanation>, code: String, description: String): Explanation? =
        keyOf(code, description)?.let { known[it] }

    /** Asks for an explanation unless there is one, or one was asked for already in this run. */
    fun request(code: String, description: String) {
        val key = keyOf(code, description) ?: return
        synchronized(asked) {
            if (key in _state.value || key in asked) return
            asked += key
        }
        queue.trySend(code to description)
    }

    private suspend fun explain(code: String, description: String) {
        val key = keyOf(code, description) ?: return
        if (key in _state.value) return
        when (val result = ai.explainProcedure(ReceiptParser.normalizeCode(code) ?: return, description.trim(), simulateNoModel())) {
            is AiResult.Success -> {
                val text = result.value.lineSequence().first().trim().take(MAX_CHARS)
                save(key, Explanation(text, result.answeredBy))
            }
            is AiResult.Failure -> {
                // Leaving the screen stops on-device inference; ask again next time the line is shown.
                if (result.failure.kind == AiFailure.Kind.BackgroundBlocked || result.failure.kind == AiFailure.Kind.Offline) {
                    synchronized(asked) { asked -= key }
                }
            }
        }
    }

    private suspend fun save(key: String, explanation: Explanation) {
        mutex.withLock {
            val next = (_state.value + (key to explanation)).entries.toList().takeLast(MAX_ENTRIES).associate { it.toPair() }
            // Written before it is shown, so a later read of the file never misses a shown answer.
            runCatching { withContext(io) { store.write(ExplanationCache(next)) } }
            _state.value = next
        }
    }

    /**
     * Same code and description give the same key. With the demo switch on, answers are kept
     * apart, so the cloud path is shown rather than an answer the phone gave earlier.
     */
    private fun keyOf(code: String, description: String): String? {
        val normalized = ReceiptParser.normalizeCode(code) ?: return null
        val text = description.trim().lowercase().replace(Regex("\\s+"), " ")
        if (text.isEmpty()) return null
        return buildString {
            append(normalized).append('|').append(text)
            if (simulateNoModel()) append("|cloud")
        }
    }

    private companion object {
        const val MAX_ENTRIES = 200
        const val MAX_CHARS = 200
    }
}
