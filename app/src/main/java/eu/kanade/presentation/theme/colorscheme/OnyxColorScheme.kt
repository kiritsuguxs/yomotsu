package eu.kanade.presentation.theme.colorscheme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

internal object OnyxColorScheme : BaseColorScheme() {
    override val darkScheme = darkColorScheme(
        primary = Color(0xFFAAAAAA),
        onPrimary = Color(0xFF000000),
        primaryContainer = Color(0xFFAAAAAA),
        onPrimaryContainer = Color(0xFF000000),
        inversePrimary = Color(0xFF444444),
        secondary = Color(0xFFD0D0D0),
        onSecondary = Color(0xFF000000),
        secondaryContainer = Color(0xFF3A3A3A),
        onSecondaryContainer = Color(0xFFF0F0F0),
        tertiary = Color(0xFF787878),
        onTertiary = Color(0xFF000000),
        tertiaryContainer = Color(0xFF525252),
        onTertiaryContainer = Color(0xFFF0F0F0),
        background = Color(0xFF000000),
        onBackground = Color(0xFFE0E0E0),
        surface = Color(0xFF000000),
        onSurface = Color(0xFFE0E0E0),
        surfaceVariant = Color(0xFF1E1E1E),
        onSurfaceVariant = Color(0xFFE0E0E0),
        surfaceTint = Color(0xFFAAAAAA),
        inverseSurface = Color(0xFFE0E0E0),
        inverseOnSurface = Color(0xFF000000),
        outline = Color(0xFF757575),
        surfaceContainerLowest = Color(0xFF000000),
        surfaceContainerLow = Color(0xFF121212),
        surfaceContainer = Color(0xFF1E1E1E),
        surfaceContainerHigh = Color(0xFF2C2C2C),
        surfaceContainerHighest = Color(0xFF383838),
    )

    override val lightScheme = lightColorScheme(
        primary = Color(0xFF444444),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFF444444),
        onPrimaryContainer = Color(0xFFFFFFFF),
        inversePrimary = Color(0xFFAAAAAA),
        secondary = Color(0xFF5A5A5A),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFE0E0E0),
        onSecondaryContainer = Color(0xFF111111),
        tertiary = Color(0xFF777777),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFEFEFEF),
        onTertiaryContainer = Color(0xFF222222),
        background = Color(0xFFF5F5F5),
        onBackground = Color(0xFF212121),
        surface = Color(0xFFFFFFFF),
        onSurface = Color(0xFF212121),
        surfaceVariant = Color(0xFFEEEEEE),
        onSurfaceVariant = Color(0xFF424242),
        surfaceTint = Color(0xFF444444),
        inverseSurface = Color(0xFF212121),
        inverseOnSurface = Color(0xFFFFFFFF),
        outline = Color(0xFFBDBDBD),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFFAFAFA),
        surfaceContainer = Color(0xFFF5F5F5),
        surfaceContainerHigh = Color(0xFFEEEEEE),
        surfaceContainerHighest = Color(0xFFE0E0E0),
    )
}
