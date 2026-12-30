package com.apoorvdarshan.calorietracker.ui.theme

import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.apoorvdarshan.calorietracker.R

enum class AppThemeColor(
    val key: String,
    @param:StringRes val displayNameRes: Int,
    val start: Color,
    val end: Color
) {
    SANA_INK("sanaInk", R.string.theme_color_sana_ink, Color(0xFF1C1C1C), Color(0xFF3D3D3D)),
    FUD_PINK("fudPink", R.string.theme_color_fud_pink, Color(0xFFFF375F), Color(0xFFFF6B8A)),
    RED("red", R.string.theme_color_red, Color(0xFFFF3B30), Color(0xFFFF6961)),
    ORANGE("orange", R.string.theme_color_orange, Color(0xFFFF9500), Color(0xFFFFB340)),
    GREEN("green", R.string.theme_color_green, Color(0xFF34C759), Color(0xFF62D46F)),
    MINT("mint", R.string.theme_color_mint, Color(0xFF00C7BE), Color(0xFF66D4CF)),
    TEAL("teal", R.string.theme_color_teal, Color(0xFF30B0C7), Color(0xFF64D2FF)),
    BLUE("blue", R.string.theme_color_blue, Color(0xFF0A84FF), Color(0xFF5EAEFF)),
    PURPLE("purple", R.string.theme_color_purple, Color(0xFFAF52DE), Color(0xFFBF5AF2)),
    YELLOW("yellow", R.string.theme_color_yellow, Color(0xFFFFCC00), Color(0xFFFFD60A)),
    CORAL("coral", R.string.theme_color_coral, Color(0xFFFF7F50), Color(0xFFFFA382)),
    ROSE_GOLD("roseGold", R.string.theme_color_rose_gold, Color(0xFFC9807C), Color(0xFFE8B4B0)),
    MOCHA_BROWN("mochaBrown", R.string.theme_color_mocha_brown, Color(0xFFA2845E), Color(0xFFC9A57E)),
    INDIGO("indigo", R.string.theme_color_indigo, Color(0xFF5856D6), Color(0xFF7D7AFF)),
    LAVENDER("lavender", R.string.theme_color_lavender, Color(0xFFB57EDC), Color(0xFFD0A9F5)),
    SKY_CYAN("skyCyan", R.string.theme_color_sky_cyan, Color(0xFF32ADE6), Color(0xFF70CFFF)),
    GRAPHITE("graphite", R.string.theme_color_graphite, Color(0xFF8E8E93), Color(0xFFB8B8BE)),
    BABY_PINK("babyPink", R.string.theme_color_baby_pink, Color(0xFFFF8FAB), Color(0xFFFFB3C6)),
    LIME("lime", R.string.theme_color_lime, Color(0xFFA0D911), Color(0xFFC3E956));

    companion object {
        const val DEFAULT_KEY = "sanaInk"

        fun fromKey(key: String?): AppThemeColor =
            values().firstOrNull { it.key == key } ?: SANA_INK
    }
}

object AppColors {
    private var activeThemeColor by mutableStateOf(AppThemeColor.SANA_INK)
    private var activeDarkTheme by mutableStateOf(false)
    private var activePrimaryOverride by mutableStateOf<Color?>(null)
    private var activePrimaryEndOverride by mutableStateOf<Color?>(null)
    private var activeOnPrimaryOverride by mutableStateOf<Color?>(null)
    private var activeChartColorsOverride by mutableStateOf<List<Color>?>(null)

    fun setThemeColor(
        themeColor: AppThemeColor,
        darkTheme: Boolean = activeDarkTheme,
        primaryOverride: Color? = null,
        primaryEndOverride: Color? = null,
        onPrimaryOverride: Color? = null,
        chartColorsOverride: List<Color>? = null
    ) {
        activeThemeColor = themeColor
        activeDarkTheme = darkTheme
        activePrimaryOverride = primaryOverride
        activePrimaryEndOverride = primaryEndOverride
        activeOnPrimaryOverride = onPrimaryOverride
        activeChartColorsOverride = chartColorsOverride
    }

    val ThemeColor: AppThemeColor
        get() = activeThemeColor

    val IsDarkTheme: Boolean
        get() = activeDarkTheme

    val OnPrimaryOverride: Color?
        get() = activeOnPrimaryOverride

    val HasPrimaryOverride: Boolean
        get() = activePrimaryOverride != null

    val ChartColors: List<Color>
        get() = activeChartColorsOverride?.takeIf { it.isNotEmpty() }
            ?: listOf(
                if (activeDarkTheme) Chart1Dark else Chart1Light,
                CalorieStart,
                CalorieEnd,
                Chart4,
                Chart5
            )

    val CalorieStart: Color
        get() = when {
            activeThemeColor == AppThemeColor.SANA_INK && activePrimaryOverride != null -> activePrimaryOverride!!
            activeThemeColor == AppThemeColor.SANA_INK && activeDarkTheme -> Color.White
            else -> activeThemeColor.start
        }

    val CalorieEnd: Color
        get() = when {
            activeThemeColor == AppThemeColor.SANA_INK && activePrimaryEndOverride != null -> activePrimaryEndOverride!!
            activeThemeColor == AppThemeColor.SANA_INK && activeDarkTheme -> Color(0xFFDCDCDB)
            else -> activeThemeColor.end
        }

    val Calorie: Color
        get() = CalorieStart

    val Protein: Color
        get() = CalorieStart

    val Carbs: Color
        get() = CalorieStart

    val Fat: Color
        get() = CalorieStart

    val CalorieGradient: Brush
        get() = Brush.linearGradient(listOf(CalorieStart, CalorieEnd))

    val CalorieGradientColors: List<Color>
        get() = listOf(CalorieStart, CalorieEnd)

    // Sana-inspired neutral tokens
    val AppBackgroundLight = Color(0xFFF5F5F4)
    val AppBackgroundDark = Color(0xFF000000)

    val AppCardLight = Color(0xFFF3F6F2)
    val AppCardDark = Color(0xFF0C0C0C)

    val SecondaryLight = Color(0xFFEFEFED)
    val SecondaryDark = Color(0xFF0C0C0C)
    val SurfaceHighDark = Color(0xFF141414)

    val OnLight = Color(0xFF000000)
    val OnDark = Color(0xFFF5F5F4)

    val MutedLight = Color(0xFF525252)
    val MutedDark = Color(0xFFB0B0B0)

    val DividerLight = Color(0xFFDCDCDB)
    val DividerDark = Color(0xFF1D1D1D)
    val HairlineLight = Color(0x1A000000)

    // Restrained accents
    val AccentBlue = Color(0xFF0055FF)
    val AccentOrange = Color(0xFFFF6400)
    val Destructive = Color(0xFFDC2626)

    val Chart1Light = Color(0xFF1C1C1C)
    val Chart1Dark = Color(0xFFFFFFFF)
    val Chart4 = Color(0xFF3D3D3D)
    val Chart5 = Color(0xFF6E6E6E)
}
