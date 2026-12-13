package me.rerere.rikkahub.ui.theme.presets

import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import me.rerere.rikkahub.R
import me.rerere.rikkahub.ui.theme.PresetTheme

const val STUDIO_THEME_ID = "studio"

val StudioThemePreset = PresetTheme(
    id = STUDIO_THEME_ID,
    name = { Text(stringResource(R.string.studio_theme)) },
    standardLight = lightColorScheme(
        primary = Color(0xFF526B55),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFDCE8D9),
        onPrimaryContainer = Color(0xFF233B28),
        inversePrimary = Color(0xFFB8D0B5),
        secondary = Color(0xFF5F665A),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFE4E7DE),
        onSecondaryContainer = Color(0xFF343A31),
        tertiary = Color(0xFF8B6547),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFF0E1D2),
        onTertiaryContainer = Color(0xFF563A25),
        background = Color(0xFFF5F2E9),
        onBackground = Color(0xFF252922),
        surface = Color(0xFFF5F2E9),
        onSurface = Color(0xFF252922),
        surfaceTint = Color(0xFF526B55),
        surfaceVariant = Color(0xFFE7E4D9),
        onSurfaceVariant = Color(0xFF5F665A),
        surfaceDim = Color(0xFFDDDAD0),
        surfaceBright = Color(0xFFFFFEF8),
        surfaceContainerLowest = Color(0xFFFFFEF8),
        surfaceContainerLow = Color(0xFFFAF8F1),
        surfaceContainer = Color(0xFFEFEDE3),
        surfaceContainerHigh = Color(0xFFE8E6DB),
        surfaceContainerHighest = Color(0xFFDEDDD2),
        inverseSurface = Color(0xFF292E28),
        inverseOnSurface = Color(0xFFF3F1E9),
        outline = Color(0xFF767B70),
        outlineVariant = Color(0xFFCDCEC2),
    ),
    standardDark = darkColorScheme(
        primary = Color(0xFFB8D0B5),
        onPrimary = Color(0xFF243B28),
        primaryContainer = Color(0xFF3A5140),
        onPrimaryContainer = Color(0xFFDCE8D9),
        inversePrimary = Color(0xFF526B55),
        secondary = Color(0xFFC2C9BB),
        onSecondary = Color(0xFF2E352D),
        secondaryContainer = Color(0xFF3D443B),
        onSecondaryContainer = Color(0xFFE0E5DA),
        tertiary = Color(0xFFD9B99C),
        onTertiary = Color(0xFF402A19),
        tertiaryContainer = Color(0xFF604631),
        onTertiaryContainer = Color(0xFFF2DDC9),
        background = Color(0xFF191C18),
        onBackground = Color(0xFFE7E8DE),
        surface = Color(0xFF191C18),
        onSurface = Color(0xFFE7E8DE),
        surfaceTint = Color(0xFFB8D0B5),
        surfaceVariant = Color(0xFF343A33),
        onSurfaceVariant = Color(0xFFC1C7BA),
        surfaceDim = Color(0xFF151814),
        surfaceBright = Color(0xFF383D35),
        surfaceContainerLowest = Color(0xFF111410),
        surfaceContainerLow = Color(0xFF20241F),
        surfaceContainer = Color(0xFF252A24),
        surfaceContainerHigh = Color(0xFF2F342D),
        surfaceContainerHighest = Color(0xFF393E37),
        inverseSurface = Color(0xFFE7E8DE),
        inverseOnSurface = Color(0xFF292E28),
        outline = Color(0xFF92998F),
        outlineVariant = Color(0xFF41473F),
    ),
)
