/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.stt

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream

enum class ModelPackKind {
    TRANSDUCER,
    SINGLE_MODEL,
}

enum class ValidationErrorCode {
    EMPTY_PACK,
    MISSING_TOKENS,
    MISSING_MODEL_WEIGHTS,
    ZIP_SLIP_DETECTED,
    CHECKSUM_MISMATCH,
    MANIFEST_PARSE_ERROR,
    IO_ERROR,
}

data class ModelSlot(
    val slotId: String,
    val displayName: String,
    val rootDir: File,
    val kind: ModelPackKind,
    val hasDiarization: Boolean,
    val verifiedFiles: Set<String>,
    val sha256Digests: Map<String, String>,
)

sealed interface ModelPackValidationResult {
    data class Valid(
        val kind: ModelPackKind,
        val hasDiarization: Boolean,
        val verifiedFiles: Set<String>,
        val sha256Digests: Map<String, String>,
    ) : ModelPackValidationResult

    data class Invalid(
        val reason: String,
        val code: ValidationErrorCode,
    ) : ModelPackValidationResult
}

/**
 * Validates and imports user-selected offline Sherpa-ONNX STT and diarization model packs
 * via Storage Access Framework (SAF) streams without INTERNET or READ_EXTERNAL_STORAGE.
 */
class OfflineModelPackValidator {
    private val slots = linkedMapOf<String, ModelSlot>()
    private var currentSlotId: String? = null

