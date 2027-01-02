package eu.kanade.presentation.theme

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import tachiyomi.presentation.core.util.collectAsState
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.ktx.DynamicScheme
import com.materialkolor.toColorScheme
import eu.kanade.domain.ui.UiPreferences
import eu.kanade.domain.ui.model.AppTheme
import eu.kanade.presentation.theme.colorscheme.BaseColorScheme
import eu.kanade.presentation.theme.colorscheme.CatppuccinColorScheme
import eu.kanade.presentation.theme.colorscheme.GreenAppleColorScheme
import eu.kanade.presentation.theme.colorscheme.LavenderColorScheme
import eu.kanade.presentation.theme.colorscheme.MidnightDuskColorScheme
import eu.kanade.presentation.theme.colorscheme.MonetColorScheme
import eu.kanade.presentation.theme.colorscheme.MonochromeColorScheme
import eu.kanade.presentation.theme.colorscheme.NordColorScheme
import eu.kanade.presentation.theme.colorscheme.StrawberryColorScheme
import eu.kanade.presentation.theme.colorscheme.TachiyomiColorScheme
import eu.kanade.presentation.theme.colorscheme.TakoColorScheme
import eu.kanade.presentation.theme.colorscheme.TealTurqoiseColorScheme
import eu.kanade.presentation.theme.colorscheme.TidalWaveColorScheme
import eu.kanade.presentation.theme.colorscheme.TokyoNightColorScheme
import eu.kanade.presentation.theme.colorscheme.YinYangColorScheme
import eu.kanade.presentation.theme.colorscheme.YotsubaColorScheme
import eu.kanade.presentation.theme.colorscheme.OnyxColorScheme
import eu.kanade.presentation.theme.colorscheme.NeonColorScheme
import eu.kanade.presentation.theme.colorscheme.TwilightColorScheme
import eu.kanade.presentation.theme.colorscheme.OrchidColorScheme
import eu.kanade.presentation.theme.colorscheme.AutumnColorScheme
import eu.kanade.presentation.theme.colorscheme.PurpleColorScheme
import eu.kanade.presentation.theme.colorscheme.AuroraColorScheme
import eu.kanade.presentation.theme.colorscheme.SunsetColorScheme
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

@Composable
fun TachiyomiTheme(
    appTheme: AppTheme? = null,
    amoled: Boolean? = null,
    content: @Composable () -> Unit,
) {
    val uiPreferences = Injekt.get<UiPreferences>()
    val prefAppTheme by uiPreferences.appTheme.collectAsState()
    val prefAmoled by uiPreferences.themeDarkAmoled.collectAsState()
    ProvideGlassMode(uiPreferences = uiPreferences) {
        BaseTachiyomiTheme(
            appTheme = appTheme ?: prefAppTheme,
            isAmoled = amoled ?: prefAmoled,
            content = content,
        )
    }
}

/** Theme with dynamic seed color extracted from entry cover */
@Composable
fun TachiyomiTheme(
    seedColor: Color?,
    appTheme: AppTheme? = null,
    amoled: Boolean? = null,
    content: @Composable () -> Unit,
) {
    val uiPreferences = Injekt.get<UiPreferences>()
    val themeCoverBased by uiPreferences.themeCoverBased.collectAsState()
    val prefAppTheme by uiPreferences.appTheme.collectAsState()
    val prefAmoled by uiPreferences.themeDarkAmoled.collectAsState()
    val isDark = isSystemInDarkTheme()
    val isAmoled = amoled ?: prefAmoled

    ProvideGlassMode(uiPreferences = uiPreferences) {
        if (seedColor != null && themeCoverBased) {
            val colorScheme = remember(seedColor, isDark, isAmoled) {
                DynamicScheme(
                    seedColor = seedColor,
                    isDark = isDark,
                    specVersion = ColorSpec.SpecVersion.SPEC_2025,
                    style = PaletteStyle.Fidelity,
                ).toColorScheme(isAmoled = isAmoled)
            }
            MaterialExpressiveTheme(
                colorScheme = colorScheme,
                content = content,
            )
        } else {
            BaseTachiyomiTheme(
                appTheme = appTheme ?: prefAppTheme,
                isAmoled = isAmoled,
                content = content,
            )
        }
    }
}

