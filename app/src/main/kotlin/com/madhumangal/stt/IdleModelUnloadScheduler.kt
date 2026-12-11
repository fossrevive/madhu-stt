/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.stt

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Unloads offline STT and speaker diarization weights from RAM after an idle
 * period once all voice sessions complete.
 */
class IdleModelUnloadScheduler(
    private val scope: CoroutineScope,
    private val idleTimeoutMs: Long = DEFAULT_IDLE_UNLOAD_MS,
    private val onUnload: () -> Unit,
) {
    private var unloadJob: Job? = null
    private val _isLoaded = MutableStateFlow(false)
    val isLoaded: StateFlow<Boolean> = _isLoaded.asStateFlow()

    @Synchronized
    fun markModelLoaded() {
        unloadJob?.cancel()
        unloadJob = null
        _isLoaded.value = true
    }

    @Synchronized
    fun scheduleIdleUnload() {
        unloadJob?.cancel()
        unloadJob = scope.launch {
            delay(idleTimeoutMs)
            unloadNow()
        }
    }

    @Synchronized
    fun cancelPendingUnload() {
        unloadJob?.cancel()
        unloadJob = null
    }

    @Synchronized
    fun unloadNow() {
        unloadJob?.cancel()
        unloadJob = null
        if (_isLoaded.value) {
            _isLoaded.value = false
            onUnload()
        }
    }

    companion object {
        const val DEFAULT_IDLE_UNLOAD_MS = 60_000L
    }
}
