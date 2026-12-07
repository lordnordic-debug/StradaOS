package com.stradaos.launcher

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure package-name matching used by MediaListener. */
class ProjectionTest {
    @Test
    fun recognisesTheHeadUnitApp() {
        assertTrue(Projection.isProjection(Main.PKG_HUR))
        assertTrue(Projection.isProjection("gb.xxy.hr"))
    }

    @Test
    fun recognisesProjectionKeywordsCaseInsensitively() {
        assertTrue(Projection.isProjection("com.zlink.phone"))
        assertTrue(Projection.isProjection("com.example.CarPlay"))
        assertTrue(Projection.isProjection("com.androidauto.client"))
        assertTrue(Projection.isProjection("org.autokit"))
    }

    @Test
    fun ignoresUnrelatedPackages() {
        assertFalse(Projection.isProjection("com.spotify.music"))
        assertFalse(Projection.isProjection("com.stradaos.launcher.debug"))
        assertFalse(Projection.isProjection(null))
    }
}
