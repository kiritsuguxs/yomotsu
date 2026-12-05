package eu.kanade.presentation.theme.colorscheme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * Colors for Lavender theme
 * Color scheme by Osyx
 *
 * Key colors:
 * Primary #A177FF
 * Secondary #A177FF
 * Tertiary #5E25E1
 * Neutral #111129
 */
internal object LavenderColorScheme : BaseColorScheme() {

    override val darkScheme = darkColorScheme(
        primary = Color(0xFFA177FF),
        onPrimary = Color(0xFF3D0090),
        primaryContainer = Color(0xFFA177FF),
        onPrimaryContainer = Color(0xFFFFFFFF),
        secondary = Color(0xFFC2A6FF), // Unread badge
        onSecondary = Color(0xFF2D155C), // Unread badge text
        secondaryContainer = Color(0xFF4B2F7E), // Navigation bar selector pill & progress indicator (remaining)
        onSecondaryContainer = Color(0xFFE9DDFF), // Navigation bar selected icon
        tertiary = Color(0xFF8FC9FF), // Downloaded badge
        onTertiary = Color(0xFF102D4A), // Downloaded badge text
        tertiaryContainer = Color(0xFF244F78),
        onTertiaryContainer = Color(0xFFD8EFFF),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        background = Color(0xFF111129),
        onBackground = Color(0xFFE7E0EC),
        surface = Color(0xFF111129),
        onSurface = Color(0xFFE7E0EC),
        surfaceVariant = Color(0xFF3D2F6B), // Navigation bar background (ThemePrefWidget)
        onSurfaceVariant = Color(0xFFCBC3D6),
        outline = Color(0xFF958E9F),
        outlineVariant = Color(0xFF4A4453),
        scrim = Color(0xFF000000),
        inverseSurface = Color(0xFFE7E0EC),
        inverseOnSurface = Color(0xFF322F38),
        inversePrimary = Color(0xFF6D41C8),
        surfaceDim = Color(0xFF111129),
        surfaceBright = Color(0xFF3B3841),
        surfaceContainerLowest = Color(0xFF15132d),
        surfaceContainerLow = Color(0xFF171531),
        surfaceContainer = Color(0xFF1D193B), // Navigation bar background
        surfaceContainerHigh = Color(0xFF241f41),
        surfaceContainerHighest = Color(0xFF282446),
    )

    override val lightScheme = lightColorScheme(
        primary = Color(0xFF6D41C8),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFF7B46AF),
        onPrimaryContainer = Color(0xFF130038),
        secondary = Color(0xFF6644B5), // Unread badge
        onSecondary = Color(0xFFFFFFFF), // Unread badge text
        secondaryContainer = Color(0xFFEADFFF), // Navigation bar selector pill & progress indicator (remaining)
        onSecondaryContainer = Color(0xFF2B145C), // Navigation bar selector icon
        tertiary = Color(0xFF3C6698), // Downloaded badge
        onTertiary = Color(0xFFFFFFFF), // Downloaded badge text
        tertiaryContainer = Color(0xFFDDEBFF),
        onTertiaryContainer = Color(0xFF112942),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        background = Color(0xFFEDE2FF),
        onBackground = Color(0xFF1D1A22),
        surface = Color(0xFFEDE2FF),
        onSurface = Color(0xFF1D1A22),
        surfaceVariant = Color(0xFFE4D5F8), // Navigation bar background (ThemePrefWidget)
        onSurfaceVariant = Color(0xFF4A4453),
        outline = Color(0xFF7B7485),
        outlineVariant = Color(0xFFCBC3D6),
        scrim = Color(0xFF000000),
        inverseSurface = Color(0xFF322F38),
        inverseOnSurface = Color(0xFFF5EEFA),
        inversePrimary = Color(0xFFA177FF),
        surfaceDim = Color(0xFFDED7E3),
        surfaceBright = Color(0xFFEDE2FF),
        surfaceContainerLowest = Color(0xFFDACCEC),
        surfaceContainerLow = Color(0xFFDED0F1),
        surfaceContainer = Color(0xFFE4D5F8), // Navigation bar background
        surfaceContainerHigh = Color(0xFFEADCFD),
        surfaceContainerHighest = Color(0xFFEEE2FF),
    )
}
