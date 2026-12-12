/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.stt

import dev.madhu.contract.EcosystemPackages
import dev.madhu.contract.VoiceEngineContract
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SessionPreemptionAndUnloadTest {

    @Test
    fun `preempts active session when newer caller begins`() {
        val coordinator = SessionPreemptionCoordinator(clockMs = { 1000L })
        val firstEvent = coordinator.startOrPreempt("s1", EcosystemPackages.MADHU_ASSISTANT, "en-US", null)
        assertNull(firstEvent)

        val preemption = coordinator.startOrPreempt("s2", "com.example.caller", "hi-IN", null)
        assertNotNull(preemption)
        assertEquals("s1", preemption?.preemptedSessionId)
        assertEquals("com.example.caller", preemption?.preemptedByPackage)
        assertEquals("s2", coordinator.activeSession()?.sessionId)
    }

    @Test
    fun `idle unload triggers after timeout when no session is active`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(dispatcher)
        var unloadedCount = 0
        val scheduler = IdleModelUnloadScheduler(
            scope = scope,
            idleTimeoutMs = 5_000L,
            onUnload = { unloadedCount++ },
        )

        scheduler.markModelLoaded()
        assertTrue(scheduler.isLoaded.value)
        scheduler.scheduleIdleUnload()
        advanceTimeBy(4_900L)
        assertEquals(0, unloadedCount)
        advanceTimeBy(200L)
        assertEquals(1, unloadedCount)
        assertFalse(scheduler.isLoaded.value)
    }

    @Test
    fun `offline engine returns Unavailable when model directory is empty and respects 8s ring spec`() {
        val tempDir: File = Files.createTempDirectory("stt-empty").toFile()
        try {
            val engine = OfflineSttEngine(tempDir)
            assertTrue(engine.healthCheck() is EngineHealth.Unavailable)
            assertEquals(16_000, VoiceEngineContract.SAMPLE_RATE_HZ)
            assertEquals(8, VoiceEngineContract.RING_BUFFER_DURATION_SECONDS)
            assertEquals(256 * 1024, VoiceEngineContract.RING_BUFFER_CAPACITY_BYTES)
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
