/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.stt

import android.content.Context
import android.content.pm.PackageManager
import android.os.Binder
import android.os.Build
import dev.madhu.contract.CallerAuthSpec
import java.security.MessageDigest

/**
 * Verifies IPC callers using Binder.getCallingUid() -> PackageManager.getPackagesForUid() ->
 * GET_SIGNING_CERTIFICATES SHA-256 allowlist without signature protectionLevel lock-in.
 */
object CallerCertificateGate {

    fun verifyCallingUid(
        context: Context,
        allowlist: Map<String, Set<String>>,
    ): CallerAuthSpec.CallerVerificationResult {
        val uid = Binder.getCallingUid()
        val pm = context.packageManager
        val packages = pm.getPackagesForUid(uid)?.toList().orEmpty()
        if (allowlist.isEmpty()) {
            // Open discovery mode when user has not restricted allowlist; UID still resolved via Binder.
            return CallerAuthSpec.CallerVerificationResult(
                authorized = packages.isNotEmpty(),
                packageName = packages.firstOrNull(),
                reason = if (packages.isNotEmpty()) {
                    "Resolved Binder UID package without restricted allowlist"
                } else {
                    "No packages resolved for calling UID"
                },
            )
        }
        val digests = packages.associateWith { pkg -> readPackageSha256Certs(pm, pkg) }
        return CallerAuthSpec.verifyCallerCertificates(packages, digests, allowlist)
    }

    private fun readPackageSha256Certs(pm: PackageManager, packageName: String): Set<String> {
        val info = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
            }
        }.getOrNull() ?: return emptySet()

        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners
        } else {
            @Suppress("DEPRECATION")
            info.signatures
        } ?: return emptySet()

        val digest = MessageDigest.getInstance(CallerAuthSpec.DIGEST_ALGORITHM)
        return signatures.map { sig ->
            digest.digest(sig.toByteArray()).joinToString("") { "%02X".format(it) }
        }.toSet()
    }
}
