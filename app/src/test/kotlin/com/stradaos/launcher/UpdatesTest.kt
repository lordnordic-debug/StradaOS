package com.stradaos.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Characterization tests for version comparison and release-note cleaning. */
class UpdatesTest {
    @Test
    fun comparesNumericPartsNotLexicographically() {
        assertTrue(Updates.compare("2.10.1", "2.9") > 0)
        assertTrue(Updates.compare("2.9", "2.10.1") < 0)
        assertEquals(0, Updates.compare("2.47", "2.47.0"))
        assertEquals(0, Updates.compare("v2.47.0", "2.47"))
        assertTrue(Updates.compare("3", "2.99.99") > 0)
    }

    @Test
    fun cleanKeepsFromTheFirstDigit() {
        assertEquals("2.47.0", Updates.clean("v2.47.0"))
        assertEquals("2.1", Updates.clean("release-2.1"))
        assertEquals("", Updates.clean("abc"))
    }

    @Test
    fun safeVersionRejectsSuffixes() {
        assertEquals("2.11.1", Updates.safeVersion("v2.11.1"))
        assertThrows(Exception::class.java) { Updates.safeVersion("2.11.1-beta") }
        assertThrows(Exception::class.java) { Updates.safeVersion("release") }
    }

    @Test
    fun plainStripsMarkdown() {
        assertEquals(
            "Title\n• item\nbold link",
            Updates.plain("## Title\n- item\n**bold** [link](http://x)")
        )
        assertEquals("text", Updates.plain("![img](x.png) text"))
    }

    @Test
    fun trustedDonateOnlyAcceptsKnownHosts() {
        assertTrue(Updates.trustedDonate("https://ko-fi.com/stradaos"))
        assertTrue(Updates.trustedDonate("https://github.com/sponsors/lordnordic-debug"))
        assertTrue(Updates.trustedDonate("https://www.paypal.com/donate"))
        assertTrue(Updates.trustedDonate(Updates.REPO_URL))
        assertFalse(Updates.trustedDonate("https://example.com/donate"))
        assertFalse(Updates.trustedDonate(null))
    }
}
