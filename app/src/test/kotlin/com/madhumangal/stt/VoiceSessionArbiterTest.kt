/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.stt

import dev.madhu.contract.EcosystemPackages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceSessionArbiterTest {

    @Test
    fun `preempts active session across madhu-assistant and madhumangal callers`() {
        var nowMs = 1_000L
        val teardowns = mutableListOf<Pair<String, TeardownReason>>()
        val arbiter = VoiceSessionArbiter(
            idleTimeoutMs = 5_000L,
            clockMs = { nowMs },
            onTeardownSession = { session, reason -> teardowns.add(session.sessionId to reason) },
        )

        val first = arbiter.acquireSession("s-assist", EcosystemPackages.MADHU_ASSISTANT, "en-US", null)
        assertNull(first.preempted)
        assertEquals(ModelLifecycleState.ACTIVE, first.lifecycleState)
        assertEquals("s-assist", arbiter.activeSession()?.sessionId)

        nowMs = 1_500L
        val second = arbiter.acquireSession("s-mangal", EcosystemPackages.MADHUMANGAL, "hi-IN", null)
        assertNotNull(second.preempted)
        assertEquals("s-assist", second.preempted?.preemptedSessionId)
        assertEquals(EcosystemPackages.MADHUMANGAL, second.preempted?.preemptedByPackage)
        assertEquals("s-mangal", arbiter.activeSession()?.sessionId)
        assertEquals(listOf("s-assist" to TeardownReason.PREEMPTED), teardowns)
        assertEquals(1, arbiter.preemptionHistory().size)
    }

    @Test
    fun `caller disconnect teardown transitions to idle unload and unloads after timeout`() {
        var nowMs = 10_000L
        var unloadCount = 0
        val teardowns = mutableListOf<TeardownReason>()
        val arbiter = VoiceSessionArbiter(
            idleTimeoutMs = 5_000L,
            clockMs = { nowMs },
            onTeardownSession = { _, reason -> teardowns.add(reason) },
            onUnloadModel = { unloadCount++ },
        )

        arbiter.acquireSession("s1", EcosystemPackages.LEGACY_MADHU_ASSISTANT, "en-US", null)
        assertEquals(ModelLifecycleState.ACTIVE, arbiter.lifecycleState())

        assertTrue(arbiter.onCallerDisconnected("s1"))
        assertNull(arbiter.activeSession())
        assertEquals(listOf(TeardownReason.CALLER_DISCONNECTED), teardowns)
        assertEquals(ModelLifecycleState.IDLE_PENDING_UNLOAD, arbiter.lifecycleState())

        // Before timeout elapses, model stays loaded.
        nowMs = 14_999L
        assertFalse(arbiter.tickIdleTimer(nowMs))
        assertEquals(0, unloadCount)
        assertEquals(ModelLifecycleState.IDLE_PENDING_UNLOAD, arbiter.lifecycleState())

        // Once timeout elapses, state machine unloads model cleanly.
        nowMs = 15_000L
        assertTrue(arbiter.tickIdleTimer(nowMs))
        assertEquals(1, unloadCount)
        assertEquals(ModelLifecycleState.UNLOADED, arbiter.lifecycleState())
    }

    @Test
    fun `CallerAuthSpec allowlist accepts canonical io github fossrevive and legacy com madhumangal callers`() {
        val certSha = "ab".repeat(32)
        val wrongSha = "cd".repeat(32)
        val allowlist = VoiceSessionArbiter.buildCallerAllowlist(setOf(certSha))

        val canonicalResult = VoiceSessionArbiter.verifyCallerAllowlist(
            candidatePackages = listOf(EcosystemPackages.MADHU_ASSISTANT),
            certDigestsByPackage = mapOf(EcosystemPackages.MADHU_ASSISTANT to setOf(certSha)),
            allowlist = allowlist,
        )
        assertTrue(canonicalResult.authorized)
        assertEquals(EcosystemPackages.MADHU_ASSISTANT, canonicalResult.packageName)

        val legacyResult = VoiceSessionArbiter.verifyCallerAllowlist(
            candidatePackages = listOf(EcosystemPackages.LEGACY_MADHUMANGAL),
            certDigestsByPackage = mapOf(EcosystemPackages.LEGACY_MADHUMANGAL to setOf(certSha)),
            allowlist = allowlist,
        )
        assertTrue(legacyResult.authorized)
        assertEquals(EcosystemPackages.LEGACY_MADHUMANGAL, legacyResult.packageName)

        val untrustedCert = VoiceSessionArbiter.verifyCallerAllowlist(
            candidatePackages = listOf(EcosystemPackages.MADHU_ASSISTANT),
            certDigestsByPackage = mapOf(EcosystemPackages.MADHU_ASSISTANT to setOf(wrongSha)),
            allowlist = allowlist,
        )
        assertFalse(untrustedCert.authorized)

        val unknownPkg = VoiceSessionArbiter.verifyCallerAllowlist(
            candidatePackages = listOf("com.rogue.spoof"),
            certDigestsByPackage = mapOf("com.rogue.spoof" to setOf(certSha)),
            allowlist = allowlist,
        )
        assertFalse(unknownPkg.authorized)

        assertTrue(VoiceSessionArbiter.isKnownEcosystemCaller(EcosystemPackages.MADHU_ASSISTANT))
        assertTrue(VoiceSessionArbiter.isKnownEcosystemCaller(EcosystemPackages.LEGACY_MADHU_ASSISTANT))
        assertTrue(VoiceSessionArbiter.isKnownEcosystemCaller(EcosystemPackages.MADHUMANGAL))
        assertTrue(VoiceSessionArbiter.isKnownEcosystemCaller(EcosystemPackages.LEGACY_MADHUMANGAL))
    }
}
