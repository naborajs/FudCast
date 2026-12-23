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
    fun `explicit themes have distinct backgrounds and readable ink contrast`() {
        val explicit = listOf(
            AppAppearance.LIGHT,
            AppAppearance.DARK,
            AppAppearance.DARK_GRAY,
            AppAppearance.NATURE,
            AppAppearance.NATURE_DARK,
            AppAppearance.SIGNAL,
            AppAppearance.SIGNAL_DARK
        )
        assertEquals(7, explicit.map { paletteFor(it).background }.toSet().size)
        explicit.forEach { mode ->
            val p = paletteFor(mode)
            assertTrue(p.onBackground != p.background)
            assertTrue(p.primaryDefault != p.onPrimaryDefault)
            assertEquals(mode.isDark(false), p.isDark)
        }
    }
}
