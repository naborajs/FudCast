package com.apoorvdarshan.calorietracker.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver

/**
 * Stored appearance mode keys persisted in `PreferencesStore.appearanceMode`.
 * Each custom palette preserves its exact light and dark surface tokens.
 */
enum class AppAppearance(val key: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark"),
    DARK_GRAY("darkGray"),
    NATURE("nature"),
    NATURE_DARK("natureDark"),
    SIGNAL("signal"),
    SIGNAL_DARK("signalDark"),
    COBALT("cobalt"),
    COBALT_DARK("cobaltDark");

    fun isDark(systemDark: Boolean): Boolean = when (this) {
        SYSTEM -> systemDark
        LIGHT, NATURE, SIGNAL, COBALT -> false
        DARK, DARK_GRAY, NATURE_DARK, SIGNAL_DARK, COBALT_DARK -> true
    }

    fun resolved(systemDark: Boolean): AppAppearance = when (this) {
        SYSTEM -> if (systemDark) DARK else LIGHT
        else -> this
    }

    companion object {
        fun fromKey(key: String?): AppAppearance =
            entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

internal data class AppearancePalette(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val secondary: Color,
    val onSecondary: Color,
    val mutedSurface: Color,
    val surfaceHigh: Color,
    val surfaceLowest: Color,
    val accent: Color,
    val onAccent: Color,
    val onBackground: Color,
    val mutedForeground: Color,
    val outline: Color,
    val outlineVariant: Color,
    val primaryDefault: Color,
    val onPrimaryDefault: Color,
    val primaryGradientEnd: Color? = null,
    val destructive: Color,
    val onDestructive: Color,
    val errorContainer: Color,
    val overrideAppColorsPrimary: Boolean = false,
    val charts: List<Color> = emptyList()
)

internal fun paletteFor(resolved: AppAppearance): AppearancePalette = when (resolved) {
    AppAppearance.NATURE -> AppearancePalette(
        isDark = false,
        background = Color(0xFFF8F5F0),
        surface = Color(0xFFF8F5F0),
        secondary = Color(0xFFE8F5E9),
        onSecondary = Color(0xFF1B5E20),
        mutedSurface = Color(0xFFF0E9E0),
        surfaceHigh = Color(0xFFC8E6C9),
        surfaceLowest = Color(0xFFFFFDFA),
        accent = Color(0xFFC8E6C9),
        onAccent = Color(0xFF1B5E20),
        onBackground = Color(0xFF3E2723),
        mutedForeground = Color(0xFF6D4C41),
        outline = Color(0xFFE0D6C9),
        outlineVariant = Color(0xFFE0D6C9),
        primaryDefault = Color(0xFF2E7D32),
        onPrimaryDefault = Color(0xFFFFFFFF),
        primaryGradientEnd = Color(0xFF388E3C),
        destructive = Color(0xFFC62828),
        onDestructive = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFF9DEDC),
        overrideAppColorsPrimary = true,
        charts = listOf(
            Color(0xFF4CAF50),
            Color(0xFF388E3C),
            Color(0xFF2E7D32),
            Color(0xFF1B5E20),
            Color(0xFF0A1F0C)
        )
    )
    AppAppearance.NATURE_DARK -> AppearancePalette(
        isDark = true,
        background = Color(0xFF1C2A1F),
        surface = Color(0xFF2D3A2E),
        secondary = Color(0xFF3E4A3D),
        onSecondary = Color(0xFFD7E0D6),
        mutedSurface = Color(0xFF252F26),
        surfaceHigh = Color(0xFF388E3C),
        surfaceLowest = Color(0xFF141F16),
        accent = Color(0xFF388E3C),
        onAccent = Color(0xFFF0EBE5),
        onBackground = Color(0xFFF0EBE5),
        mutedForeground = Color(0xFFD7CFC4),
        outline = Color(0xFF3E4A3D),
        outlineVariant = Color(0xFF3E4A3D),
        primaryDefault = Color(0xFF4CAF50),
        onPrimaryDefault = Color(0xFF0A1F0C),
        primaryGradientEnd = Color(0xFF66BB6A),
        destructive = Color(0xFFC62828),
        onDestructive = Color(0xFFF0EBE5),
        errorContainer = Color(0xFF4A1E1C),
        overrideAppColorsPrimary = true,
        charts = listOf(
            Color(0xFF81C784),
            Color(0xFF66BB6A),
            Color(0xFF4CAF50),
            Color(0xFF43A047),
            Color(0xFF388E3C)
        )
    )
    AppAppearance.SIGNAL -> AppearancePalette(
        isDark = false,
        background = Color(0xFFFFFFFF),
        surface = Color(0xFFFEFEFF),
        secondary = Color(0xFFFDFEFE),
        onSecondary = Color(0xFF1B3139),
        mutedSurface = Color(0xFFEEEDE9),
        surfaceHigh = Color(0xFFEEEDE9),
        surfaceLowest = Color(0xFFFFFFFF),
        accent = Color(0xFFEEEDE9),
        onAccent = Color(0xFF1B3139),
        onBackground = Color(0xFF1B3139),
        mutedForeground = Color(0xFF5A6F77),
        outline = Color(0xFFE4E6E7),
        outlineVariant = Color(0xFFE4E6E7),
        primaryDefault = Color(0xFFEB1600),
        onPrimaryDefault = Color(0xFFFFFFFF),
        primaryGradientEnd = Color(0xFFFF5F46),
        destructive = Color(0xFFDC2626),
        onDestructive = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFF9DEDC),
        overrideAppColorsPrimary = true,
        charts = listOf(
            Color(0xFFEB1600),
            Color(0xFF016BC1),
            Color(0xFFFF5F46),
            Color(0xFF8ACAFF),
            Color(0xFF1B5162)
        )
    )
    AppAppearance.SIGNAL_DARK -> AppearancePalette(
        isDark = true,
        background = Color(0xFF0D1011),
        surface = Color(0xFF0D1011),
        secondary = Color(0xFF191C1D),
        onSecondary = Color(0xFFFFFFFF),
        mutedSurface = Color(0xFF191C1D),
        surfaceHigh = Color(0xFF2A2D2E),
        surfaceLowest = Color(0xFF07090A),
        accent = Color(0xFF191C1D),
        onAccent = Color(0xFFFFFFFF),
        onBackground = Color(0xFFFFFFFF),
        mutedForeground = Color(0xFFBBBCBC),
        outline = Color(0xFF2A2D2E),
        outlineVariant = Color(0xFF2A2D2E),
        primaryDefault = Color(0xFFEB1600),
        onPrimaryDefault = Color(0xFFFFFFFF),
        primaryGradientEnd = Color(0xFFFF5F46),
        destructive = Color(0xFFDC2626),
        onDestructive = Color(0xFFFFFFFF),
        errorContainer = Color(0xFF4A1E1C),
        overrideAppColorsPrimary = true,
        charts = listOf(
            Color(0xFFEB1600),
            Color(0xFF016BC1),
            Color(0xFFFF5F46),
            Color(0xFF8ACAFF),
            Color(0xFF1B5162)
        )
    )
    AppAppearance.COBALT -> AppearancePalette(
        isDark = false,
        background = Color(0xFFFFFFFF),
        surface = Color(0xFFFFFFFF),
        secondary = Color(0xFFF3F4F6),
        onSecondary = Color(0xFF4B5563),
        mutedSurface = Color(0xFFF9FAFB),
        surfaceHigh = Color(0xFFE5E7EB),
        surfaceLowest = Color(0xFFFFFFFF),
        accent = Color(0xFFE0F2FE),
        onAccent = Color(0xFF1E3A8A),
        onBackground = Color(0xFF333333),
        mutedForeground = Color(0xFF6B7280),
        outline = Color(0xFFE5E7EB),
        outlineVariant = Color(0xFFE5E7EB),
        primaryDefault = Color(0xFF3B82F6),
        onPrimaryDefault = Color(0xFFFFFFFF),
        primaryGradientEnd = Color(0xFF2563EB),
        destructive = Color(0xFFEF4444),
        onDestructive = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFEE2E2),
        overrideAppColorsPrimary = true,
        charts = listOf(
            Color(0xFF3B82F6),
            Color(0xFF2563EB),
            Color(0xFF1D4ED8),
            Color(0xFF1E40AF),
            Color(0xFF1E3A8A)
        )
    )
    AppAppearance.COBALT_DARK -> AppearancePalette(
        isDark = true,
        background = Color(0xFF171717),
        surface = Color(0xFF262626),
        secondary = Color(0xFF262626),
        onSecondary = Color(0xFFE5E5E5),
        mutedSurface = Color(0xFF1F1F1F),
        surfaceHigh = Color(0xFF404040),
        surfaceLowest = Color(0xFF171717),
        accent = Color(0xFF1E3A8A),
        onAccent = Color(0xFFBFDBFE),
        onBackground = Color(0xFFE5E5E5),
        mutedForeground = Color(0xFFA3A3A3),
        outline = Color(0xFF404040),
        outlineVariant = Color(0xFF404040),
        primaryDefault = Color(0xFF3B82F6),
        onPrimaryDefault = Color(0xFFFFFFFF),
        primaryGradientEnd = Color(0xFF2563EB),
        destructive = Color(0xFFEF4444),
        onDestructive = Color(0xFFFFFFFF),
        errorContainer = Color(0xFF4A1E1C),
        overrideAppColorsPrimary = true,
        charts = listOf(
            Color(0xFF60A5FA),
            Color(0xFF3B82F6),
            Color(0xFF2563EB),
            Color(0xFF1D4ED8),
            Color(0xFF1E40AF)
        )
    )
    AppAppearance.DARK_GRAY -> AppearancePalette(
        isDark = true,
        background = Color(0xFF202124),
        surface = Color(0xFF303136),
        secondary = Color(0xFF303136),
        onSecondary = AppColors.OnDark,
        mutedSurface = Color(0xFF28292D),
        surfaceHigh = Color(0xFF3C3E44),
        surfaceLowest = Color(0xFF17181B),
        accent = AppColors.AccentBlue,
        onAccent = Color.White,
        onBackground = AppColors.OnDark,
        mutedForeground = AppColors.MutedDark,
        outline = Color(0xFF777980),
        outlineVariant = Color(0xFF45464C),
        primaryDefault = Color.White,
        onPrimaryDefault = Color.Black,
        destructive = AppColors.Destructive,
        onDestructive = Color.White,
        errorContainer = Color(0xFF4A1E1C)
    )
    AppAppearance.DARK -> AppearancePalette(
        isDark = true,
        background = AppColors.AppBackgroundDark,
        surface = AppColors.AppCardDark,
        secondary = AppColors.SecondaryDark,
        onSecondary = AppColors.OnDark,
        mutedSurface = AppColors.SecondaryDark,
        surfaceHigh = AppColors.SurfaceHighDark,
        surfaceLowest = Color.Black,
        accent = AppColors.AccentBlue,
        onAccent = Color.White,
        onBackground = AppColors.OnDark,
        mutedForeground = AppColors.MutedDark,
        outline = AppColors.DividerDark,
        outlineVariant = AppColors.DividerDark,
        primaryDefault = Color.White,
        onPrimaryDefault = Color.Black,
        destructive = AppColors.Destructive,
        onDestructive = Color.White,
        errorContainer = Color(0xFF4A1E1C)
    )
    AppAppearance.SYSTEM, AppAppearance.LIGHT -> AppearancePalette(
        isDark = false,
        background = AppColors.AppBackgroundLight,
        surface = AppColors.AppCardLight,
        secondary = AppColors.SecondaryLight,
        onSecondary = AppColors.OnLight,
        mutedSurface = AppColors.SecondaryLight,
        surfaceHigh = AppColors.SecondaryLight,
        surfaceLowest = Color.White,
        accent = AppColors.AccentBlue,
        onAccent = Color.White,
        onBackground = AppColors.OnLight,
        mutedForeground = AppColors.MutedLight,
        outline = AppColors.DividerLight,
        outlineVariant = AppColors.HairlineLight,
        primaryDefault = Color(0xFF1C1C1C),
        onPrimaryDefault = Color.White,
        destructive = AppColors.Destructive,
        onDestructive = Color.White,
        errorContainer = Color(0xFFF9DEDC)
    )
}

