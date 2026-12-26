package com.apoorvdarshan.calorietracker.ui.components

import android.os.Build
import android.view.RoundedCorner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Reads the device's physical top-left display corner radius on Android 12+ (API 31+)
 * so zooming/sliding screen transitions match the phone bezel instead of showing sharp 90° edges.
 */
@Composable
fun rememberDeviceCornerRadius(fallback: Dp = 28.dp): Dp {
    val view = LocalView.current
    val density = LocalDensity.current
    return remember(view, density, fallback) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val px = view.rootWindowInsets
                ?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)
                ?.radius
                ?: 0
            if (px > 0) {
                with(density) { px.toDp().coerceIn(16.dp, 48.dp) }
            } else {
                fallback
            }
        } else {
            fallback
        }
    }
}
