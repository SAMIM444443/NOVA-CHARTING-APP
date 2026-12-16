package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

enum class NexusThemeMode {
    DARK,
    LIGHT,
    SYSTEM,
    DYNAMIC
}

private val NexusDarkScheme = darkColorScheme(
    primary = Emerald500,
    onPrimary = Obsidian950,
    primaryContainer = Emerald900,
    onPrimaryContainer = Emerald100,
    secondary = Emerald400,
    onSecondary = Obsidian950,
    secondaryContainer = Obsidian700,
    onSecondaryContainer = TextPrimaryDark,
    tertiary = Emerald100,
    onTertiary = Obsidian950,
    background = Obsidian950,
    onBackground = TextPrimaryDark,
    surface = Obsidian900,
    onSurface = TextPrimaryDark,
    surfaceVariant = Obsidian800,
    onSurfaceVariant = TextSecondaryDark,
    outline = ObsidianBorder,
    outlineVariant = Obsidian700,
    error = CallDeclineRed,
    onError = PureWhite,
    errorContainer = CallDeclineContainer,
    onErrorContainer = PureWhite
)

private val NexusLightScheme = lightColorScheme(
    primary = Emerald600,
    onPrimary = PureWhite,
    primaryContainer = Emerald100,
    onPrimaryContainer = Emerald950,
    secondary = Emerald500,
    onSecondary = PureWhite,
    secondaryContainer = CloudWhite,
    onSecondaryContainer = TextPrimaryLight,
    tertiary = Emerald900,
    onTertiary = PureWhite,
    background = MistWhite,
    onBackground = TextPrimaryLight,
    surface = PureWhite,
    onSurface = TextPrimaryLight,
    surfaceVariant = CloudWhite,
    onSurfaceVariant = TextSecondaryLight,
    outline = SlateBorder,
    outlineVariant = CloudWhite,
    error = CallDeclineRed,
    onError = PureWhite,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D)
)

private val NexusShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

@Composable
fun NexusConnectTheme(
    themeMode: NexusThemeMode = NexusThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        NexusThemeMode.DARK -> true
        NexusThemeMode.LIGHT -> false
        NexusThemeMode.SYSTEM, NexusThemeMode.DYNAMIC -> systemDark
    }
    val colorScheme = when {
        themeMode == NexusThemeMode.DYNAMIC && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        useDark -> NexusDarkScheme
        else -> NexusLightScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = NexusTypography,
        shapes = NexusShapes,
        content = content
    )
}
