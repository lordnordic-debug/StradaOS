package com.stradaos.launcher

import org.junit.Assert.assertEquals
import org.junit.Test

/** Characterization tests for the SAE J2012 fault-code family text. */
class DtcInfoTest {
    @Test
    fun explainsTheSystemFromTheCodeShape() {
        assertEquals("Motor: encendido y fallas de encendido", DtcInfo.system("P0301"))
        assertEquals(
            "Motor: mezcla de aire y combustible · código propio de la marca",
            DtcInfo.system("P1234")
        )
        assertEquals("Carrocería (airbag, cinturones, luces, cierre…)", DtcInfo.system("B0001"))
        assertEquals("Chasis (frenos ABS, dirección, suspensión, 4x4)", DtcInfo.system("C0035"))
        assertEquals("Comunicación entre computadores del auto", DtcInfo.system("U0100"))
    }

    @Test
    fun rejectsTooShortCodes() {
        assertEquals("", DtcInfo.system("P03"))
    }
}
