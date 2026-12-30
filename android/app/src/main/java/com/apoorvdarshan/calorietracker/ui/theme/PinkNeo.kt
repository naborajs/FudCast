package com.apoorvdarshan.calorietracker.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextGeometricTransform

// Sana-aligned neutral canvas & ink defaults with restrained blue/orange accents.
internal val PinkNeoPaperLight = Color(0xFFF5F5F4)
internal val PinkNeoPaperDark = Color(0xFF000000)
internal val PinkNeoPanelLight = Color(0xFFF3F6F2)
internal val PinkNeoPanelDark = Color(0xFF0C0C0C)
private val FlashRailDark = Color(0xFF0C0C0C)
private val FlashInsetLight = Color(0xFFEFEFED)
private val FlashInsetDark = Color(0xFF0C0C0C)
internal val FlashInkLight = Color(0xFF000000)
internal val FlashInkDark = Color(0xFFF5F5F4)
internal val FlashPink = Color(0xFF1C1C1C)
internal val PinkNeoCondensed = TextStyle(textGeometricTransform = TextGeometricTransform(scaleX = 0.94f))

internal fun contrastingActionInk(action: Color): Color =
    if (action.luminance() < 0.179f) Color.White else Color.Black

internal data class PinkNeoPalette(
    val paper: Color,
    val panel: Color,
    val ink: Color,
    val rule: Color,
    val accent: Color,
    val action: Color,
    val onAction: Color,
    val emptyActionSegment: Color,
    val wash: Color,
    val inset: Color
)

@Composable
internal fun pinkNeoPalette(): PinkNeoPalette {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.background.luminance() < 0.35f
    val gray = scheme.background == Color(0xFF202124)
    val sana = AppColors.ThemeColor == AppThemeColor.SANA_INK
    val hasCustomPalette = AppColors.HasPrimaryOverride
    val pink = !sana && scheme.primary == AppThemeColor.FUD_PINK.start
    val ink = if (hasCustomPalette) scheme.onBackground else if (dark) FlashInkDark else FlashInkLight
    val action = when {
        sana && hasCustomPalette -> scheme.primary
        sana -> if (dark) Color.White else Color(0xFF1C1C1C)
        pink -> Color(0xFFFF006A)
        else -> scheme.primary
    }
    val actionInk = if (sana && hasCustomPalette) scheme.onPrimary else contrastingActionInk(action)
    val rule = when {
        hasCustomPalette -> scheme.outline
        sana -> if (dark) AppColors.DividerDark else AppColors.DividerLight
        pink && !gray -> ink
        else -> ink.copy(alpha = if (dark) 0.75f else 0.82f)
    }
    val accent = when {
        sana && hasCustomPalette -> scheme.primary
        sana -> AppColors.AccentBlue
        pink -> if (dark) Color(0xFFFF4D91) else Color(0xFFC50051)
        else -> action
    }
    return PinkNeoPalette(
        paper = scheme.background,
        panel = scheme.surface,
        ink = ink,
        rule = rule,
        accent = accent,
        action = action,
        onAction = actionInk,
        emptyActionSegment = if (actionInk == Color.White) Color.Black else Color.White,
        wash = when {
            hasCustomPalette -> scheme.secondaryContainer
            sana -> if (dark && !gray) FlashRailDark else AppColors.SecondaryLight
            pink && dark && !gray -> FlashRailDark
            else -> scheme.surface
        },
        inset = when {
            hasCustomPalette -> scheme.surfaceVariant
            gray -> Color(0xFF26272B)
            sana -> if (dark) FlashInsetDark else FlashInsetLight
            pink -> if (dark) FlashInsetDark else FlashInsetLight
            else -> scheme.background
        }
    )
}
