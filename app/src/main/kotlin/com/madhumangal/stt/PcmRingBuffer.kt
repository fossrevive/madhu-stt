/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.stt

import dev.madhu.contract.VoiceEngineContract

/**
 * Bounded 8-second / 256 KB 16 kHz mono 16-bit PCM circular buffer with zero unbounded
 * allocation. Oldest unread bytes are overwritten deterministically when capacity is reached.
 */
class PcmRingBuffer(
    val capacityBytes: Int = VoiceEngineContract.RING_BUFFER_CAPACITY_BYTES,
) {
    private val buffer = ByteArray(capacityBytes)
    private var readPos = 0
    private var writePos = 0
    private var size = 0
    private var totalWritten: Long = 0L
    private var totalDropped: Long = 0L

    init {
        require(capacityBytes > 0) { "capacityBytes must be positive" }
    }

    @Synchronized
    fun write(src: ByteArray, offset: Int = 0, length: Int = src.size): Int {
        require(offset >= 0 && length >= 0 && offset + length <= src.size) {
            "Invalid slice: offset=$offset length=$length srcSize=${src.size}"
        }
        if (length == 0) return 0

        totalWritten += length
        val toWrite: Int
        val srcOffset: Int
        if (length > capacityBytes) {
            val skippedInput = length - capacityBytes
            totalDropped += skippedInput
            toWrite = capacityBytes
            srcOffset = offset + skippedInput
        } else {
            toWrite = length
            srcOffset = offset
        }

        val free = capacityBytes - size
        if (toWrite > free) {
            val overwritten = toWrite - free
            readPos = (readPos + overwritten) % capacityBytes
            totalDropped += overwritten
            size -= overwritten
        }

        val firstPart = minOf(toWrite, capacityBytes - writePos)
        System.arraycopy(src, srcOffset, buffer, writePos, firstPart)
        val remaining = toWrite - firstPart
        if (remaining > 0) {
            System.arraycopy(src, srcOffset + firstPart, buffer, 0, remaining)
        }
        writePos = (writePos + toWrite) % capacityBytes
        size += toWrite
        return toWrite
    }

    @Synchronized
    fun read(dst: ByteArray, offset: Int = 0, length: Int = dst.size): Int {
        require(offset >= 0 && length >= 0 && offset + length <= dst.size) {
            "Invalid slice: offset=$offset length=$length dstSize=${dst.size}"
        }
        if (length == 0 || size == 0) return 0

        val toRead = minOf(length, size)
        val firstPart = minOf(toRead, capacityBytes - readPos)
        System.arraycopy(buffer, readPos, dst, offset, firstPart)
        val remaining = toRead - firstPart
        if (remaining > 0) {
            System.arraycopy(buffer, 0, dst, offset + firstPart, remaining)
        }
        readPos = (readPos + toRead) % capacityBytes
        size -= toRead
        return toRead
    }

    @Synchronized
    fun peekSnapshot(): ByteArray {
        if (size == 0) return ByteArray(0)
        val out = ByteArray(size)
        val firstPart = minOf(size, capacityBytes - readPos)
        System.arraycopy(buffer, readPos, out, 0, firstPart)
        val remaining = size - firstPart
        if (remaining > 0) {
            System.arraycopy(buffer, 0, out, firstPart, remaining)
        }
        return out
    }

    @Synchronized
    fun availableBytes(): Int = size

    @Synchronized
    fun freeBytes(): Int = capacityBytes - size

    @Synchronized
    fun isFull(): Boolean = size == capacityBytes

    @Synchronized
    fun isEmpty(): Boolean = size == 0

    @Synchronized
    fun totalWrittenBytes(): Long = totalWritten

    @Synchronized
    fun droppedBytes(): Long = totalDropped

    @Synchronized
    fun clear(resetCounters: Boolean = false) {
        readPos = 0
        writePos = 0
        size = 0
        if (resetCounters) {
            totalWritten = 0L
            totalDropped = 0L
        }
    }

    companion object {
        const val SAMPLE_RATE_HZ = VoiceEngineContract.SAMPLE_RATE_HZ
        const val CHANNELS = VoiceEngineContract.CHANNEL_COUNT
        const val BITS_PER_SAMPLE = VoiceEngineContract.BITS_PER_SAMPLE
        const val DURATION_SECONDS = VoiceEngineContract.RING_BUFFER_DURATION_SECONDS
        const val DEFAULT_CAPACITY_BYTES = VoiceEngineContract.RING_BUFFER_CAPACITY_BYTES
    }
}