private fun lightColors(themeColor: AppThemeColor, palette: AppearancePalette): ColorScheme {
    val isSana = themeColor == AppThemeColor.SANA_INK
    val primaryColor = if (isSana) palette.primaryDefault else themeColor.start
    val onPrimaryColor = if (isSana) palette.onPrimaryDefault else Color.White
    return lightColorScheme(
        primary = primaryColor,
        onPrimary = onPrimaryColor,
        secondary = if (isSana) palette.secondary else themeColor.start,
        onSecondary = if (isSana) palette.onSecondary else Color.White,
        tertiary = if (isSana) palette.accent else themeColor.start,
        onTertiary = if (isSana) palette.onAccent else Color.White,
        background = palette.background,
        onBackground = palette.onBackground,
        surface = palette.surface,
        onSurface = palette.onBackground,
        surfaceVariant = palette.mutedSurface,
        onSurfaceVariant = palette.mutedForeground,
        outline = palette.outline,
        outlineVariant = palette.outlineVariant,
        error = palette.destructive,
        onError = palette.onDestructive,
        errorContainer = palette.errorContainer,
        onErrorContainer = palette.onBackground
    ).withoutPurple(palette)
}

private fun darkColors(themeColor: AppThemeColor, palette: AppearancePalette): ColorScheme {
    val isSana = themeColor == AppThemeColor.SANA_INK
    val primaryColor = if (isSana) palette.primaryDefault else themeColor.start
    val onPrimaryColor = if (isSana) palette.onPrimaryDefault else AppColors.OnDark
    return darkColorScheme(
        primary = primaryColor,
        onPrimary = onPrimaryColor,
        secondary = if (isSana) palette.secondary else themeColor.start,
        onSecondary = if (isSana) palette.onSecondary else AppColors.OnDark,
        tertiary = if (isSana) palette.accent else themeColor.start,
        onTertiary = if (isSana) palette.onAccent else Color.White,
        background = palette.background,
        onBackground = palette.onBackground,
        surface = palette.surface,
        onSurface = palette.onBackground,
        surfaceVariant = palette.mutedSurface,
        onSurfaceVariant = palette.mutedForeground,
        outline = palette.outline,
        outlineVariant = palette.outlineVariant,
        error = palette.destructive,
        onError = palette.onDestructive,
        errorContainer = palette.errorContainer,
        onErrorContainer = palette.onBackground
    ).withoutPurple(palette)
}

