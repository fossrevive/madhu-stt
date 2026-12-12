/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.stt

import dev.madhu.contract.CallerAuthSpec
import dev.madhu.contract.EcosystemPackages
import dev.madhu.contract.IMadhuVoiceCallback
import dev.madhu.contract.VoiceEngineContract

enum class ModelLifecycleState {
    UNLOADED,
    ACTIVE,
    IDLE_PENDING_UNLOAD,
}

enum class TeardownReason {
    STOPPED,
    CANCELLED,
    PREEMPTED,
    CALLER_DISCONNECTED,
}

data class SessionStartOutcome(
    val session: ActiveVoiceSession,
    val preempted: PreemptionEvent?,
    val lifecycleState: ModelLifecycleState,
)

/**
 * Enforces single-active-session preemption across canonical (io.github.fossrevive.*)
 * and legacy (com.madhumangal.*) callers, clean caller disconnect teardown,
 * and a deterministic idle model-unload state machine.
 */
class VoiceSessionArbiter(
    private val idleUnloadScheduler: IdleModelUnloadScheduler? = null,
    private val idleTimeoutMs: Long = IdleModelUnloadScheduler.DEFAULT_IDLE_UNLOAD_MS,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val onTeardownSession: (ActiveVoiceSession, TeardownReason) -> Unit = { _, _ -> },
    private val onUnloadModel: () -> Unit = {},
) {
    private var current: ActiveVoiceSession? = null
    private var state: ModelLifecycleState = ModelLifecycleState.UNLOADED
    private var idleScheduledAtMs: Long? = null
    private val history = mutableListOf<PreemptionEvent>()

    @Synchronized
    fun acquireSession(
        sessionId: String,
        callerPackage: String,
        languageTag: String,
        callback: IMadhuVoiceCallback?,
    ): SessionStartOutcome {
        val previous = current
        var preemptionEvent: PreemptionEvent? = null
        if (previous != null && previous.sessionId != sessionId) {
            preemptionEvent = PreemptionEvent(
                preemptedSessionId = previous.sessionId,
                preemptedByPackage = callerPackage,
            )
            history.add(preemptionEvent)
            notifyPreempted(previous, callerPackage)
            onTeardownSession(previous, TeardownReason.PREEMPTED)
        }

        idleUnloadScheduler?.cancelPendingUnload()
        idleUnloadScheduler?.markModelLoaded()
        idleScheduledAtMs = null
        state = ModelLifecycleState.ACTIVE

        val session = ActiveVoiceSession(
            sessionId = sessionId,
            callerPackage = callerPackage,
            languageTag = languageTag.ifBlank { "en-US" },
            callback = callback,
            startedAtMs = clockMs(),
        )
        current = session
        return SessionStartOutcome(
            session = session,
            preempted = preemptionEvent,
            lifecycleState = state,
        )
    }

    @Synchronized
    fun stopSession(sessionId: String): Boolean = teardown(sessionId, TeardownReason.STOPPED)

    @Synchronized
    fun cancelSession(sessionId: String): Boolean = teardown(sessionId, TeardownReason.CANCELLED)

    @Synchronized
    fun onCallerDisconnected(sessionId: String): Boolean =
        teardown(sessionId, TeardownReason.CALLER_DISCONNECTED)

    @Synchronized
    fun teardown(sessionId: String, reason: TeardownReason): Boolean {
        val active = current ?: return false
        if (active.sessionId != sessionId) return false
        current = null
        onTeardownSession(active, reason)
        if (state == ModelLifecycleState.ACTIVE) {
            state = ModelLifecycleState.IDLE_PENDING_UNLOAD
            idleScheduledAtMs = clockMs()
            idleUnloadScheduler?.scheduleIdleUnload()
        }
        return true
    }

    @Synchronized
    fun tickIdleTimer(nowMs: Long = clockMs()): Boolean {
        if (state != ModelLifecycleState.IDLE_PENDING_UNLOAD || current != null) return false
        val scheduledAt = idleScheduledAtMs ?: return false
        if (nowMs - scheduledAt < idleTimeoutMs) return false
        state = ModelLifecycleState.UNLOADED
        idleScheduledAtMs = null
        if (idleUnloadScheduler != null) {
            idleUnloadScheduler.unloadNow()
        } else {
            onUnloadModel()
        }
        return true
    }

    @Synchronized
    fun markUnloaded() {
        if (current == null) {
            state = ModelLifecycleState.UNLOADED
            idleScheduledAtMs = null
        }
    }

    @Synchronized
    fun activeSession(): ActiveVoiceSession? = current

    @Synchronized
    fun lifecycleState(): ModelLifecycleState = state

    @Synchronized
    fun preemptionHistory(): List<PreemptionEvent> = history.toList()

    private fun notifyPreempted(previous: ActiveVoiceSession, preemptedBy: String) {
        runCatching {
            previous.callback?.onSessionPreempted(previous.sessionId, preemptedBy)
        }
        runCatching {
            previous.callback?.onError(
                previous.sessionId,
                VoiceEngineContract.ERROR_SESSION_PREEMPTED,
                "${VoiceEngineContract.CALLBACK_SESSION_PREEMPTED}: preempted by $preemptedBy",
            )
        }
    }

    companion object {
        val SUPPORTED_CALLER_PACKAGES: Set<String> = setOf(
            EcosystemPackages.MADHU_ASSISTANT,
            EcosystemPackages.LEGACY_MADHU_ASSISTANT,
            EcosystemPackages.MADHUMANGAL,
            EcosystemPackages.MADHUMANGAL_BETA,
            EcosystemPackages.LEGACY_MADHUMANGAL,
            EcosystemPackages.LEGACY_MADHUMANGAL_BETA,
            EcosystemPackages.MADHU_STT,
            EcosystemPackages.LEGACY_MADHU_STT,
        )

        fun buildCallerAllowlist(trustedCertSha256: Set<String>): Map<String, Set<String>> {
            val normalized = trustedCertSha256.map { CallerAuthSpec.normalizeSha256(it) }.toSet()
            return SUPPORTED_CALLER_PACKAGES.associateWith { normalized }
        }

        fun verifyCallerAllowlist(
            candidatePackages: List<String>,
            certDigestsByPackage: Map<String, Set<String>>,
            allowlist: Map<String, Set<String>>,
        ): CallerAuthSpec.CallerVerificationResult =
            CallerAuthSpec.verifyCallerCertificates(candidatePackages, certDigestsByPackage, allowlist)

        fun isKnownEcosystemCaller(packageName: String): Boolean {
            val canonical = EcosystemPackages.canonicalize(packageName)
            return canonical == EcosystemPackages.MADHU_ASSISTANT ||
                canonical == EcosystemPackages.MADHUMANGAL ||
                canonical == EcosystemPackages.MADHUMANGAL_BETA ||
                canonical == EcosystemPackages.MADHU_STT
        }
    }
}
