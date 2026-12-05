package eu.kanade.presentation.theme.colorscheme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/** A vivid, solid purple palette. */
internal object PurpleColorScheme : BaseColorScheme() {
    override val darkScheme = darkColorScheme(
        primary = Color(0xFF9D00FF),
        onPrimary = Color.White,
        primaryContainer = Color(0xFF4A007A),
        onPrimaryContainer = Color(0xFFF2DAFF),
        inversePrimary = Color(0xFFC77DFF),
        secondary = Color(0xFF9D00FF),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFF4A007A),
        onSecondaryContainer = Color(0xFFF2DAFF),
        tertiary = Color(0xFFC77DFF),
        onTertiary = Color(0xFF30004D),
        tertiaryContainer = Color(0xFF4A007A),
        onTertiaryContainer = Color(0xFFF2DAFF),
        background = Color(0xFF100719),
        onBackground = Color(0xFFF3EAF8),
        surface = Color(0xFF100719),
        onSurface = Color(0xFFF3EAF8),
        surfaceVariant = Color(0xFF2A1A37),
        onSurfaceVariant = Color(0xFFD6C3E2),
        outline = Color(0xFF9B8BA6),
        surfaceContainerLowest = Color(0xFF0D0614),
        surfaceContainerLow = Color(0xFF170B22),
        surfaceContainer = Color(0xFF1D0D2B),
        surfaceContainerHigh = Color(0xFF251137),
        surfaceContainerHighest = Color(0xFF2D1643),
    )

    override val lightScheme = lightColorScheme(
        primary = Color(0xFF7100B8),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFF0DCFF),
        onPrimaryContainer = Color(0xFF28003F),
        inversePrimary = Color(0xFF9D00FF),
        secondary = Color(0xFF7100B8),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFE8CCFF),
        onSecondaryContainer = Color(0xFF28003F),
        tertiary = Color(0xFF7C16C2),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFF4DFFF),
        onTertiaryContainer = Color(0xFF28003F),
        background = Color(0xFFFFFBFF),
        onBackground = Color(0xFF21152A),
        surface = Color(0xFFFFFBFF),
        onSurface = Color(0xFF21152A),
        surfaceVariant = Color(0xFFF1E7F7),
        onSurfaceVariant = Color(0xFF51445A),
        outline = Color(0xFF827589),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color(0xFFFCF7FF),
        surfaceContainer = Color(0xFFF7F0FC),
        surfaceContainerHigh = Color(0xFFF1E7F7),
        surfaceContainerHighest = Color(0xFFECE0F4),
    )
}
