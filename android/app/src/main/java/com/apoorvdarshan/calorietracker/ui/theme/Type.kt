package com.apoorvdarshan.calorietracker.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val AppFont = FontFamily.SansSerif

// Quiet, refined type scale inspired by Sana's weights (400 / 450 / 500) and tight tracking.
val Typography = Typography(
    displayLarge = TextStyle(fontFamily = AppFont, fontWeight = FontWeight(500), fontSize = 48.sp, lineHeight = 48.sp, letterSpacing = (-0.96).sp),
    displayMedium = TextStyle(fontFamily = AppFont, fontWeight = FontWeight(450), fontSize = 36.sp, lineHeight = 40.sp, letterSpacing = (-0.54).sp),
    displaySmall = TextStyle(fontFamily = AppFont, fontWeight = FontWeight(450), fontSize = 28.sp, lineHeight = 32.sp, letterSpacing = (-0.42).sp),
    headlineLarge = TextStyle(fontFamily = AppFont, fontWeight = FontWeight(500), fontSize = 24.sp, lineHeight = 28.sp, letterSpacing = (-0.36).sp),
    headlineMedium = TextStyle(fontFamily = AppFont, fontWeight = FontWeight(500), fontSize = 22.sp, lineHeight = 26.sp, letterSpacing = (-0.30).sp),
    headlineSmall = TextStyle(fontFamily = AppFont, fontWeight = FontWeight(500), fontSize = 20.sp, lineHeight = 24.sp, letterSpacing = (-0.24).sp),
    titleLarge = TextStyle(fontFamily = AppFont, fontWeight = FontWeight(500), fontSize = 18.sp, lineHeight = 24.sp, letterSpacing = (-0.18).sp),
    titleMedium = TextStyle(fontFamily = AppFont, fontWeight = FontWeight(500), fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = (-0.16).sp),
    titleSmall = TextStyle(fontFamily = AppFont, fontWeight = FontWeight(450), fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = (-0.10).sp),
    bodyLarge = TextStyle(fontFamily = AppFont, fontWeight = FontWeight(400), fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = (-0.16).sp),
    bodyMedium = TextStyle(fontFamily = AppFont, fontWeight = FontWeight(400), fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = (-0.16).sp),
    bodySmall = TextStyle(fontFamily = AppFont, fontWeight = FontWeight(400), fontSize = 12.sp, lineHeight = 18.sp, letterSpacing = (-0.08).sp),
    labelLarge = TextStyle(fontFamily = AppFont, fontWeight = FontWeight(450), fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.sp),
    labelMedium = TextStyle(fontFamily = AppFont, fontWeight = FontWeight(450), fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.sp),
    labelSmall = TextStyle(fontFamily = AppFont, fontWeight = FontWeight(400), fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.sp)
)
