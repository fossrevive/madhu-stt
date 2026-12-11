/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.stt

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.madhu.contract.VoiceEngineContract
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = Color(0xFF07090E),
                    surface = Color(0xFF0F141C),
                    primary = Color(0xFF10B981),
                )
            ) {
                MadhuSttStatusScreen()
            }
        }
    }
}

@Composable
private fun MadhuSttStatusScreen() {
    val context = LocalContext.current
    val engine = OfflineSttEngine(File(context.filesDir, "stt-models"))
    val health = engine.healthCheck()

    Scaffold(containerColor = Color(0xFF07090E)) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Madhu STT Daemon v${BuildConfig.VERSION_NAME}",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFFF8FAFC),
            )
            Text(
                "Standalone offline RecognitionService + IMadhuVoiceService (zero INTERNET)",
                fontSize = 12.sp,
                color = Color(0xFF94A3B8),
            )
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFF0F141C),
                border = BorderStroke(1.dp, Color(0xFF222F3E)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Engine Health", fontWeight = FontWeight.Bold, color = Color(0xFFF8FAFC))
                    Text(
                        when (health) {
                            is EngineHealth.Ready -> "Ready: ${health.modelName}"
                            is EngineHealth.Unavailable -> "Unavailable: ${health.reason}"
                        },
                        fontSize = 12.sp,
                        color = if (health is EngineHealth.Ready) Color(0xFF10B981) else Color(0xFFF59E0B),
                    )
                    Text(
                        "Pipe Spec: ${VoiceEngineContract.SAMPLE_RATE_HZ} Hz mono ${VoiceEngineContract.BITS_PER_SAMPLE}-bit PCM • " +
                            "${VoiceEngineContract.RING_BUFFER_DURATION_SECONDS}s / ${VoiceEngineContract.RING_BUFFER_CAPACITY_BYTES / 1024} KB ring buffer",
                        fontSize = 11.sp,
                        color = Color(0xFF94A3B8),
                    )
                    Text(
                        "Idle Unload: ${IdleModelUnloadScheduler.DEFAULT_IDLE_UNLOAD_MS / 1000}s • Session Preemption: Active",
                        fontSize = 11.sp,
                        color = Color(0xFF94A3B8),
                    )
                }
            }
            SuggestionsBoxSection()
        }
    }
}
