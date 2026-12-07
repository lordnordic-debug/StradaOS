package com.stradaos.launcher

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Characterization tests for the H.264 SPS rewriter. The golden bytes were produced by the original
 * Java implementation before the Kotlin conversion, so any change in behaviour fails here.
 */
class SpsTest {
    private fun hex(s: String): ByteArray {
        val clean = s.replace(" ", "")
        require(clean.length % 2 == 0)
        return ByteArray(clean.length / 2) {
            ((Character.digit(clean[it * 2], 16) shl 4) or Character.digit(clean[it * 2 + 1], 16)).toByte()
        }
    }

    @Test
    fun baselineSpsGetsLowLatencyRestriction() {
        val input = hex("00000001 6742001e f40a0cc8")
        val expected = hex("00000001 6742001e f40a0cd0 0da08042a0")

        assertArrayEquals(expected, Sps.lowLatency(input))
    }

    @Test
    fun rewritingIsIdempotent() {
        val once = Sps.lowLatency(hex("00000001 6742001e f40a0cc8"))!!
        assertArrayEquals(once, Sps.lowLatency(once))
    }

    @Test
    fun nonSpsReturnsNull() {
        assertNull(Sps.lowLatency(hex("000001 68010203")))
        assertNull(Sps.lowLatency(null))
    }

    @Test
    fun annexBOnlyRewritesTheSps() {
        val annex = hex(
            "00000001 09f0" +
                "00000001 6742001e f40a0cc8" +
                "00000001 68ce3880"
        )
        val expected = hex(
            "00000001 09f0" +
                "00000001 6742001e f40a0cd0 0da08042a0" +
                "00000001 68ce3880"
        )

        assertArrayEquals(expected, Sps.fixAnnexB(annex, 0, annex.size))
    }

    @Test
    fun escapeAndUnescapeAreInverse() {
        val raw = hex("00000000 01000003 000004")
        val escaped = Sps.escape(raw)
        assertArrayEquals(raw, Sps.unescape(escaped, 0, escaped.size))
    }
}
