package me.rerere.rikkahub.ui.theme.presets

import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import me.rerere.rikkahub.R
import me.rerere.rikkahub.ui.theme.PresetTheme

const val LUZZY_THEME_ID = "luzzy"

/**
 * LuzzyRi 默认主题：暖灰底色、蓝灰主色，豆沙与青绿作点缀。
 * 字体仍由 Typography 提供，不在此处覆盖。
 */
val LuzzyThemePreset = PresetTheme(
    id = LUZZY_THEME_ID,
    name = { Text(stringResource(R.string.luzzy_theme)) },
    standardLight = lightColorScheme(
        primary = Color(0xFF4E5D78),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFDCE4F1),
        onPrimaryContainer = Color(0xFF1C2A42),
        inversePrimary = Color(0xFFB8C6E0),
        secondary = Color(0xFF8C6377),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFF2DCE7),
        onSecondaryContainer = Color(0xFF39212F),
        tertiary = Color(0xFF557C72),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFD8EEE7),
        onTertiaryContainer = Color(0xFF15382F),
        background = Color(0xFFF7F6F3),
        onBackground = Color(0xFF20242B),
        surface = Color(0xFFF7F6F3),
        onSurface = Color(0xFF20242B),
        surfaceTint = Color(0xFF4E5D78),
        surfaceVariant = Color(0xFFEAE9E5),
        onSurfaceVariant = Color(0xFF565B63),
        surfaceDim = Color(0xFFDDDCD7),
        surfaceBright = Color(0xFFFDFCF9),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFFBFAF7),
        surfaceContainer = Color(0xFFF1F0EC),
        surfaceContainerHigh = Color(0xFFEBEAE6),
        surfaceContainerHighest = Color(0xFFE4E3DE),
        inverseSurface = Color(0xFF2E323A),
        inverseOnSurface = Color(0xFFF2F1EE),
        outline = Color(0xFF858993),
        outlineVariant = Color(0xFFD7D6D2),
    ),
    standardDark = darkColorScheme(
        primary = Color(0xFFBDC9E0),
        onPrimary = Color(0xFF26334A),
        primaryContainer = Color(0xFF3D4A61),
        onPrimaryContainer = Color(0xFFE0E8F6),
        inversePrimary = Color(0xFF4E5D78),
        secondary = Color(0xFFE2BFD0),
        onSecondary = Color(0xFF402A37),
        secondaryContainer = Color(0xFF604455),
        onSecondaryContainer = Color(0xFFF5DDE9),
        tertiary = Color(0xFFB3D5CA),
        onTertiary = Color(0xFF233A34),
        tertiaryContainer = Color(0xFF39534B),
        onTertiaryContainer = Color(0xFFD2EAE1),
        background = Color(0xFF17191E),
        onBackground = Color(0xFFE6E5E2),
        surface = Color(0xFF1C1F25),
        onSurface = Color(0xFFE6E5E2),
        surfaceTint = Color(0xFFBDC9E0),
        surfaceVariant = Color(0xFF292D34),
        onSurfaceVariant = Color(0xFFC4C5CC),
        surfaceDim = Color(0xFF131519),
        surfaceBright = Color(0xFF343841),
        surfaceContainerLowest = Color(0xFF101216),
        surfaceContainerLow = Color(0xFF1A1D22),
        surfaceContainer = Color(0xFF202329),
        surfaceContainerHigh = Color(0xFF292C33),
        surfaceContainerHighest = Color(0xFF32363D),
        inverseSurface = Color(0xFFE6E5E2),
        inverseOnSurface = Color(0xFF2C2F35),
        outline = Color(0xFF8B8E98),
        outlineVariant = Color(0xFF42464F),
    ),
)
