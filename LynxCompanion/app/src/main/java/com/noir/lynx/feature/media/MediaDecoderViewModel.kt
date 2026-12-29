package com.noir.lynx.feature.media

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.noir.lynx.feature.media.data.MediaDecoderRepository
import com.noir.lynx.feature.media.data.MediaDecoderStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MediaDecoderState(
    val status: MediaDecoderStatus = MediaDecoderStatus(),
    val selectedMode: String = "system",
    val applyOnBoot: Boolean = false,
    val busy: Boolean = false,
    val applied: Boolean = false,
    val error: String? = null
)

class MediaDecoderViewModel : ViewModel() {
    private val mutable = MutableStateFlow(MediaDecoderState())
    val state = mutable.asStateFlow()
    private var lastLoadedAtMs: Long = 0L

    init { refresh(force = true) }

    fun select(mode: String) {
        if (mutable.value.busy || mode !in mutable.value.status.supportedModes) return
        mutable.update {
            it.copy(
                selectedMode = mode,
                applyOnBoot = if (mode == "system") false else it.applyOnBoot,
                applied = false,
                error = null
            )
        }
    }

    fun setBoot(enabled: Boolean) {
        if (mutable.value.busy || mutable.value.selectedMode == "system") return
        mutable.update { it.copy(applyOnBoot = enabled, applied = false) }
    }

    fun refresh(force: Boolean = true) {
        if (mutable.value.busy) return
        if (!force && lastLoadedAtMs > 0L && (System.currentTimeMillis() - lastLoadedAtMs) < 3000L) return
        mutable.update { it.copy(busy = true) }
        viewModelScope.launch {
            runCatching { MediaDecoderRepository.read() }.onSuccess { status ->
                lastLoadedAtMs = System.currentTimeMillis()
                mutable.update {
                    it.copy(
                        status = status,
                        selectedMode = status.configuredMode,
                        applyOnBoot = if (status.configuredMode == "system") false else status.applyOnBoot,
                        busy = false,
                        error = null
                    )
                }
            }.onFailure {
                mutable.update { it.copy(busy = false, error = "status_unavailable") }
            }
        }
    }

    fun apply(context: Context? = null) {
        val selected = mutable.value
        if (selected.busy || !selected.status.available) return
        val effectiveBoot = selected.applyOnBoot && selected.selectedMode != "system"
        mutable.update { it.copy(busy = true, applied = false, error = null) }
        viewModelScope.launch {
            if (context != null) {
                runCatching { MediaDecoderRepository.backupOriginalCcodecIfNeeded(context) }
            }
            val result = runCatching {
                MediaDecoderRepository.apply(selected.selectedMode, effectiveBoot).getOrThrow()
            }
            val status = runCatching { MediaDecoderRepository.read() }.getOrDefault(selected.status)
            mutable.update {
                it.copy(
                    status = status,
                    applyOnBoot = if (status.configuredMode == "system") false else status.applyOnBoot,
                    busy = false,
                    applied = result.isSuccess,
                    error = result.exceptionOrNull()?.message ?: if (result.isFailure) "apply_failed" else null
                )
            }
        }
    }
}
