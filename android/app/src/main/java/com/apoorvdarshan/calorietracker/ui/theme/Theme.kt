package com.apoorvdarshan.calorietracker.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver

private fun lightColors(themeColor: AppThemeColor): ColorScheme {
    val isSana = themeColor == AppThemeColor.SANA_INK
    val primaryColor = if (isSana) Color(0xFF1C1C1C) else themeColor.start
    val onPrimaryColor = Color.White
    return lightColorScheme(
        primary = primaryColor,
        onPrimary = onPrimaryColor,
        secondary = if (isSana) AppColors.SecondaryLight else themeColor.start,
        onSecondary = if (isSana) AppColors.OnLight else Color.White,
        tertiary = if (isSana) AppColors.AccentBlue else themeColor.start,
        onTertiary = Color.White,
        background = AppColors.AppBackgroundLight,
        onBackground = AppColors.OnLight,
        surface = AppColors.AppCardLight,
        onSurface = AppColors.OnLight,
        surfaceVariant = AppColors.SecondaryLight,
        onSurfaceVariant = AppColors.MutedLight,
        outline = AppColors.DividerLight,
        outlineVariant = AppColors.HairlineLight,
        error = AppColors.Destructive,
        onError = Color.White
    ).withoutPurple(dark = false)
}

private fun darkColors(themeColor: AppThemeColor, gray: Boolean): ColorScheme {
    val isSana = themeColor == AppThemeColor.SANA_INK
    val primaryColor = if (isSana) Color.White else themeColor.start
    val onPrimaryColor = if (isSana) Color.Black else AppColors.OnDark
    return darkColorScheme(
        primary = primaryColor,
        onPrimary = onPrimaryColor,
        secondary = if (isSana) AppColors.SecondaryDark else themeColor.start,
        onSecondary = if (isSana) AppColors.OnDark else AppColors.OnDark,
        tertiary = if (isSana) AppColors.AccentBlue else themeColor.start,
        onTertiary = Color.White,
        background = if (gray) Color(0xFF202124) else AppColors.AppBackgroundDark,
        onBackground = AppColors.OnDark,
        surface = if (gray) Color(0xFF303136) else AppColors.AppCardDark,
        onSurface = AppColors.OnDark,
        surfaceVariant = if (gray) Color(0xFF303136) else AppColors.SecondaryDark,
        onSurfaceVariant = AppColors.MutedDark,
        outline = if (gray) Color(0xFF777980) else AppColors.DividerDark,
        outlineVariant = if (gray) Color(0xFF45464C) else AppColors.DividerDark,
        error = AppColors.Destructive,
        onError = Color.White,
        errorContainer = Color(0xFF4A1E1C),
        onErrorContainer = AppColors.OnDark
    ).withoutPurple(dark = true)
}

/** Material's own calendars, clocks, fields and progress bars are lavender unless these colours are set too. */
private fun ColorScheme.withoutPurple(dark: Boolean): ColorScheme {
    val field = onSurface.copy(alpha = 0.06f).compositeOver(surface)
    val soft = primary.copy(alpha = 0.14f).compositeOver(surface)
    return copy(
        primaryContainer = soft,
        onPrimaryContainer = onSurface,
        secondaryContainer = if (dark) AppColors.SecondaryDark else AppColors.SecondaryLight,
        onSecondaryContainer = onSurface,
        tertiaryContainer = tertiary.copy(alpha = 0.14f).compositeOver(surface),
        onTertiaryContainer = onSurface,
        surfaceBright = if (dark) AppColors.SurfaceHighDark else surface,
        surfaceDim = background,
        surfaceContainerLowest = if (dark) Color.Black else Color.White,
        surfaceContainerLow = if (dark) AppColors.SecondaryDark else AppColors.AppCardLight,
        surfaceContainer = if (dark) AppColors.SecondaryDark else AppColors.SecondaryLight,
        surfaceContainerHigh = if (dark) AppColors.SurfaceHighDark else AppColors.SecondaryLight,
        surfaceContainerHighest = field
    )
}

@Composable
fun FudAITheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    themeColor: AppThemeColor = AppThemeColor.SANA_INK,
    grayDarkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    AppColors.setThemeColor(themeColor, darkTheme)
    val colorScheme = if (darkTheme) darkColors(themeColor, grayDarkTheme) else lightColors(themeColor)
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
