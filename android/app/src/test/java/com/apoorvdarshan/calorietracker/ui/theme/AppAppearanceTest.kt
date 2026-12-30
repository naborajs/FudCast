package com.apoorvdarshan.calorietracker.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppAppearanceTest {

    @Test
    fun `fromKey resolves all appearance keys and falls back to system`() {
        assertEquals(AppAppearance.SYSTEM, AppAppearance.fromKey("system"))
        assertEquals(AppAppearance.LIGHT, AppAppearance.fromKey("light"))
        assertEquals(AppAppearance.DARK, AppAppearance.fromKey("dark"))
        assertEquals(AppAppearance.DARK_GRAY, AppAppearance.fromKey("darkGray"))
        assertEquals(AppAppearance.NATURE, AppAppearance.fromKey("nature"))
        assertEquals(AppAppearance.NATURE_DARK, AppAppearance.fromKey("natureDark"))
        assertEquals(AppAppearance.SIGNAL, AppAppearance.fromKey("signal"))
        assertEquals(AppAppearance.SIGNAL_DARK, AppAppearance.fromKey("signalDark"))
        assertEquals(AppAppearance.COBALT, AppAppearance.fromKey("cobalt"))
        assertEquals(AppAppearance.COBALT_DARK, AppAppearance.fromKey("cobaltDark"))
        assertEquals(AppAppearance.SYSTEM, AppAppearance.fromKey("unknown"))
        assertEquals(AppAppearance.SYSTEM, AppAppearance.fromKey(null))
    }

    @Test
    fun `nature light and dark tokens match the provided palette`() {
        val light = paletteFor(AppAppearance.NATURE)
        assertFalse(light.isDark)
        assertEquals(Color(0xFFF8F5F0), light.background)
        assertEquals(Color(0xFFF8F5F0), light.surface)
        assertEquals(Color(0xFFE8F5E9), light.secondary)
        assertEquals(Color(0xFF1B5E20), light.onSecondary)
        assertEquals(Color(0xFFC8E6C9), light.accent)
        assertEquals(Color(0xFFE0D6C9), light.outline)
        assertEquals(Color(0xFF2E7D32), light.primaryDefault)
        assertEquals(Color(0xFFFFFFFF), light.onPrimaryDefault)
        assertEquals(Color(0xFF3E2723), light.onBackground)
        assertEquals(Color(0xFF6D4C41), light.mutedForeground)
        assertEquals(Color(0xFFC62828), light.destructive)

        val dark = paletteFor(AppAppearance.NATURE_DARK)
        assertTrue(dark.isDark)
        assertEquals(Color(0xFF1C2A1F), dark.background)
        assertEquals(Color(0xFF2D3A2E), dark.surface)
        assertEquals(Color(0xFF3E4A3D), dark.secondary)
        assertEquals(Color(0xFFD7E0D6), dark.onSecondary)
        assertEquals(Color(0xFF388E3C), dark.accent)
        assertEquals(Color(0xFF3E4A3D), dark.outline)
        assertEquals(Color(0xFF4CAF50), dark.primaryDefault)
        assertEquals(Color(0xFF0A1F0C), dark.onPrimaryDefault)
        assertEquals(Color(0xFFF0EBE5), dark.onBackground)
        assertEquals(Color(0xFFD7CFC4), dark.mutedForeground)
        assertEquals(Color(0xFFC62828), dark.destructive)
    }

    @Test
    fun `signal light and dark tokens match the provided palette`() {
        val light = paletteFor(AppAppearance.SIGNAL)
        assertFalse(light.isDark)
        assertEquals(Color(0xFFFFFFFF), light.background)
        assertEquals(Color(0xFFFEFEFF), light.surface)
        assertEquals(Color(0xFFFDFEFE), light.secondary)
        assertEquals(Color(0xFF1B3139), light.onBackground)
        assertEquals(Color(0xFFEEEDE9), light.mutedSurface)
        assertEquals(Color(0xFF5A6F77), light.mutedForeground)
        assertEquals(Color(0xFFE4E6E7), light.outline)
        assertEquals(Color(0xFFEB1600), light.primaryDefault)
        assertEquals(Color(0xFFFFFFFF), light.onPrimaryDefault)
        assertEquals(Color(0xFFDC2626), light.destructive)

        val dark = paletteFor(AppAppearance.SIGNAL_DARK)
        assertTrue(dark.isDark)
        assertEquals(Color(0xFF0D1011), dark.background)
        assertEquals(Color(0xFF0D1011), dark.surface)
        assertEquals(Color(0xFF191C1D), dark.secondary)
        assertEquals(Color(0xFFFFFFFF), dark.onBackground)
        assertEquals(Color(0xFF191C1D), dark.mutedSurface)
        assertEquals(Color(0xFFBBBCBC), dark.mutedForeground)
        assertEquals(Color(0xFF2A2D2E), dark.outline)
        assertEquals(Color(0xFFEB1600), dark.primaryDefault)
        assertEquals(Color(0xFFFFFFFF), dark.onPrimaryDefault)
        assertEquals(Color(0xFFDC2626), dark.destructive)
    }

    @Test
    fun `cobalt light and dark tokens match the provided palette`() {
        val light = paletteFor(AppAppearance.COBALT)
        assertFalse(light.isDark)
        assertEquals(Color(0xFFFFFFFF), light.background)
        assertEquals(Color(0xFFFFFFFF), light.surface)
        assertEquals(Color(0xFFF3F4F6), light.secondary)
        assertEquals(Color(0xFF4B5563), light.onSecondary)
        assertEquals(Color(0xFFF9FAFB), light.mutedSurface)
        assertEquals(Color(0xFFE5E7EB), light.surfaceHigh)
        assertEquals(Color(0xFFE0F2FE), light.accent)
        assertEquals(Color(0xFF1E3A8A), light.onAccent)
        assertEquals(Color(0xFF333333), light.onBackground)
        assertEquals(Color(0xFF6B7280), light.mutedForeground)
        assertEquals(Color(0xFFE5E7EB), light.outline)
        assertEquals(Color(0xFF3B82F6), light.primaryDefault)
        assertEquals(Color(0xFFFFFFFF), light.onPrimaryDefault)
        assertEquals(Color(0xFFEF4444), light.destructive)
        assertEquals(
            listOf(
                Color(0xFF3B82F6),
                Color(0xFF2563EB),
                Color(0xFF1D4ED8),
                Color(0xFF1E40AF),
                Color(0xFF1E3A8A)
            ),
            light.charts
        )

        val dark = paletteFor(AppAppearance.COBALT_DARK)
        assertTrue(dark.isDark)
        assertEquals(Color(0xFF171717), dark.background)
        assertEquals(Color(0xFF262626), dark.surface)
        assertEquals(Color(0xFF262626), dark.secondary)
        assertEquals(Color(0xFFE5E5E5), dark.onSecondary)
        assertEquals(Color(0xFF1F1F1F), dark.mutedSurface)
        assertEquals(Color(0xFF404040), dark.surfaceHigh)
        assertEquals(Color(0xFF171717), dark.surfaceLowest)
        assertEquals(Color(0xFF1E3A8A), dark.accent)
        assertEquals(Color(0xFFBFDBFE), dark.onAccent)
        assertEquals(Color(0xFFE5E5E5), dark.onBackground)
        assertEquals(Color(0xFFA3A3A3), dark.mutedForeground)
        assertEquals(Color(0xFF404040), dark.outline)
        assertEquals(Color(0xFF3B82F6), dark.primaryDefault)
        assertEquals(Color(0xFFFFFFFF), dark.onPrimaryDefault)
        assertEquals(Color(0xFFEF4444), dark.destructive)
        assertEquals(
            listOf(
                Color(0xFF60A5FA),
                Color(0xFF3B82F6),
                Color(0xFF2563EB),
                Color(0xFF1D4ED8),
                Color(0xFF1E40AF)
            ),
            dark.charts
        )
    }

    @Test
    fun `explicit themes have distinct palettes and readable ink contrast`() {
        val explicit = listOf(
            AppAppearance.LIGHT,
            AppAppearance.DARK,
            AppAppearance.DARK_GRAY,
            AppAppearance.NATURE,
            AppAppearance.NATURE_DARK,
            AppAppearance.SIGNAL,
            AppAppearance.SIGNAL_DARK,
            AppAppearance.COBALT,
            AppAppearance.COBALT_DARK
        )
        assertEquals(
            9,
            explicit.map { paletteFor(it).let { p -> p.background to p.primaryDefault } }.toSet().size
        )
        explicit.forEach { mode ->
            val p = paletteFor(mode)
            assertTrue(p.onBackground != p.background)
            assertTrue(p.primaryDefault != p.onPrimaryDefault)
            assertEquals(mode.isDark(false), p.isDark)
        }
    }

    @Test
    fun `app colors exposes onPrimary and chart overrides for custom themes`() {
        val cobaltDark = paletteFor(AppAppearance.COBALT_DARK)
        AppColors.setThemeColor(
            themeColor = AppThemeColor.SANA_INK,
            darkTheme = cobaltDark.isDark,
            primaryOverride = cobaltDark.primaryDefault,
            primaryEndOverride = cobaltDark.primaryGradientEnd,
            onPrimaryOverride = cobaltDark.onPrimaryDefault,
            chartColorsOverride = cobaltDark.charts
        )
        try {
            assertEquals(Color(0xFF3B82F6), AppColors.Calorie)
            assertEquals(Color(0xFFFFFFFF), AppColors.OnPrimaryOverride)
            assertTrue(AppColors.HasPrimaryOverride)
            assertEquals(cobaltDark.charts, AppColors.ChartColors)
        } finally {
            AppColors.setThemeColor(AppThemeColor.SANA_INK, darkTheme = false)
        }
        assertFalse(AppColors.HasPrimaryOverride)
        assertEquals(null, AppColors.OnPrimaryOverride)
    }
}
