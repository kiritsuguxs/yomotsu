package eu.kanade.presentation.theme.colorscheme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

internal object TwilightColorScheme : BaseColorScheme() {
    override val darkScheme = darkColorScheme(
        primary = Color(0xFFFF79C6),
        onPrimary = Color(0xFF282A36),
        primaryContainer = Color(0xFFFF79C6),
        onPrimaryContainer = Color(0xFF282A36),
        inversePrimary = Color(0xFFBD93F9),
        secondary = Color(0xFFBD93F9),
        onSecondary = Color(0xFF282A36),
        secondaryContainer = Color(0xFF4C316F),
        onSecondaryContainer = Color(0xFFF3E8FF),
        tertiary = Color(0xFF8BE9FD),
        onTertiary = Color(0xFF102C34),
        tertiaryContainer = Color(0xFF254957),
        onTertiaryContainer = Color(0xFFDDF9FF),
        background = Color(0xFF282A36),
        onBackground = Color(0xFFE0E0E0),
        surface = Color(0xFF282A36),
        onSurface = Color(0xFFE0E0E0),
        surfaceVariant = Color(0xFF1E1E1E),
        onSurfaceVariant = Color(0xFFE0E0E0),
        surfaceTint = Color(0xFFFF79C6),
        inverseSurface = Color(0xFFE0E0E0),
        inverseOnSurface = Color(0xFF282A36),
        outline = Color(0xFF757575),
        surfaceContainerLowest = Color(0xFF000000),
        surfaceContainerLow = Color(0xFF121212),
        surfaceContainer = Color(0xFF1E1E1E),
        surfaceContainerHigh = Color(0xFF2C2C2C),
        surfaceContainerHighest = Color(0xFF383838),
    )

    override val lightScheme = lightColorScheme(
        primary = Color(0xFF7045A5),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFF1DDFF),
        onPrimaryContainer = Color(0xFF291644),
        inversePrimary = Color(0xFFFF79C6),
        secondary = Color(0xFFA3387C),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFFFD8EE),
        onSecondaryContainer = Color(0xFF3D0023),
        tertiary = Color(0xFF006779),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFC4F4FA),
        onTertiaryContainer = Color(0xFF001F28),
        background = Color(0xFFF8F8F2),
        onBackground = Color(0xFF212121),
        surface = Color(0xFFFFFFFF),
        onSurface = Color(0xFF212121),
        surfaceVariant = Color(0xFFEEEEEE),
        onSurfaceVariant = Color(0xFF424242),
        surfaceTint = Color(0xFFBD93F9),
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
