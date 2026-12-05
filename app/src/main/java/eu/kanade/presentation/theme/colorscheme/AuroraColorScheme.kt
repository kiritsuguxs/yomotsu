package eu.kanade.presentation.theme.colorscheme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/** A cool palette with violet, cyan, and mint accents. */
internal object AuroraColorScheme : BaseColorScheme() {
    override val darkScheme = darkColorScheme(
        primary = Color(0xFFB9A5FF),
        onPrimary = Color(0xFF2C186B),
        primaryContainer = Color(0xFF40336E),
        onPrimaryContainer = Color(0xFFE9DDFF),
        inversePrimary = Color(0xFF7053D0),
        secondary = Color(0xFF51DACB),
        onSecondary = Color(0xFF003731),
        secondaryContainer = Color(0xFF075A54),
        onSecondaryContainer = Color(0xFFB6FFF3),
        tertiary = Color(0xFF79C8FF),
        onTertiary = Color(0xFF003451),
        tertiaryContainer = Color(0xFF074A70),
        onTertiaryContainer = Color(0xFFC8E8FF),
        background = Color(0xFF08131D),
        onBackground = Color(0xFFE6F3F5),
        surface = Color(0xFF08131D),
        onSurface = Color(0xFFE6F3F5),
        surfaceVariant = Color(0xFF172936),
        onSurfaceVariant = Color(0xFFC3D5DB),
        outline = Color(0xFF81969E),
        surfaceContainerLowest = Color(0xFF06101A),
        surfaceContainerLow = Color(0xFF0E1C27),
        surfaceContainer = Color(0xFF14232F),
        surfaceContainerHigh = Color(0xFF1C2D39),
        surfaceContainerHighest = Color(0xFF243744),
    )

    override val lightScheme = lightColorScheme(
        primary = Color(0xFF5540B4),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFE9DDFF),
        onPrimaryContainer = Color(0xFF1B0B58),
        inversePrimary = Color(0xFFB9A5FF),
        secondary = Color(0xFF006B63),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFB6FFF3),
        onSecondaryContainer = Color(0xFF00201C),
        tertiary = Color(0xFF006397),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFC8E8FF),
        onTertiaryContainer = Color(0xFF001E30),
        background = Color(0xFFF7FAFC),
        onBackground = Color(0xFF141D24),
        surface = Color(0xFFF7FAFC),
        onSurface = Color(0xFF141D24),
        surfaceVariant = Color(0xFFE3EDF1),
        onSurfaceVariant = Color(0xFF3E4D54),
        outline = Color(0xFF718087),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color(0xFFF4F8FA),
        surfaceContainer = Color(0xFFEFF4F7),
        surfaceContainerHigh = Color(0xFFE8F0F3),
        surfaceContainerHighest = Color(0xFFE1E9ED),
    )
}
