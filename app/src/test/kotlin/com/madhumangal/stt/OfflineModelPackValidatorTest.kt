/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.stt

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineModelPackValidatorTest {

    @Test
    fun `valid transducer pack with sha256sums passes and activates slot`() {
        val tokens = "a 0\nb 1\n".toByteArray()
        val enc = byteArrayOf(1, 2, 3, 4)
        val dec = byteArrayOf(5, 6, 7, 8)
        val join = byteArrayOf(9, 10, 11, 12)
        val spk = byteArrayOf(13, 14, 15, 16)
        val manifest = buildString {
            appendLine("${sha256Hex(tokens)}  tokens.txt")
            appendLine("${sha256Hex(enc)}  encoder.int8.onnx")
            appendLine("${sha256Hex(dec)}  decoder.int8.onnx")
            appendLine("${sha256Hex(join)}  joiner.int8.onnx")
            appendLine("${sha256Hex(spk)}  speaker_embedding.onnx")
        }.toByteArray()

        val zipBytes = buildZip(
            "tokens.txt" to tokens,
            "encoder.int8.onnx" to enc,
            "decoder.int8.onnx" to dec,
            "joiner.int8.onnx" to join,
            "speaker_embedding.onnx" to spk,
            "sha256sums.txt" to manifest,
        )

        val tempRoot: File = Files.createTempDirectory("stt-pack-valid").toFile()
        try {
            val validator = OfflineModelPackValidator()
            val result = validator.importZipBytes(
                slotId = "en-us-transducer",
                displayName = "English Transducer",
                zipBytes = zipBytes,
                modelsRootDir = tempRoot,
            )
            assertTrue(result is ModelPackValidationResult.Valid)
            val valid = result as ModelPackValidationResult.Valid
            assertEquals(ModelPackKind.TRANSDUCER, valid.kind)
            assertTrue(valid.hasDiarization)

            val active = validator.activeSlot()
            assertNotNull(active)
            assertEquals("en-us-transducer", active?.slotId)
            assertTrue(File(tempRoot, "en-us-transducer/tokens.txt").isFile)

            validator.clearActiveSlot()
            assertNull(validator.activeSlot())
            assertTrue(validator.activateSlot("en-us-transducer"))
            assertEquals("en-us-transducer", validator.activeSlot()?.slotId)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `missing tokens txt is rejected`() {
        val zipBytes = buildZip(
            "model.onnx" to byteArrayOf(1, 2, 3),
        )
        val validator = OfflineModelPackValidator()
        val result = validator.validateZipStream(zipBytes.inputStream())
        assertTrue(result is ModelPackValidationResult.Invalid)
        val invalid = result as ModelPackValidationResult.Invalid
        assertEquals(ValidationErrorCode.MISSING_TOKENS, invalid.code)
    }

    @Test
    fun `zip slip traversal entry is rejected`() {
        val zipBytes = buildZip(
            "../evil.txt" to "pwn".toByteArray(),
            "tokens.txt" to "a 0\n".toByteArray(),
            "model.onnx" to byteArrayOf(1, 2, 3),
        )
        val validator = OfflineModelPackValidator()
        val result = validator.validateZipStream(zipBytes.inputStream())
        assertTrue(result is ModelPackValidationResult.Invalid)
        val invalid = result as ModelPackValidationResult.Invalid
        assertEquals(ValidationErrorCode.ZIP_SLIP_DETECTED, invalid.code)
    }

    @Test
    fun `sha256 mismatch is rejected`() {
        val tokens = "a 0\n".toByteArray()
        val model = byteArrayOf(42, 43, 44)
        val wrongHash = "0".repeat(64)
        val manifest = "$wrongHash  model.onnx\n".toByteArray()

        val zipBytes = buildZip(
            "tokens.txt" to tokens,
            "model.onnx" to model,
            "sha256sums.txt" to manifest,
        )
        val validator = OfflineModelPackValidator()
        val result = validator.validateZipStream(zipBytes.inputStream())
        assertTrue(result is ModelPackValidationResult.Invalid)
        val invalid = result as ModelPackValidationResult.Invalid
        assertEquals(ValidationErrorCode.CHECKSUM_MISMATCH, invalid.code)
        assertFalse(validator.listSlots().isNotEmpty())
    }

    private fun buildZip(vararg entries: Pair<String, ByteArray>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            for ((name, data) in entries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(data)
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }
}
