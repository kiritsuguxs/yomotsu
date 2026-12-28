package eu.kanade.presentation.theme

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import tachiyomi.presentation.core.components.material.GlassMode
import tachiyomi.presentation.core.components.material.resolveEffectiveGlassMode

class GlassModeTest {

    @Test
    fun `fromPreference falls back to legacy glassEnabled when preference is blank or unknown`() {
        assertEquals(GlassMode.FULL, GlassMode.fromPreference("", legacyEnabled = true))
        assertEquals(GlassMode.OFF, GlassMode.fromPreference("", legacyEnabled = false))
        assertEquals(GlassMode.FULL, GlassMode.fromPreference("UNKNOWN", legacyEnabled = true))
        assertEquals(GlassMode.LIGHT, GlassMode.fromPreference("LIGHT", legacyEnabled = false))
        assertEquals(GlassMode.OFF, GlassMode.fromPreference("OFF", legacyEnabled = true))
    }

    @Test
    fun `resolveEffectiveGlassMode downgrades FULL to LIGHT on tablet, battery saver, or API below 31`() {
        assertEquals(
            GlassMode.FULL,
            resolveEffectiveGlassMode(GlassMode.FULL, isTablet = false, isPowerSaving = false, apiLevel = 31),
        )
        assertEquals(
            GlassMode.LIGHT,
            resolveEffectiveGlassMode(GlassMode.FULL, isTablet = true, isPowerSaving = false, apiLevel = 34),
        )
        assertEquals(
            GlassMode.LIGHT,
            resolveEffectiveGlassMode(GlassMode.FULL, isTablet = false, isPowerSaving = true, apiLevel = 34),
        )
        assertEquals(
            GlassMode.LIGHT,
            resolveEffectiveGlassMode(GlassMode.FULL, isTablet = false, isPowerSaving = false, apiLevel = 30),
        )
    }

    @Test
    fun `resolveEffectiveGlassMode preserves OFF and LIGHT regardless of device conditions`() {
        assertEquals(
            GlassMode.OFF,
            resolveEffectiveGlassMode(GlassMode.OFF, isTablet = false, isPowerSaving = false, apiLevel = 34),
        )
        assertEquals(
            GlassMode.LIGHT,
            resolveEffectiveGlassMode(GlassMode.LIGHT, isTablet = false, isPowerSaving = false, apiLevel = 34),
        )
    }
}