/** Material's own calendars, clocks, fields and progress bars are lavender unless these colours are set too. */
private fun ColorScheme.withoutPurple(palette: AppearancePalette): ColorScheme {
    val field = onSurface.copy(alpha = 0.06f).compositeOver(surface)
    val soft = primary.copy(alpha = 0.14f).compositeOver(surface)
    return copy(
        primaryContainer = soft,
        onPrimaryContainer = onSurface,
        secondaryContainer = palette.secondary,
        onSecondaryContainer = palette.onSecondary,
        tertiaryContainer = if (palette.overrideAppColorsPrimary) palette.accent else tertiary.copy(alpha = 0.14f).compositeOver(surface),
        onTertiaryContainer = if (palette.overrideAppColorsPrimary) palette.onAccent else onSurface,
        surfaceBright = if (palette.isDark) palette.surfaceHigh else surface,
        surfaceDim = background,
        surfaceContainerLowest = palette.surfaceLowest,
        surfaceContainerLow = if (palette.isDark) palette.mutedSurface else palette.surface,
        surfaceContainer = palette.mutedSurface,
        surfaceContainerHigh = if (palette.overrideAppColorsPrimary) palette.secondary else palette.surfaceHigh,
        surfaceContainerHighest = field
    )
}

@Composable
fun FudAITheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    themeColor: AppThemeColor = AppThemeColor.SANA_INK,
    grayDarkTheme: Boolean = false,
    appearance: AppAppearance? = null,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val resolved = appearance?.resolved(systemDark) ?: when {
        darkTheme && grayDarkTheme -> AppAppearance.DARK_GRAY
        darkTheme -> AppAppearance.DARK
        else -> AppAppearance.LIGHT
    }
    val palette = paletteFor(resolved)
    AppColors.setThemeColor(
        themeColor = themeColor,
        darkTheme = palette.isDark,
        primaryOverride = palette.primaryDefault.takeIf { palette.overrideAppColorsPrimary },
        primaryEndOverride = palette.primaryGradientEnd.takeIf { palette.overrideAppColorsPrimary },
        onPrimaryOverride = palette.onPrimaryDefault.takeIf { palette.overrideAppColorsPrimary },
        chartColorsOverride = palette.charts.takeIf { it.isNotEmpty() }
    )
    val colorScheme = if (palette.isDark) darkColors(themeColor, palette) else lightColors(themeColor, palette)
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
