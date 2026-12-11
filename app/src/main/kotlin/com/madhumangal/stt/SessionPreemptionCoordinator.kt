/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.stt

import dev.madhu.contract.IMadhuVoiceCallback
import dev.madhu.contract.VoiceEngineContract

data class ActiveVoiceSession(
    val sessionId: String,
    val callerPackage: String,
    val languageTag: String,
    val callback: IMadhuVoiceCallback?,
    val startedAtMs: Long,
)

data class PreemptionEvent(
    val preemptedSessionId: String,
    val preemptedByPackage: String,
)

/**
 * Coordinates single-active voice session ownership and deterministic preemption
 * when a foreground caller opens a new IMadhuVoiceService session.
 */
class SessionPreemptionCoordinator(
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    private var current: ActiveVoiceSession? = null
    private val _history = mutableListOf<PreemptionEvent>()

    @Synchronized
    fun startOrPreempt(
        sessionId: String,
        callerPackage: String,
        languageTag: String,
        callback: IMadhuVoiceCallback?,
    ): PreemptionEvent? {
        val previous = current
        var event: PreemptionEvent? = null
        if (previous != null && previous.sessionId != sessionId) {
            event = PreemptionEvent(
                preemptedSessionId = previous.sessionId,
                preemptedByPackage = callerPackage,
            )
            _history.add(event)
            runCatching {
                previous.callback?.onSessionPreempted(previous.sessionId, callerPackage)
            }
            runCatching {
                previous.callback?.onError(
                    previous.sessionId,
                    VoiceEngineContract.ERROR_SESSION_PREEMPTED,
                    "${VoiceEngineContract.CALLBACK_SESSION_PREEMPTED}: preempted by $callerPackage",
                )
            }
        }
        current = ActiveVoiceSession(
            sessionId = sessionId,
            callerPackage = callerPackage,
            languageTag = languageTag,
            callback = callback,
            startedAtMs = clockMs(),
        )
        return event
    }

    @Synchronized
    fun releaseSession(sessionId: String): Boolean {
        val active = current ?: return false
        if (active.sessionId != sessionId) return false
        current = null
        return true
    }

    @Synchronized
    fun activeSession(): ActiveVoiceSession? = current

    @Synchronized
    fun preemptionHistory(): List<PreemptionEvent> = _history.toList()
}
