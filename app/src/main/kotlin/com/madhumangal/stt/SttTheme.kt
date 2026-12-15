/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.stt

import android.content.Context
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

enum class SttThemeMode(val label: String) {
    AUTO("Auto"),
    LIGHT("Light"),
    DARK("Dark"),
    AMOLED("AMOLED"),
    MATERIAL_YOU("Material You"),
    ;

    companion object {
        fun fromKey(raw: String?): SttThemeMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: MATERIAL_YOU
    }
}

object SttThemePrefs {
    private const val PREFS = "madhu_stt_theme_prefs"
    private const val KEY_MODE = "theme_mode"

    fun load(context: Context): SttThemeMode {
        val raw = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_MODE, SttThemeMode.MATERIAL_YOU.name)
        return SttThemeMode.fromKey(raw)
    }

    fun save(context: Context, mode: SttThemeMode) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_MODE, mode.name).apply()
    }
}

private val SttDarkScheme = darkColorScheme(
    primary = Color(0xFF10B981),
    onPrimary = Color(0xFF022C22),
    background = Color(0xFF07090E),
    surface = Color(0xFF0F141C),
    surfaceVariant = Color(0xFF1A2332),
    onBackground = Color(0xFFF8FAFC),
    onSurface = Color(0xFFF8FAFC),
    onSurfaceVariant = Color(0xFF94A3B8),
)

private val SttAmoledScheme = SttDarkScheme.copy(
    background = Color(0xFF000000),
    surface = Color(0xFF000000),
    surfaceVariant = Color(0xFF0C0D10),
    surfaceContainerLow = Color(0xFF060608),
    surfaceContainer = Color(0xFF0C0C10),
)

private val SttLightScheme = lightColorScheme(
    primary = Color(0xFF059669),
    onPrimary = Color(0xFFFFFFFF),
    background = Color(0xFFF8FAFC),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFE2E8F0),
    onBackground = Color(0xFF0F172A),
    onSurface = Color(0xFF0F172A),
    onSurfaceVariant = Color(0xFF475569),
)

@Composable
fun MadhuSttTheme(
    mode: SttThemeMode = SttThemeMode.MATERIAL_YOU,
    systemDark: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val effectiveDark = when (mode) {
        SttThemeMode.LIGHT -> false
        SttThemeMode.DARK, SttThemeMode.AMOLED -> true
        SttThemeMode.AUTO, SttThemeMode.MATERIAL_YOU -> systemDark
    }
    val scheme = when {
        mode == SttThemeMode.MATERIAL_YOU && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (effectiveDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        mode == SttThemeMode.AMOLED -> SttAmoledScheme
        effectiveDark -> SttDarkScheme
        else -> SttLightScheme
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
