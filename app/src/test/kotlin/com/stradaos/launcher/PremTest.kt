package com.stradaos.launcher

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Characterization tests for the pure part of the theme registry. */
class PremTest {
    @After
    fun resetTheme() {
        Prem.style = Aurora.ID
    }

    @Test
    fun knowsEveryShippedTheme() {
        for (id in Prem.IDS) assertTrue(id, Prem.known(id))
        assertFalse(Prem.known("nope"))
    }

    @Test
    fun onlyAuroraAndCobaltoAreFree() {
        assertTrue(Prem.free(Aurora.ID))
        assertTrue(Prem.free(Cobalto.ID))
        assertFalse(Prem.free(Faro.ID))
        assertEquals(5, Prem.paidCount())
    }

    @Test
    fun namesMatchTheStore() {
        assertEquals("Aurora", Prem.name(Aurora.ID))
        assertEquals("Cobalto", Prem.name(Cobalto.ID))
        assertEquals("Faro", Prem.name(Faro.ID))
        assertEquals("Carbono", Prem.name(Carbono.ID))
        assertEquals("Premium Cards", Prem.name(Cards.ID))
        assertEquals("Sport Cockpit", Prem.name(Cockpit.ID))
        assertEquals("Mirage Glass", Prem.name(Mirage.ID))
        assertEquals("Aurora", Prem.name("nope"))
    }

    @Test
    fun themeFamiliesAndMapOnly() {
        Prem.style = Faro.ID
        assertTrue(Prem.faro())
        assertTrue(Prem.faroFam())
        assertFalse(Prem.mapOnlyOk())

        Prem.style = Cards.ID
        assertTrue(Prem.faroFam())

        Prem.style = Mirage.ID
        assertTrue(Prem.mirage())
        assertFalse(Prem.faroFam())

        Prem.style = Aurora.ID
        assertTrue(Prem.mapOnlyOk())
        assertFalse(Prem.faroFam())
    }

    @Test
    fun bundleOffersTheTwoThemePackage() {
        Prem.forceBundle = false
        assertTrue(Prem.bundle())
        Prem.forceBundle = true
        assertTrue(Prem.bundle())
        Prem.forceBundle = false
    }
}
