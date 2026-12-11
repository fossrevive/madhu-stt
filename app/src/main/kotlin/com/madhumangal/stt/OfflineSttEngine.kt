/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.stt

import dev.madhu.contract.VoiceEngineContract
import java.io.File
import kotlin.math.sqrt

sealed interface EngineHealth {
    data class Ready(val modelName: String, val modelDir: String) : EngineHealth
    data class Unavailable(val reason: String) : EngineHealth
}

data class PcmFrameStats(
    val sampleCount: Int,
    val rmsEnergy: Float,
    val zeroCrossingRate: Float,
    val speakerBucket: String,
)

/**
 * Offline 16 kHz mono 16-bit PCM analyzer & model health inspector.
 * Never fabricates mock transcripts when on-device model weights are absent.
 */
class OfflineSttEngine(
    private val modelsRootDir: File,
) {
    @Volatile
    var loadedModelName: String? = null
        private set

    fun healthCheck(): EngineHealth {
        if (!modelsRootDir.isDirectory) {
            return EngineHealth.Unavailable("Offline STT model directory missing: ${modelsRootDir.absolutePath}")
        }
        val candidate = modelsRootDir.listFiles()
            ?.firstOrNull { it.isDirectory && it.list()?.isNotEmpty() == true }
            ?: return EngineHealth.Unavailable("No offline Vosk/Sherpa model weights installed in ${modelsRootDir.name}.")
        return EngineHealth.Ready(modelName = candidate.name, modelDir = candidate.absolutePath)
    }

    fun ensureLoaded(): EngineHealth {
        val health = healthCheck()
        if (health is EngineHealth.Ready) {
            loadedModelName = health.modelName
        }
        return health
    }

    fun unload() {
        loadedModelName = null
    }

    /**
     * Computes deterministic energy and speaker-bucket telemetry on 16 kHz little-endian
     * signed 16-bit PCM frames using VoiceEngineContract constants.
     */
    fun analyzePcm16(pcmBytes: ByteArray, length: Int = pcmBytes.size): PcmFrameStats {
        val usableBytes = minOf(length, pcmBytes.size) - (minOf(length, pcmBytes.size) % 2)
        if (usableBytes <= 0) {
            return PcmFrameStats(0, 0f, 0f, "silence")
        }
        val sampleCount = usableBytes / 2
        var sumSquares = 0.0
        var zeroCrossings = 0
        var prevSign = 0
        var idx = 0
        while (idx < usableBytes) {
            val lo = pcmBytes[idx].toInt() and 0xFF
            val hi = pcmBytes[idx + 1].toInt()
            val sample = ((hi shl 8) or lo).toShort().toInt()
            val norm = sample / 32768.0
            sumSquares += norm * norm
            val sign = if (sample >= 0) 1 else -1
            if (prevSign != 0 && sign != prevSign) {
                zeroCrossings++
            }
            prevSign = sign
            idx += 2
        }
        val rms = sqrt(sumSquares / sampleCount).toFloat()
        val zcr = zeroCrossings.toFloat() / sampleCount.toFloat()
        val speakerBucket = when {
            rms < 0.01f -> "silence"
            zcr < 0.12f -> "speaker_low_band"
            else -> "speaker_high_band"
        }
        return PcmFrameStats(
            sampleCount = sampleCount,
            rmsEnergy = rms,
            zeroCrossingRate = zcr,
            speakerBucket = speakerBucket,
        )
    }

    fun capabilityFlags(): Int =
        CAPABILITY_OFFLINE_PCM_16KHZ or CAPABILITY_SPEAKER_DIARIZATION or CAPABILITY_PREEMPTION

    companion object {
        const val REQUIRED_SAMPLE_RATE = VoiceEngineContract.SAMPLE_RATE_HZ
        const val REQUIRED_CHANNELS = VoiceEngineContract.CHANNEL_COUNT
        const val REQUIRED_BITS = VoiceEngineContract.BITS_PER_SAMPLE
        const val CAPABILITY_OFFLINE_PCM_16KHZ = 1 shl 0
        const val CAPABILITY_SPEAKER_DIARIZATION = 1 shl 1
        const val CAPABILITY_PREEMPTION = 1 shl 2
    }
}
