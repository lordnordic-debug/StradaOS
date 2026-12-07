package com.stradaos.launcher

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream

/** Characterization tests for the StradaOS Link wire format. */
class LinkTest {
    private fun hex(s: String): ByteArray {
        val clean = s.replace(" ", "")
        return ByteArray(clean.length / 2) {
            ((Character.digit(clean[it * 2], 16) shl 4) or Character.digit(clean[it * 2 + 1], 16)).toByte()
        }
    }

    private fun hexOf(b: ByteArray): String = b.joinToString("") { "%02x".format(it.toInt() and 0xff) }

    @Test
    fun integersRoundTripBigEndian() {
        assertArrayEquals(hex("1234abcd"), Link.u16pair(0x1234, 0xABCD))
        assertEquals(0x1234, Link.u16(hex("1234"), 0))
        assertEquals(0x12345678, Link.u32(hex("12345678"), 0))
        assertArrayEquals(hex("12345678"), Link.u32(0x12345678))
        assertEquals(0x0102030405060708L, Link.u64(hex("0102030405060708"), 0))
    }

    @Test
    fun utfStringsRoundTrip() {
        val out = ByteArrayOutputStream()
        Link.utf(out, "á")
        assertArrayEquals(hex("0002c3a1"), out.toByteArray())

        val bytes = out.toByteArray()
        val pos = intArrayOf(0)
        assertEquals("á", Link.utf(bytes, pos))
        assertEquals(bytes.size, pos[0])
    }

    @Test
    fun utfTruncatesAt400Bytes() {
        val out = ByteArrayOutputStream()
        Link.utf(out, "x".repeat(500))
        val bytes = out.toByteArray()
        assertEquals(402, bytes.size)
        assertEquals(400, Link.u16(bytes, 0))
    }

    @Test
    fun messagesRoundTrip() {
        val out = ByteArrayOutputStream()
        Link.write(out, Link.FRAME, byteArrayOf(1, 2, 3))

        val msg = Link.read(DataInputStream(ByteArrayInputStream(out.toByteArray())))
        assertEquals(Link.FRAME, msg.type)
        assertArrayEquals(byteArrayOf(1, 2, 3), msg.data)
    }

    @Test
    fun splitCsdSeparatesSpsAndPps() {
        val annex = hex(
            "0000000109f0" +
                "000000016742001ef40a0cc8" +
                "0000000168ce3880"
        )
        val csd = Link.splitCsd(annex)
        assertEquals(2, csd.size)
        assertArrayEquals(hex("000000016742001ef40a0cc8"), csd[0])
        assertArrayEquals(hex("0000000168ce3880"), csd[1])
    }

    @Test
    fun splitCsdReturnsNullWhenMissing() {
        val csd = Link.splitCsd(hex("0000000109f0"))
        assertEquals(null, csd[0])
        assertEquals(null, csd[1])
    }
}
