/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.stt

import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.os.ParcelFileDescriptor
import dev.madhu.contract.IMadhuVoiceCallback
import dev.madhu.contract.IMadhuVoiceService
import dev.madhu.contract.VoiceEngineContract
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Exported AIDL voice service accepting foreground-caller 16 kHz mono 16-bit PCM pipes,
 * maintaining an 8s/256KB ring buffer alignment, session preemption, and idle model unload.
 */
class MadhuVoiceBinderService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var sttEngine: OfflineSttEngine
    private val preemption = SessionPreemptionCoordinator()
    private val ringBuffer = VoiceEngineContract.PcmRingBuffer(VoiceEngineContract.RING_BUFFER_CAPACITY_BYTES)
    private lateinit var unloadScheduler: IdleModelUnloadScheduler
    private var readerJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        sttEngine = OfflineSttEngine(File(filesDir, "stt-models"))
        unloadScheduler = IdleModelUnloadScheduler(serviceScope) {
            sttEngine.unload()
        }
    }

    private val binder = object : IMadhuVoiceService.Stub() {
        override fun getContractVersion(): Int = VoiceEngineContract.CONTRACT_VERSION

        override fun startSession(
            pcmReadPipe: ParcelFileDescriptor?,
            sessionId: String?,
            languageTag: String?,
            callback: IMadhuVoiceCallback?,
        ): String {
            val safeSessionId = sessionId?.takeIf { it.isNotBlank() } ?: "session-${System.currentTimeMillis()}"
            val callerCheck = CallerCertificateGate.verifyCallingUid(this@MadhuVoiceBinderService, emptyMap())
            val callerPkg = callerCheck.packageName ?: "unknown.caller"
            if (!callerCheck.authorized) {
                runCatching {
                    callback?.onError(safeSessionId, VoiceEngineContract.ERROR_ENGINE_UNAVAILABLE, callerCheck.reason)
                }
                return safeSessionId
            }
            if (pcmReadPipe == null) {
                runCatching {
                    callback?.onError(safeSessionId, VoiceEngineContract.ERROR_AUDIO_FORMAT_UNSUPPORTED, "Missing PCM read pipe")
                }
                return safeSessionId
            }

            readerJob?.cancel()
            preemption.startOrPreempt(
                sessionId = safeSessionId,
                callerPackage = callerPkg,
                languageTag = languageTag.orEmpty().ifBlank { "en-US" },
                callback = callback,
            )
            unloadScheduler.cancelPendingUnload()

            val health = sttEngine.ensureLoaded()
            if (health is EngineHealth.Unavailable) {
                runCatching { pcmReadPipe.close() }
                runCatching {
                    callback?.onError(safeSessionId, VoiceEngineContract.ERROR_ENGINE_UNAVAILABLE, health.reason)
                }
                unloadScheduler.scheduleIdleUnload()
                return safeSessionId
            }

            unloadScheduler.markModelLoaded()
            ringBuffer.clear()
            readerJob = serviceScope.launch {
                consumePcmPipe(safeSessionId, pcmReadPipe, callback)
            }
            return safeSessionId
        }

        override fun stopSession(sessionId: String?) {
            val id = sessionId ?: return
            readerJob?.cancel()
            preemption.releaseSession(id)
            unloadScheduler.scheduleIdleUnload()
        }

        override fun cancelSession(sessionId: String?) {
            val id = sessionId ?: return
            readerJob?.cancel()
            ringBuffer.clear()
            preemption.releaseSession(id)
            unloadScheduler.scheduleIdleUnload()
        }

        override fun getEngineCapabilities(): Int = sttEngine.capabilityFlags()
    }

    private fun consumePcmPipe(
        sessionId: String,
        pipeFd: ParcelFileDescriptor,
        callback: IMadhuVoiceCallback?,
    ) {
        val chunk = ByteArray(VoiceEngineContract.PIPE_READ_CHUNK_BYTES)
        runCatching {
            ParcelFileDescriptor.AutoCloseInputStream(pipeFd).use { input ->
                while (preemption.activeSession()?.sessionId == sessionId) {
                    val read = input.read(chunk)
                    if (read <= 0) break
                    ringBuffer.writeNonBlocking(chunk, 0, read)
                    sttEngine.analyzePcm16(chunk, read)
                }
            }
        }.onFailure { err ->
            runCatching {
                callback?.onError(sessionId, VoiceEngineContract.ERROR_EPIPE, err.message ?: "PCM pipe read error")
            }
        }
        preemption.releaseSession(sessionId)
        unloadScheduler.scheduleIdleUnload()
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onDestroy() {
        readerJob?.cancel()
        unloadScheduler.unloadNow()
        serviceScope.cancel()
        super.onDestroy()
    }
}
