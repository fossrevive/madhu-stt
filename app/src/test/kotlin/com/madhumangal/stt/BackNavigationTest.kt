/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.stt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackNavigationTest {

    @Test
    fun `BackPressExitTracker requires double back within 2s`() {
        val tracker = BackPressExitTracker(windowMs = 2_000L)
        assertFalse(tracker.onBackPressed(1_000L))
        assertFalse(tracker.onBackPressed(3_500L))
        assertTrue(tracker.onBackPressed(4_700L))
    }

    @Test(timeout = 30_000)
    fun `MainActivity root back shows toast then exits on second press`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        Shadows.shadowOf(activity.mainLooper).idle()

        activity.onBackPressedDispatcher.onBackPressed()
        Shadows.shadowOf(activity.mainLooper).idle()
        assertFalse(activity.isFinishing)
        assertEquals("Press back again to exit", ShadowToast.getTextOfLatestToast())

        activity.onBackPressedDispatcher.onBackPressed()
        Shadows.shadowOf(activity.mainLooper).idle()
        assertTrue(activity.isFinishing)
    }
}
