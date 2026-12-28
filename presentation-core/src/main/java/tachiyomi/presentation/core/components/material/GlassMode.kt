package tachiyomi.presentation.core.components.material

import androidx.compose.runtime.staticCompositionLocalOf

enum class GlassMode {
    OFF,
    LIGHT,
    FULL,
    ;

    companion object {
        fun fromPreference(raw: String, legacyEnabled: Boolean): GlassMode {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
                ?: if (legacyEnabled) FULL else OFF
        }
    }
}

fun resolveEffectiveGlassMode(
    configured: GlassMode,
    isTablet: Boolean,
    isPowerSaving: Boolean,
    apiLevel: Int,
): GlassMode {
    return when (configured) {
        GlassMode.OFF -> GlassMode.OFF
        GlassMode.LIGHT -> GlassMode.LIGHT
        GlassMode.FULL -> if (isTablet || isPowerSaving || apiLevel < 31) GlassMode.LIGHT else GlassMode.FULL
    }
}

val LocalGlassMode = staticCompositionLocalOf { GlassMode.OFF }