@Composable
internal fun ProvideGlassMode(
    uiPreferences: UiPreferences = remember { Injekt.get() },
    content: @Composable () -> Unit,
) {
    val glassModePref by uiPreferences.glassMode.collectAsState()
    val legacyEnabled by uiPreferences.glassEnabled.collectAsState()
    val configured = tachiyomi.presentation.core.components.material.GlassMode.fromPreference(
        raw = glassModePref,
        legacyEnabled = legacyEnabled,
    )
    val effective = tachiyomi.presentation.core.components.material.resolveEffectiveGlassMode(
        configured = configured,
        isTablet = eu.kanade.presentation.util.isTabletUi(),
        isPowerSaving = powerSaving(),
        apiLevel = android.os.Build.VERSION.SDK_INT,
    )
    androidx.compose.runtime.CompositionLocalProvider(
        tachiyomi.presentation.core.components.material.LocalGlassMode provides effective,
        tachiyomi.presentation.core.components.material.LocalGlassEnabled provides
            (effective != tachiyomi.presentation.core.components.material.GlassMode.OFF),
        content = content,
    )
}

@Composable
fun TachiyomiPreviewTheme(
    appTheme: AppTheme = AppTheme.DEFAULT,
    isAmoled: Boolean = false,
    content: @Composable () -> Unit,
) = BaseTachiyomiTheme(appTheme, isAmoled, content)

@Composable
private fun BaseTachiyomiTheme(
    appTheme: AppTheme,
    isAmoled: Boolean,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val isDark = isSystemInDarkTheme()
    val palette = remember(appTheme, isDark, isAmoled) {
        getThemeColorScheme(context, appTheme, isDark, isAmoled)
    }
    MaterialExpressiveTheme(
        colorScheme = palette.copy(
            primary = androidx.compose.animation.animateColorAsState(palette.primary, androidx.compose.animation.core.tween(350)).value,
            primaryContainer = androidx.compose.animation.animateColorAsState(palette.primaryContainer, androidx.compose.animation.core.tween(350)).value,
            surface = androidx.compose.animation.animateColorAsState(palette.surface, androidx.compose.animation.core.tween(350)).value,
            background = androidx.compose.animation.animateColorAsState(palette.background, androidx.compose.animation.core.tween(350)).value,
        ),
        content = content,
    )
}

private fun getThemeColorScheme(
    context: Context,
    appTheme: AppTheme,
    isDark: Boolean,
    isAmoled: Boolean,
): ColorScheme {
    val colorScheme = if (appTheme == AppTheme.MONET) {
        MonetColorScheme(context)
    } else {
        colorSchemes.getOrDefault(appTheme, PurpleColorScheme)
    }
    return colorScheme.getColorScheme(
        isDark = isDark,
        isAmoled = isAmoled,
        overrideDarkSurfaceContainers = appTheme != AppTheme.MONET,
    )
}

private val colorSchemes: Map<AppTheme, BaseColorScheme> = mapOf(
    AppTheme.DEFAULT to PurpleColorScheme,
    AppTheme.CATPPUCCIN to CatppuccinColorScheme,
    AppTheme.TOKYONIGHT to TokyoNightColorScheme,
    AppTheme.GREEN_APPLE to GreenAppleColorScheme,
    AppTheme.LAVENDER to LavenderColorScheme,
    AppTheme.MIDNIGHT_DUSK to MidnightDuskColorScheme,
    AppTheme.MONOCHROME to MonochromeColorScheme,
    AppTheme.NORD to NordColorScheme,
    AppTheme.STRAWBERRY_DAIQUIRI to StrawberryColorScheme,
    AppTheme.TAKO to TakoColorScheme,
    AppTheme.TEALTURQUOISE to TealTurqoiseColorScheme,
    AppTheme.TIDAL_WAVE to TidalWaveColorScheme,
    AppTheme.YINYANG to YinYangColorScheme,
    AppTheme.YOTSUBA to YotsubaColorScheme,
    AppTheme.ONYX to OnyxColorScheme,
    AppTheme.NEON to NeonColorScheme,
    AppTheme.TWILIGHT to TwilightColorScheme,
    AppTheme.ORCHID to OrchidColorScheme,
    AppTheme.AUTUMN to AutumnColorScheme,
    AppTheme.PURPLE to TachiyomiColorScheme,
    AppTheme.AURORA to AuroraColorScheme,
    AppTheme.SUNSET to SunsetColorScheme,
)
