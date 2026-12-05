package eu.kanade.presentation.theme.colorscheme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/** A warm palette with coral, amber, and violet accents. */
internal object SunsetColorScheme : BaseColorScheme() {
    override val darkScheme = darkColorScheme(
        primary = Color(0xFFFF8C9B),
        onPrimary = Color(0xFF5A001A),
        primaryContainer = Color(0xFF79253B),
        onPrimaryContainer = Color(0xFFFFD9DE),
        inversePrimary = Color(0xFFB3264B),
        secondary = Color(0xFFFFD27D),
        onSecondary = Color(0xFF432B00),
        secondaryContainer = Color(0xFF654400),
        onSecondaryContainer = Color(0xFFFFE5B0),
        tertiary = Color(0xFFD9ACFF),
        onTertiary = Color(0xFF431F61),
        tertiaryContainer = Color(0xFF603B7C),
        onTertiaryContainer = Color(0xFFF1DAFF),
        background = Color(0xFF1B1015),
        onBackground = Color(0xFFFFECEF),
        surface = Color(0xFF1B1015),
        onSurface = Color(0xFFFFECEF),
        surfaceVariant = Color(0xFF38242B),
        onSurfaceVariant = Color(0xFFE7C9D0),
        outline = Color(0xFFAA858D),
        surfaceContainerLowest = Color(0xFF160C11),
        surfaceContainerLow = Color(0xFF24151B),
        surfaceContainer = Color(0xFF2C1A20),
        surfaceContainerHigh = Color(0xFF352127),
        surfaceContainerHighest = Color(0xFF3E282F),
    )

    override val lightScheme = lightColorScheme(
        primary = Color(0xFFB3264B),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFFFD9DE),
        onPrimaryContainer = Color(0xFF3E0010),
        inversePrimary = Color(0xFFFF8C9B),
        secondary = Color(0xFF805500),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFFFE5B0),
        onSecondaryContainer = Color(0xFF281900),
        tertiary = Color(0xFF6941A5),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFF1DAFF),
        onTertiaryContainer = Color(0xFF26004A),
        background = Color(0xFFFFF8F7),
        onBackground = Color(0xFF24171A),
        surface = Color(0xFFFFF8F7),
        onSurface = Color(0xFF24171A),
        surfaceVariant = Color(0xFFF2E3E5),
        onSurfaceVariant = Color(0xFF514145),
        outline = Color(0xFF837276),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color(0xFFFFF4F2),
        surfaceContainer = Color(0xFFFFEFED),
        surfaceContainerHigh = Color(0xFFF9E8E7),
        surfaceContainerHighest = Color(0xFFF2E1E0),
    )
}