    fun validateZipStream(zipStream: InputStream): ModelPackValidationResult {
        val digests = linkedMapOf<String, String>()
        var manifestText: String? = null

        return runCatching {
            ZipInputStream(zipStream).use { zis ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    val entry = zis.nextEntry ?: break
                    val rawName = entry.name
                    val safePath = sanitizeRelativePath(rawName)
                        ?: return ModelPackValidationResult.Invalid(
                            reason = "Rejected unsafe archive entry path: $rawName",
                            code = ValidationErrorCode.ZIP_SLIP_DETECTED,
                        )
                    if (entry.isDirectory) {
                        zis.closeEntry()
                        continue
                    }

                    val md = MessageDigest.getInstance("SHA-256")
                    val isManifest = isChecksumManifest(safePath)
                    val textBytes = if (isManifest) mutableListOf<Byte>() else null
                    while (true) {
                        val read = zis.read(buffer)
                        if (read <= 0) break
                        md.update(buffer, 0, read)
                        if (textBytes != null) {
                            for (i in 0 until read) textBytes.add(buffer[i])
                        }
                    }
                    digests[safePath] = md.digest().toHexUpper()
                    if (textBytes != null) {
                        manifestText = textBytes.toByteArray().toString(Charsets.UTF_8)
                    }
                    zis.closeEntry()
                }
            }
            evaluatePackContents(digests, manifestText)
        }.getOrElse { err ->
            ModelPackValidationResult.Invalid(
                reason = "Failed to read model pack stream: ${err.message ?: "I/O error"}",
                code = ValidationErrorCode.IO_ERROR,
            )
        }
    }

    fun validateDirectory(packDir: File): ModelPackValidationResult {
        if (!packDir.isDirectory) {
            return ModelPackValidationResult.Invalid(
                reason = "Model pack directory does not exist: ${packDir.absolutePath}",
                code = ValidationErrorCode.EMPTY_PACK,
            )
        }
        val rootCanonical = packDir.canonicalFile
        val digests = linkedMapOf<String, String>()
        var manifestText: String? = null

        val files = packDir.walkTopDown().filter { it.isFile }.toList()
        for (file in files) {
            val fileCanonical = file.canonicalFile
            if (!fileCanonical.path.startsWith(rootCanonical.path + File.separator)) {
                return ModelPackValidationResult.Invalid(
                    reason = "Path escapes model pack root: ${file.name}",
                    code = ValidationErrorCode.ZIP_SLIP_DETECTED,
                )
            }
            val relPath = fileCanonical.relativeTo(rootCanonical).invariantSeparatorsPath
            val safePath = sanitizeRelativePath(relPath)
                ?: return ModelPackValidationResult.Invalid(
                    reason = "Unsafe file path in model pack: $relPath",
                    code = ValidationErrorCode.ZIP_SLIP_DETECTED,
                )
            digests[safePath] = sha256File(file)
            if (isChecksumManifest(safePath)) {
                manifestText = file.readText(Charsets.UTF_8)
            }
        }
        return evaluatePackContents(digests, manifestText)
    }

    fun importFromSafUri(
        context: Context,
        uri: Uri,
        slotId: String,
        displayName: String,
        modelsRootDir: File,
        activateOnSuccess: Boolean = true,
    ): ModelPackValidationResult {
        val bytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull() ?: return ModelPackValidationResult.Invalid(
            reason = "Unable to open SAF document stream",
            code = ValidationErrorCode.IO_ERROR,
        )
        return importZipBytes(slotId, displayName, bytes, modelsRootDir, activateOnSuccess)
    }

    fun importZipBytes(
        slotId: String,
        displayName: String,
        zipBytes: ByteArray,
        modelsRootDir: File,
        activateOnSuccess: Boolean = true,
    ): ModelPackValidationResult {
        val validation = validateZipStream(zipBytes.inputStream())
        if (validation !is ModelPackValidationResult.Valid) return validation

        val targetDir = File(modelsRootDir, slotId)
        val rootCanonical = targetDir.canonicalFile
        if (targetDir.exists()) targetDir.deleteRecursively()
        targetDir.mkdirs()

        ZipInputStream(zipBytes.inputStream()).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                val safePath = sanitizeRelativePath(entry.name)
                    ?: return ModelPackValidationResult.Invalid(
                        reason = "Rejected unsafe archive entry path: ${entry.name}",
                        code = ValidationErrorCode.ZIP_SLIP_DETECTED,
                    )
                val outFile = File(targetDir, safePath).canonicalFile
                if (!outFile.path.startsWith(rootCanonical.path + File.separator)) {
                    return ModelPackValidationResult.Invalid(
                        reason = "Zip-slip target escape blocked: ${entry.name}",
                        code = ValidationErrorCode.ZIP_SLIP_DETECTED,
                    )
                }
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    outFile.outputStream().use { out -> zis.copyTo(out) }
                }
                zis.closeEntry()
            }
        }

        val slot = ModelSlot(
            slotId = slotId,
            displayName = displayName,
            rootDir = targetDir,
            kind = validation.kind,
            hasDiarization = validation.hasDiarization,
            verifiedFiles = validation.verifiedFiles,
            sha256Digests = validation.sha256Digests,
        )
        registerSlot(slot, activate = activateOnSuccess)
        return validation
    }

    @Synchronized
    fun registerSlot(slot: ModelSlot, activate: Boolean = true) {
        slots[slot.slotId] = slot
        if (activate) {
            currentSlotId = slot.slotId
        }
    }

    @Synchronized
    fun activateSlot(slotId: String): Boolean {
        if (!slots.containsKey(slotId)) return false
        currentSlotId = slotId
        return true
    }

    @Synchronized
    fun activeSlot(): ModelSlot? = currentSlotId?.let { slots[it] }

    @Synchronized
    fun listSlots(): List<ModelSlot> = slots.values.toList()

    @Synchronized
    fun clearActiveSlot() {
        currentSlotId = null
    }

    private fun evaluatePackContents(
        digests: Map<String, String>,
        manifestText: String?,
    ): ModelPackValidationResult {
        if (digests.isEmpty()) {
            return ModelPackValidationResult.Invalid(
                reason = "Model pack contains no files",
                code = ValidationErrorCode.EMPTY_PACK,
            )
        }

        if (manifestText != null) {
            val expectedMap = parseChecksumManifest(manifestText)
                ?: return ModelPackValidationResult.Invalid(
                    reason = "Malformed SHA-256 checksum manifest",
                    code = ValidationErrorCode.MANIFEST_PARSE_ERROR,
                )
            for ((manifestPath, expectedHash) in expectedMap) {
                val actualHash = digests[manifestPath]
                    ?: digests.entries.firstOrNull { it.key.endsWith("/$manifestPath") }?.value
                    ?: return ModelPackValidationResult.Invalid(
                        reason = "Missing file referenced in SHA-256 manifest: $manifestPath",
                        code = ValidationErrorCode.CHECKSUM_MISMATCH,
                    )
                if (!actualHash.equals(expectedHash, ignoreCase = true)) {
                    return ModelPackValidationResult.Invalid(
                        reason = "SHA-256 mismatch for $manifestPath",
                        code = ValidationErrorCode.CHECKSUM_MISMATCH,
                    )
                }
            }
        }

        val fileNames = digests.keys.map { it.substringAfterLast('/') }
        if (fileNames.none { it == "tokens.txt" }) {
            return ModelPackValidationResult.Invalid(
                reason = "Missing required tokens.txt in model pack",
                code = ValidationErrorCode.MISSING_TOKENS,
            )
        }

        val hasEncoder = fileNames.any { it.startsWith("encoder") && it.endsWith(".onnx") }
        val hasDecoder = fileNames.any { it.startsWith("decoder") && it.endsWith(".onnx") }
        val hasJoiner = fileNames.any { it.startsWith("joiner") && it.endsWith(".onnx") }
        val hasSingleModel = fileNames.any { it.startsWith("model") && it.endsWith(".onnx") }

        val kind = when {
            hasEncoder && hasDecoder && hasJoiner -> ModelPackKind.TRANSDUCER
            hasSingleModel -> ModelPackKind.SINGLE_MODEL
            else -> return ModelPackValidationResult.Invalid(
                reason = "Missing Sherpa-ONNX weights (expected encoder/decoder/joiner*.onnx or model*.onnx)",
                code = ValidationErrorCode.MISSING_MODEL_WEIGHTS,
            )
        }

        val hasDiarization = fileNames.any {
            (it.startsWith("speaker") || it.startsWith("diarization") || it.startsWith("embedding")) &&
                it.endsWith(".onnx")
        }

        return ModelPackValidationResult.Valid(
            kind = kind,
            hasDiarization = hasDiarization,
            verifiedFiles = digests.keys.toSet(),
            sha256Digests = digests.toMap(),
        )
    }

    companion object {
        private val HEX_SHA256 = Regex("^[0-9a-fA-F]{64}$")

        fun sanitizeRelativePath(rawPath: String): String? {
            if (rawPath.isBlank() || rawPath.contains('\u0000')) return null
            if (rawPath.startsWith("/") || rawPath.startsWith("\\")) return null
            var normalized = rawPath.replace('\\', '/')
            while (normalized.startsWith("./")) {
                normalized = normalized.removePrefix("./")
            }
            if (normalized.isEmpty()) return null
            if (normalized.length >= 2 && normalized[1] == ':') return null
            val segments = normalized.split('/').filter { it.isNotEmpty() }
            if (segments.isEmpty() || segments.any { it == ".." || it == "." }) return null
            return segments.joinToString("/")
        }

        private fun isChecksumManifest(safePath: String): Boolean {
            val name = safePath.substringAfterLast('/').lowercase()
            return name == "sha256sums.txt" || name == "manifest.sha256"
        }

        private fun parseChecksumManifest(text: String): Map<String, String>? {
            val out = linkedMapOf<String, String>()
            for (rawLine in text.lineSequence()) {
                val line = rawLine.trim()
                if (line.isEmpty() || line.startsWith("#")) continue
                val parts = line.split(Regex("\\s+"), limit = 2)
                if (parts.size != 2) return null
                val hash = parts[0].trim()
                val filePart = parts[1].trim().trimStart('*')
                if (!HEX_SHA256.matches(hash)) return null
                val safePath = sanitizeRelativePath(filePart) ?: return null
                out[safePath] = hash.uppercase()
            }
            return out
        }

        private fun sha256File(file: File): String {
            val md = MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(DEFAULT_BUFFER_SIZE)
            file.inputStream().use { input ->
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    md.update(buf, 0, read)
                }
            }
            return md.digest().toHexUpper()
        }

        private fun ByteArray.toHexUpper(): String =
            joinToString("") { "%02X".format(it) }
    }
}
