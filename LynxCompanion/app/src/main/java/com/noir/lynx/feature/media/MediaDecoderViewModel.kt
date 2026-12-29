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
    val isLoading: Boolean = false,
    val isApplying: Boolean = false,
    val isRefreshing: Boolean = false,
    val applied: Boolean = false,
    val readError: String? = null,
    val applyError: String? = null,
    val unavailableReason: String? = null
) {
    val busy: Boolean get() = isLoading || isApplying || isRefreshing
    val error: String? get() = applyError ?: readError
}

class MediaDecoderViewModel : ViewModel() {
    private val mutable = MutableStateFlow(MediaDecoderState())
    val state = mutable.asStateFlow()
    private var lastLoadedAtMs: Long = 0L
    private var hasLoadedOnce: Boolean = false

    init { refresh(force = true) }

    fun select(mode: String) {
        if (mutable.value.busy || mode !in mutable.value.status.supportedModes) return
        mutable.update {
            it.copy(
                selectedMode = mode,
                applyOnBoot = if (mode == "system") false else it.applyOnBoot,
                applied = false,
                applyError = null
            )
        }
    }

    fun setBoot(enabled: Boolean) {
        if (mutable.value.busy || mutable.value.selectedMode == "system") return
        mutable.update { it.copy(applyOnBoot = enabled, applied = false, applyError = null) }
    }

    fun consumeApplied() {
        mutable.update { if (it.applied) it.copy(applied = false) else it }
    }

    fun refresh(force: Boolean = true) {
        if (mutable.value.busy) return
        if (!force && hasLoadedOnce && (System.currentTimeMillis() - lastLoadedAtMs) < 3000L) return
        val firstLoad = !hasLoadedOnce
        mutable.update {
            it.copy(
                isLoading = firstLoad,
                isRefreshing = !firstLoad,
                readError = null
            )
        }
        viewModelScope.launch {
            runCatching { MediaDecoderRepository.read() }.onSuccess { status ->
                hasLoadedOnce = true
                lastLoadedAtMs = System.currentTimeMillis()
                val unavailable = if (!status.available) {
                    status.unavailableReason?.takeIf { it.isNotBlank() } ?: "native_unavailable"
                } else {
                    null
                }
                mutable.update {
                    it.copy(
                        status = status,
                        selectedMode = status.configuredMode,
                        applyOnBoot = if (status.configuredMode == "system") false else status.applyOnBoot,
                        isLoading = false,
                        isRefreshing = false,
                        readError = unavailable,
                        unavailableReason = unavailable
                    )
                }
            }.onFailure {
                hasLoadedOnce = true
                mutable.update {
                    it.copy(
                        isLoading = false,
                        isRefreshing = false,
                        readError = "status_unavailable",
                        unavailableReason = "status_unavailable"
                    )
                }
            }
        }
    }

    fun apply(context: Context? = null) {
        val selected = mutable.value
        if (selected.busy || !selected.status.available) return
        val effectiveBoot = selected.applyOnBoot && selected.selectedMode != "system"
        mutable.update { it.copy(isApplying = true, applied = false, applyError = null) }
        viewModelScope.launch {
            if (context != null) {
                runCatching { MediaDecoderRepository.backupOriginalCcodecIfNeeded(context) }
            }
            val result = runCatching {
                MediaDecoderRepository.apply(selected.selectedMode, effectiveBoot).getOrThrow()
            }
            val status = runCatching { MediaDecoderRepository.read() }.getOrDefault(selected.status)
            val errKey = if (result.isFailure) {
                result.exceptionOrNull()?.message?.trim()?.takeIf { it.isNotEmpty() } ?: "apply_failed"
            } else {
                null
            }
            val unavailable = if (!status.available) {
                status.unavailableReason?.takeIf { it.isNotBlank() } ?: "native_unavailable"
            } else {
                null
            }
            mutable.update {
                it.copy(
                    status = status,
                    applyOnBoot = if (status.configuredMode == "system") false else status.applyOnBoot,
                    isApplying = false,
                    applied = result.isSuccess,
                    applyError = errKey,
                    readError = unavailable,
                    unavailableReason = unavailable
                )
            }
        }
    }
}
