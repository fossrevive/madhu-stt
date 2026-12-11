/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.stt

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

enum class FeedbackCategory(val label: String) {
    BUG("Bug Report"),
    FEATURE("Feature Idea"),
    UX("UX / Accessibility"),
    OTHER("Other"),
}

sealed interface FeedbackLaunchResult {
    data object Launched : FeedbackLaunchResult
    data object NoHandlerFound : FeedbackLaunchResult
    data object EmptyMessage : FeedbackLaunchResult
}

/**
 * Zero-permission mailto: and external handoff trigger bound to BuildConfig.FEEDBACK_EMAIL.
 */
object FeedbackEmailTrigger {

    fun formatNonPiiDeviceInfo(
        appId: String = BuildConfig.APPLICATION_ID,
        versionName: String = BuildConfig.VERSION_NAME,
        versionCode: Int = BuildConfig.VERSION_CODE,
        sdkInt: Int = Build.VERSION.SDK_INT,
        manufacturer: String = Build.MANUFACTURER,
        model: String = Build.MODEL,
    ): String = buildString {
        appendLine("--- Non-PII Diagnostics ---")
        appendLine("App: $appId v$versionName ($versionCode)")
        appendLine("Android API: $sdkInt")
        append("Device: ${manufacturer.trim()} ${model.trim()}".trim())
    }

    fun buildFormattedBody(
        category: FeedbackCategory,
        message: String,
        includeDeviceInfo: Boolean,
        deviceInfoProvider: () -> String = { formatNonPiiDeviceInfo() },
    ): String = buildString {
        appendLine("[${category.label}]")
        append(message.trim())
        if (includeDeviceInfo) {
            appendLine()
            appendLine()
            append(deviceInfoProvider())
        }
    }

    internal fun encodeQueryComponent(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")

    fun buildMailtoUriString(
        recipient: String = BuildConfig.FEEDBACK_EMAIL,
        subject: String,
        body: String,
    ): String {
        val cleanRecipient = recipient.trim()
        val atIndex = cleanRecipient.indexOf('@')
        require(
            atIndex > 0 &&
                atIndex < cleanRecipient.lastIndex &&
                cleanRecipient.indexOf('@', atIndex + 1) == -1
        ) {
            "Invalid feedback recipient email"
        }
        val localPart = encodeQueryComponent(cleanRecipient.substring(0, atIndex))
        val domainPart = encodeQueryComponent(cleanRecipient.substring(atIndex + 1))
        val encodedSubject = encodeQueryComponent(subject)
        val encodedBody = encodeQueryComponent(body)
        return "mailto:$localPart@$domainPart?subject=$encodedSubject&body=$encodedBody"
    }

    fun buildEmailIntent(
        category: FeedbackCategory,
        message: String,
        includeDeviceInfo: Boolean,
        recipient: String = BuildConfig.FEEDBACK_EMAIL,
    ): Intent {
        val subject = "[Madhu STT] ${category.label} (v${BuildConfig.VERSION_NAME})"
        val body = buildFormattedBody(category, message, includeDeviceInfo)
        val uri = Uri.parse(
            buildMailtoUriString(
                recipient = recipient,
                subject = subject,
                body = body,
            )
        )
        return Intent(Intent.ACTION_SENDTO, uri)
    }

    fun launchEmail(
        context: Context,
        category: FeedbackCategory,
        message: String,
        includeDeviceInfo: Boolean,
    ): FeedbackLaunchResult {
        if (message.isBlank()) return FeedbackLaunchResult.EmptyMessage
        return startExternal(
            context,
            buildEmailIntent(category, message, includeDeviceInfo).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    fun launchTelegramHandoff(
        context: Context,
        category: FeedbackCategory,
        message: String,
        includeDeviceInfo: Boolean,
    ): FeedbackLaunchResult {
        if (message.isBlank()) return FeedbackLaunchResult.EmptyMessage
        val body = buildFormattedBody(category, message, includeDeviceInfo)
        val url = "${BuildConfig.FEEDBACK_TELEGRAM_URL}?url=${Uri.encode(BuildConfig.FEEDBACK_GITHUB_URL)}&text=${Uri.encode(body)}"
        return startExternal(context, Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun launchGitHubIssues(context: Context): FeedbackLaunchResult =
        startExternal(
            context,
            Intent(Intent.ACTION_VIEW, Uri.parse(BuildConfig.FEEDBACK_GITHUB_URL))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )

    fun copySuggestionDraft(
        context: Context,
        category: FeedbackCategory,
        message: String,
        includeDeviceInfo: Boolean,
    ): Boolean {
        if (message.isBlank()) return false
        val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return false
        val body = buildFormattedBody(category, message, includeDeviceInfo)
        clipboard.setPrimaryClip(ClipData.newPlainText("Madhu STT Feedback", body))
        return true
    }

    private fun startExternal(context: Context, intent: Intent): FeedbackLaunchResult =
        try {
            context.startActivity(intent)
            FeedbackLaunchResult.Launched
        } catch (_: ActivityNotFoundException) {
            FeedbackLaunchResult.NoHandlerFound
        }
}
