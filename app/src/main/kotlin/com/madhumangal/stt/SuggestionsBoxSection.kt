/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.stt

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun SuggestionsBoxSection() {
    val context = LocalContext.current
    val feedbackEmail = stringResource(R.string.feedback_email)
    var category by remember { mutableStateOf(FeedbackCategory.BUG) }
    var message by remember { mutableStateOf("") }
    var includeDeviceInfo by remember { mutableStateOf(true) }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF0F141C),
        border = BorderStroke(1.dp, Color(0xFF222F3E)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("In-App Suggestions Box", fontWeight = FontWeight.Bold, color = Color(0xFFF8FAFC))
            Text(
                "Recipient: $feedbackEmail • Zero INTERNET permission",
                fontSize = 12.sp,
                color = Color(0xFF94A3B8),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                FeedbackCategory.entries.forEach { entry ->
                    FilterChip(
                        selected = category == entry,
                        onClick = { category = entry },
                        label = { Text(entry.name, fontSize = 11.sp) },
                    )
                }
            }
            OutlinedTextField(
                value = message,
                onValueChange = { message = it },
                label = { Text("Suggestion or issue") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Include non-PII device info", fontSize = 12.sp, color = Color(0xFFE2E8F0))
                Switch(checked = includeDeviceInfo, onCheckedChange = { includeDeviceInfo = it })
            }
            if (includeDeviceInfo) {
                Text(
                    FeedbackEmailTrigger.formatNonPiiDeviceInfo(),
                    fontSize = 11.sp,
                    color = Color(0xFF94A3B8),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        showResult(context, FeedbackEmailTrigger.launchEmail(context, category, message, includeDeviceInfo))
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Email", color = Color(0xFF07090E), fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = {
                        showResult(context, FeedbackEmailTrigger.launchTelegramHandoff(context, category, message, includeDeviceInfo))
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Telegram")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { showResult(context, FeedbackEmailTrigger.launchGitHubIssues(context)) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("GitHub")
                }
                OutlinedButton(
                    onClick = {
                        val copied = FeedbackEmailTrigger.copySuggestionDraft(context, category, message, includeDeviceInfo)
                        Toast.makeText(context, if (copied) "Draft copied" else "Enter text first", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Copy")
                }
            }
        }
    }
}

private fun showResult(context: Context, result: FeedbackLaunchResult) {
    val msg = when (result) {
        FeedbackLaunchResult.Launched -> return
        FeedbackLaunchResult.EmptyMessage -> "Please enter feedback text first"
        FeedbackLaunchResult.NoHandlerFound -> "No compatible email/browser app found; use Copy."
    }
    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
}
