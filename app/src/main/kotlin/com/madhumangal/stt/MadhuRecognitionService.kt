/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.stt

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import java.io.File

/**
 * Standard Android RecognitionService backed by the local offline STT health registry.
 * Returns structured ERROR_RECOGNIZER_BUSY / ERROR_SERVER when no model weights are installed.
 */
class MadhuRecognitionService : RecognitionService() {

    private lateinit var engine: OfflineSttEngine

    override fun onCreate() {
        super.onCreate()
        engine = OfflineSttEngine(File(filesDir, "stt-models"))
    }

    override fun onStartListening(recognizerIntent: Intent?, listener: Callback?) {
        if (listener == null) return
        val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (!hasMic) {
            runCatching { listener.error(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) }
            return
        }
        when (engine.ensureLoaded()) {
            is EngineHealth.Unavailable -> {
                runCatching { listener.error(SpeechRecognizer.ERROR_SERVER) }
            }
            is EngineHealth.Ready -> {
                runCatching {
                    listener.readyForSpeech(Bundle())
                    listener.beginningOfSpeech()
                }
            }
        }
    }

    override fun onStopListening(listener: Callback?) {
        runCatching { listener?.endOfSpeech() }
        runCatching { listener?.error(SpeechRecognizer.ERROR_NO_MATCH) }
    }

    override fun onCancel(listener: Callback?) {
        engine.unload()
    }
}
