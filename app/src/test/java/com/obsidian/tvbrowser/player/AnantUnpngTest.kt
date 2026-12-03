package com.obsidian.tvbrowser.player

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AnantUnpngTest {

    @Test
    fun unwrapStripsPngHeaderUpToIendWhenFollowedByMpegTs() {
        val pngPrefix = byteArrayOf(
            // PNG signature
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            // Minimal IHDR chunk (length 0 for synthetic structure test)
            0x00, 0x00, 0x00, 0x00,
            'I'.code.toByte(), 'H'.code.toByte(), 'D'.code.toByte(), 'R'.code.toByte(),
            0x00, 0x00, 0x00, 0x00,
            // IEND chunk (length 0)
            0x00, 0x00, 0x00, 0x00,
            'I'.code.toByte(), 'E'.code.toByte(), 'N'.code.toByte(), 'D'.code.toByte(),
            0xAE.toByte(), 0x42, 0x60, 0x82.toByte()
        )
        val tsPayload = ByteArray(188) { idx -> if (idx == 0) 0x47.toByte() else (idx and 0xFF).toByte() }
        val combined = pngPrefix + tsPayload

        val unwrapped = AnantUnpng.unwrap(combined)
        assertNotNull(unwrapped)
        assertArrayEquals(tsPayload, unwrapped)
    }

    @Test
    fun unwrapReturnsNullForPlainPngOrNonPngBytes() {
        val plainPng = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            0x00, 0x00, 0x00, 0x00,
            'I'.code.toByte(), 'E'.code.toByte(), 'N'.code.toByte(), 'D'.code.toByte(),
            0xAE.toByte(), 0x42, 0x60, 0x82.toByte()
        )
        assertNull(AnantUnpng.unwrap(plainPng))

        val plainTs = byteArrayOf(0x47, 0x40, 0x00, 0x10)
        assertNull(AnantUnpng.unwrap(plainTs))
    }
}
