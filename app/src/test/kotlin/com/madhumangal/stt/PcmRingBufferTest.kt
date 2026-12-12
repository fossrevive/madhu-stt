/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.stt

import dev.madhu.contract.VoiceEngineContract
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PcmRingBufferTest {

    @Test
    fun `default capacity enforces exact 256 KB 8s 16kHz mono PCM16 cap`() {
        val ring = PcmRingBuffer()
        assertEquals(256 * 1024, ring.capacityBytes)
        assertEquals(VoiceEngineContract.RING_BUFFER_CAPACITY_BYTES, ring.capacityBytes)
        assertTrue(ring.isEmpty())

        val block = ByteArray(256 * 1024) { (it and 0x7F).toByte() }
        val extra = ByteArray(4096) { 0x5A.toByte() }

        assertEquals(256 * 1024, ring.write(block))
        assertTrue(ring.isFull())
        assertEquals(256 * 1024, ring.availableBytes())
        assertEquals(0, ring.freeBytes())

        // Writing 4096 more bytes overwrites oldest 4096 bytes while keeping exact 256 KB cap.
        ring.write(extra)
        assertEquals(256 * 1024, ring.availableBytes())
        assertEquals(4096L, ring.droppedBytes())
        assertEquals((256 * 1024 + 4096).toLong(), ring.totalWrittenBytes())
    }

    @Test
    fun `wrap around write and FIFO read preserve chronological byte order`() {
        val ring = PcmRingBuffer(capacityBytes = 10)
        ring.write(byteArrayOf(1, 2, 3, 4, 5, 6))
        val firstRead = ByteArray(4)
        assertEquals(4, ring.read(firstRead))
        assertArrayEquals(byteArrayOf(1, 2, 3, 4), firstRead)
        assertEquals(2, ring.availableBytes())

        // Write 7 bytes -> wraps past index 10 and keeps [5, 6, 7, 8, 9, 10, 11, 12, 13] (9 bytes).
        ring.write(byteArrayOf(7, 8, 9, 10, 11, 12, 13))
        assertEquals(9, ring.availableBytes())
        assertArrayEquals(byteArrayOf(5, 6, 7, 8, 9, 10, 11, 12, 13), ring.peekSnapshot())

        val fifoOut = ByteArray(9)
        assertEquals(9, ring.read(fifoOut))
        assertArrayEquals(byteArrayOf(5, 6, 7, 8, 9, 10, 11, 12, 13), fifoOut)
        assertTrue(ring.isEmpty())
        assertFalse(ring.isFull())
    }

    @Test
    fun `oversized single write retains only trailing capacityBytes`() {
        val ring = PcmRingBuffer(capacityBytes = 8)
        val input = ByteArray(12) { (it + 1).toByte() }
        val written = ring.write(input)
        assertEquals(8, written)
        assertEquals(4L, ring.droppedBytes())
        assertArrayEquals(byteArrayOf(5, 6, 7, 8, 9, 10, 11, 12), ring.peekSnapshot())

        val out = ByteArray(8)
        assertEquals(8, ring.read(out))
        assertArrayEquals(byteArrayOf(5, 6, 7, 8, 9, 10, 11, 12), out)
    }
}
