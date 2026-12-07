package com.stradaos.launcher

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

/** Characterization tests for the language-independent formatting helpers. */
class I18nTest {
    @After
    fun reset() {
        I18n.lang = "es"
        I18n.loc = Locale("es", "CO")
        I18n.num = I18n.loc
    }

    @Test
    fun datePatternsPerLanguage() {
        I18n.lang = "es"
        assertEquals("EEEE, d 'de' MMMM", I18n.datePattern())
        I18n.lang = "en"
        assertEquals("EEEE, MMMM d", I18n.datePattern())
        I18n.lang = "it"
        assertEquals("EEEE d MMMM", I18n.datePattern())
        I18n.lang = "de"
        assertEquals("EEEE, d. MMMM", I18n.datePattern())
        I18n.lang = "ar"
        assertEquals("EEEE، d MMMM", I18n.datePattern())
        I18n.lang = "zh"
        assertEquals("EEEE, M月d日", I18n.datePattern())
        I18n.lang = "hu"
        assertEquals("MMMM d., EEEE", I18n.datePattern())
        I18n.lang = "ru"
        assertEquals("EEEE, d MMMM", I18n.datePattern())
    }

    @Test
    fun integerUsesTheNumberLocale() {
        I18n.num = Locale.US
        assertEquals("1,234", I18n.integer(1234))
        I18n.num = Locale("es", "CO")
        assertEquals("1.234", I18n.integer(1234))
    }

    @Test
    fun spanishReturnsTextUntranslated() {
        I18n.lang = "es"
        assertEquals("Hola", I18n.t("Hola"))
        assertEquals("Guardado: x", I18n.f("Guardado: %s", "x"))
        assertEquals("a\nb", I18n.lines("a\nb"))
    }
}
