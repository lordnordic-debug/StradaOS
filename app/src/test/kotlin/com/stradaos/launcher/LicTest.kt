package com.stradaos.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Characterization tests for the STRD licence code helpers. */
class LicTest {
    @Test
    fun normalisesDashesPrefixAndLookalikes() {
        assertEquals("ABCDEFGH", Lic.normCode("strd-abcd-efgh"))
        assertEquals("00001111", Lic.normCode("STRD-0000-1111"))
        assertEquals("00111111", Lic.normCode("STRD-OOIILL11"))
        assertEquals("ABC0DEF1", Lic.normCode("STRD-ABCO-DEFL"))
        // I and L become 1 before the Crockford alphabet check.
        assertEquals("ABCDEFG1", Lic.normCode("STRD-ABCD-EFGI"))
    }

    @Test
    fun rejectsInvalidCodes() {
        assertNull(Lic.normCode(null))
        assertNull(Lic.normCode("ABC"))
        assertNull(Lic.normCode("STRD-ABCD-EFGU"))
        assertNull(Lic.normCode("STRD-ABCD-EFG0-EXTRA"))
    }

    @Test
    fun hexUsesLowercaseAndUnsignedBytes() {
        assertEquals("00017fff", Lic.hex(byteArrayOf(0, 1, 0x7f, -1)))
        assertEquals("", Lic.hex(ByteArray(0)))
    }

    @Test
    fun crockfordBase32MatchesTheJavaOutput() {
        assertEquals("04HM", Lic.b32(byteArrayOf(0x01, 0x23, 0x45), 4))
        assertEquals("000", Lic.b32(byteArrayOf(0, 0), 3))
    }

    @Test
    fun licenceFileNameIsStable() {
        assertEquals("69aa1c72b04fe34baf43932ac519820b.txt", Lic.fileName("abc", "ABCDEFGH"))
        assertEquals("ab4cdbe2eefcf599eea11036c6453b1c.txt", Lic.fileName("1234", "00001111"))
    }
}
