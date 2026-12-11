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
        val dataString = intent.dataString.orEmpty()
        assertTrue(dataString.startsWith("mailto:${BuildConfig.FEEDBACK_EMAIL}?"))
        assertTrue(dataString.contains("Bug%20Report"))
    }

    @Test
    fun `mailto uri builder preserves at-sign and encodes query parameters`() {
        val uriString = FeedbackEmailTrigger.buildMailtoUriString(
            subject = "Bug Report",
            body = "Line 1\nLine 2",
        )
        assertTrue(BuildConfig.FEEDBACK_EMAIL.contains("@"))
        assertTrue(uriString.startsWith("mailto:${BuildConfig.FEEDBACK_EMAIL}?subject=Bug%20Report&body=Line%201%0ALine%202"))
    }
}
