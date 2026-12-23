package com.apoorvdarshan.calorietracker.ui.components

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Custom animated cold-start intro for FudCast: sweeps the aperture arcs
 * (#1C1C1C / #FFFFFF ink with restrained #0055FF and #FF6400 micro-arcs),
 * pops the focal dot, fades in the wordmark, then dissolves smoothly away.
 */
@Composable
fun FudCastLaunchOverlay(onFinished: () -> Unit) {
    val bg = MaterialTheme.colorScheme.background
    val ink = MaterialTheme.colorScheme.onBackground
    val ringSweep = remember { Animatable(0f) }
    val ringRotation = remember { Animatable(-35f) }
    val dotScale = remember { Animatable(0f) }
    val wordAlpha = remember { Animatable(0f) }
    val overlayAlpha = remember { Animatable(1f) }
    val overlayScale = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        if (!ValueAnimator.areAnimatorsEnabled()) {
            onFinished()
            return@LaunchedEffect
        }
        launch { ringSweep.animateTo(1f, tween(520, easing = FastOutSlowInEasing)) }
        launch { ringRotation.animateTo(0f, tween(640, easing = FastOutSlowInEasing)) }
        launch {
            delay(140)
            dotScale.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 420f))
        }
        launch {
            delay(220)
            wordAlpha.animateTo(1f, tween(280, easing = LinearEasing))
        }
        delay(820)
        launch { overlayScale.animateTo(1.06f, tween(260, easing = FastOutSlowInEasing)) }
        overlayAlpha.animateTo(0f, tween(260, easing = FastOutSlowInEasing))
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = overlayAlpha.value
                scaleX = overlayScale.value
                scaleY = overlayScale.value
            }
            .background(bg),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Canvas(
                modifier = Modifier
                    .size(104.dp)
                    .graphicsLayer { rotationZ = ringRotation.value }
            ) {
                val stroke = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round)
                val inset = stroke.width / 2f
                val arcSize = Size(size.width - stroke.width, size.height - stroke.width)
                val topLeft = Offset(inset, inset)
                val sweep = ringSweep.value

                // Subtle inner plate ring
                drawCircle(
                    color = ink.copy(alpha = 0.10f * sweep),
                    radius = size.minDimension * 0.25f,
                    style = Stroke(width = 2.dp.toPx())
                )

                // Primary ink aperture arcs
                drawArc(
                    color = ink,
                    startAngle = 2f,
                    sweepAngle = 82f * sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = stroke
                )
                drawArc(
                    color = ink,
                    startAngle = 182f,
                    sweepAngle = 82f * sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = stroke
                )

                // Micro-arc accents (blue & orange)
                drawArc(
                    color = AppColors.AccentBlue,
                    startAngle = 282f,
                    sweepAngle = 66f * sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = stroke
                )
                drawArc(
                    color = AppColors.AccentOrange,
                    startAngle = 102f,
                    sweepAngle = 66f * sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = stroke
                )

                // Central focal dot
                if (dotScale.value > 0f) {
                    drawCircle(
                        color = ink,
                        radius = 7.dp.toPx() * dotScale.value
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
            Text(
                text = "FudCast",
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp,
                color = ink,
                modifier = Modifier.graphicsLayer { alpha = wordAlpha.value }
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Local-first nutrition AI",
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = ink.copy(alpha = 0.55f),
                modifier = Modifier.graphicsLayer { alpha = wordAlpha.value }
            )
        }
    }
}
