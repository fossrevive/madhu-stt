/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.stt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FeedbackEmailTriggerTest {

    @Test
    fun `mailto intent uses single BuildConfig FEEDBACK_EMAIL`() {
        val intent = FeedbackEmailTrigger.buildEmailIntent(
            category = FeedbackCategory.BUG,
            message = "Preemption test feedback",
            includeDeviceInfo = true,
        )
        assertEquals("android.intent.action.SENDTO", intent.action)
        assertTrue(intent.dataString.orEmpty().startsWith("mailto:${BuildConfig.FEEDBACK_EMAIL}"))
    }
}
