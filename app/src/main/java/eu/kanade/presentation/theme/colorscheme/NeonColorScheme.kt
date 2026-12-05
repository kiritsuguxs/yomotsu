package eu.kanade.presentation.theme.colorscheme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

internal object NeonColorScheme : BaseColorScheme() {
    override val darkScheme = darkColorScheme(
        primary = Color(0xFF00FFFF),
        onPrimary = Color(0xFF000000),
        primaryContainer = Color(0xFF00FFFF),
        onPrimaryContainer = Color(0xFF000000),
        inversePrimary = Color(0xFF00BFFF),
        secondary = Color(0xFFFF62D5),
        onSecondary = Color(0xFF000000),
        secondaryContainer = Color(0xFF70205D),
        onSecondaryContainer = Color(0xFFFFD8F2),
        tertiary = Color(0xFFC9FF5F),
        onTertiary = Color(0xFF1B2A00),
        tertiaryContainer = Color(0xFF3A5610),
        onTertiaryContainer = Color(0xFFE9FFB9),
        background = Color(0xFF0A0A0A),
        onBackground = Color(0xFFE0E0E0),
        surface = Color(0xFF121212),
        onSurface = Color(0xFFE0E0E0),
        surfaceVariant = Color(0xFF1E1E1E),
        onSurfaceVariant = Color(0xFFE0E0E0),
        surfaceTint = Color(0xFF00FFFF),
        inverseSurface = Color(0xFFE0E0E0),
        inverseOnSurface = Color(0xFF121212),
        outline = Color(0xFF757575),
        surfaceContainerLowest = Color(0xFF000000),
        surfaceContainerLow = Color(0xFF121212),
        surfaceContainer = Color(0xFF1E1E1E),
        surfaceContainerHigh = Color(0xFF2C2C2C),
        surfaceContainerHighest = Color(0xFF383838),
    )

    override val lightScheme = lightColorScheme(
        primary = Color(0xFF006A88),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFC9F4FF),
        onPrimaryContainer = Color(0xFF001F29),
        inversePrimary = Color(0xFF00FFFF),
        secondary = Color(0xFFA00072),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFFFD7F2),
        onSecondaryContainer = Color(0xFF3C0029),
        tertiary = Color(0xFF477000),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFE4F3B9),
        onTertiaryContainer = Color(0xFF1B2A00),
        background = Color(0xFFFAFAFA),
        onBackground = Color(0xFF212121),
        surface = Color(0xFFFFFFFF),
        onSurface = Color(0xFF212121),
        surfaceVariant = Color(0xFFEEEEEE),
        onSurfaceVariant = Color(0xFF424242),
        surfaceTint = Color(0xFF00BFFF),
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
