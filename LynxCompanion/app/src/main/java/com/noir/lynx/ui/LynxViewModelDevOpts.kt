package com.noir.lynx.ui

import androidx.lifecycle.viewModelScope
import com.noir.lynx.data.DevOptsState
import com.noir.lynx.data.LynxDevOptsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private fun LynxViewModel.applyDevOptsToUi(fresh: DevOptsState, successMsg: String? = null, errorMsg: String? = null) {
    _uiState.update { current ->
        current.copy(
            devOptsState = fresh,
            isDevOptsLoading = false,
            animationScale = fresh.animatorDurationScale,
            disableWindowBlurs = fresh.disableWindowBlurs,
            disablePhantomProcesses = fresh.disablePhantomProcs,
            successMessage = successMsg ?: current.successMessage,
            errorMessage = errorMsg ?: current.errorMessage
        )
    }
}

fun LynxViewModel.refreshDevOptsStatus() {
    _uiState.update { it.copy(isDevOptsLoading = true) }
    viewModelScope.launch(Dispatchers.IO) {
        val fresh = LynxDevOptsRepository.readStatus()
        applyDevOptsToUi(fresh)
    }
}

fun LynxViewModel.setDevOpt(key: String, value: String) {
    _uiState.update { it.copy(isDevOptsLoading = true) }
    viewModelScope.launch(Dispatchers.IO) {
        val (ok, msg) = LynxDevOptsRepository.setOption(key, value)
        val fresh = LynxDevOptsRepository.readStatus()
        applyDevOptsToUi(
            fresh = fresh,
            successMsg = if (ok) msg else null,
            errorMsg = if (!ok) msg else null
        )
    }
}

fun LynxViewModel.restoreDevOptsBaseline() {
    _uiState.update { it.copy(isDevOptsLoading = true) }
    viewModelScope.launch(Dispatchers.IO) {
        val (ok, msg) = LynxDevOptsRepository.restoreBaseline()
        val fresh = LynxDevOptsRepository.readStatus()
        applyDevOptsToUi(
            fresh = fresh,
            successMsg = if (ok) msg else null,
            errorMsg = if (!ok) msg else null
        )
    }
}
