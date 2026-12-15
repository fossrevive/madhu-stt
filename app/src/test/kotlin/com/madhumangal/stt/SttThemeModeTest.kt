/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.stt

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SttThemeModeTest {

    @Test
    fun `theme prefs persist all 5 modes`() {
        val ctx = RuntimeEnvironment.getApplication()
        assertEquals(SttThemeMode.MATERIAL_YOU, SttThemePrefs.load(ctx))
        for (mode in SttThemeMode.entries) {
            SttThemePrefs.save(ctx, mode)
            assertEquals(mode, SttThemePrefs.load(ctx))
        }
    }
}
