package com.stradaos.launcher

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Characterization tests for the OBD-II PID decoder and multi-PID response splitter. */
class ElmTest {
    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    @Test
    fun onlyKnownPidsCanBeGrouped() {
        assertTrue(Elm.groupable(0x0C))
        assertTrue(Elm.groupable(0x5E))
        assertFalse(Elm.groupable(0x00))
        assertFalse(Elm.groupable(0x60))
        assertFalse(Elm.groupable(-1))
    }

    @Test
    fun decodesUnsignedAndOffsetPids() {
        assertEquals(100.0f, Elm.value(0x04, bytes(0xFF))!!, 0.0001f)
        assertEquals(83.0f, Elm.value(0x05, bytes(123))!!, 0.0001f)
        assertEquals(50.0f, Elm.value(0x0D, bytes(50))!!, 0.0001f)
        assertEquals(255.0f, Elm.value(0x0B, bytes(0xFF))!!, 0.0001f)
        assertEquals(0.0f, Elm.value(0x0E, bytes(0x80))!!, 0.0001f)
    }

    @Test
    fun decodesTwoBytePids() {
        assertEquals(1726.0f, Elm.value(0x0C, bytes(0x1A, 0xF8))!!, 0.0001f)
        assertEquals(2.56f, Elm.value(0x10, bytes(0x01, 0x00))!!, 0.0001f)
        assertEquals(12.345f, Elm.value(0x42, bytes(0x30, 0x39))!!, 0.0001f)
        assertEquals(258.0f, Elm.value(0x1F, bytes(0x01, 0x02))!!, 0.0001f)
        assertEquals(1.0f, Elm.value(0x44, bytes(0x80, 0x00))!!, 0.0001f)
    }

    @Test
    fun decodesTheFourByteOdometer() {
        assertEquals(10000.0f, Elm.value(0xA6, bytes(0x00, 0x01, 0x86, 0xA0))!!, 0.0001f)
        assertNull(Elm.value(0xA6, bytes(0x00, 0x01)))
    }

    @Test
    fun unknownPidsAreNotShown() {
        assertNull(Elm.value(0x99, bytes(1, 2)))
        assertNull(Elm.value(0x0C, ByteArray(0)))
        assertNull(Elm.value(0x0C, null))
    }

    @Test
    fun splitsAMultiPidResponse() {
        val m = Elm.multiData("41 0C 1A F8 0D 32", intArrayOf(0x0C, 0x0D))
        assertEquals(2, m.size)
        assertArrayEquals(bytes(0x1A, 0xF8), m[0x0C])
        assertArrayEquals(bytes(0x32), m[0x0D])
    }

    @Test
    fun joinsCanFramesBeforeSplitting() {
        val m = Elm.multiData("00E\n0:410C1AF8\n1:0D320000", intArrayOf(0x0C, 0x0D))
        assertArrayEquals(bytes(0x1A, 0xF8), m[0x0C])
        assertArrayEquals(bytes(0x32), m[0x0D])
    }
}
