package org.syntheticdreams.dentalclaimfiller.ai

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** What the UI shows about the on-device model. */
data class OnDeviceModelState(
    val status: OnDeviceStatus? = null,
    val bytesToDownload: Long? = null,
    val bytesDownloaded: Long? = null,
    val downloadFailure: AiFailure? = null,
)

/**
 * Tracks the on-device model for the whole app. [refreshAndDownload] runs at startup:
 * the SDK never downloads the model by itself, so start early (HANDOFF section 5).
 */
class OnDeviceModel(private val ai: ClaimAi, private val scope: CoroutineScope) {
    private val _state = MutableStateFlow(OnDeviceModelState())
    val state: StateFlow<OnDeviceModelState> = _state.asStateFlow()
    private var download: Job? = null

    fun refreshAndDownload() {
        scope.launch {
            val status = runCatching { ai.onDeviceStatus() }.getOrDefault(OnDeviceStatus.Unavailable)
            _state.value = _state.value.copy(status = status)
            if (status == OnDeviceStatus.Downloadable || status == OnDeviceStatus.Downloading) startDownload()
        }
    }

    private fun startDownload() {
        if (download?.isActive == true) return
        download = scope.launch {
            _state.value = _state.value.copy(status = OnDeviceStatus.Downloading, downloadFailure = null)
            ai.downloadOnDeviceModel().collect { step ->
                _state.value = when (step) {
                    is ModelDownload.Started -> _state.value.copy(bytesToDownload = step.bytesToDownload)
                    is ModelDownload.InProgress -> _state.value.copy(bytesDownloaded = step.bytesDownloaded)
                    ModelDownload.Completed -> _state.value.copy(status = OnDeviceStatus.Available)
                    is ModelDownload.Failed -> _state.value.copy(
                        status = runCatching { ai.onDeviceStatus() }.getOrDefault(OnDeviceStatus.Unavailable),
                        downloadFailure = step.failure,
                    )
                }
            }
        }
    }
}
