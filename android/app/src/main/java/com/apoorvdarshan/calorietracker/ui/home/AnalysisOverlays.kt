package com.apoorvdarshan.calorietracker.ui.home

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Fastfood
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.services.FoodImageDecoder
import com.apoorvdarshan.calorietracker.services.ai.AnalysisProgressState
import com.apoorvdarshan.calorietracker.services.ai.AnalysisStage
import com.apoorvdarshan.calorietracker.services.ai.analysisClockMillis
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.LoadingContext
import com.apoorvdarshan.calorietracker.ui.components.OnCalorie
import com.apoorvdarshan.calorietracker.ui.components.WaitingFactCard
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
internal fun AnalyzingOverlay(
    imageBytes: ByteArray? = null,
    progress: AnalysisProgressState? = null,
    loadingContext: LoadingContext? = null,
    onCancel: (() -> Unit)? = null,
    onMoveToBackground: (() -> Unit)? = null
) {
    // Match iOS: an opaque analysis surface with rich animated progress, a fact, background option, and Cancel.
    val bitmap by produceState<android.graphics.Bitmap?>(initialValue = null, imageBytes) {
        value = withContext(Dispatchers.IO) {
            imageBytes?.takeIf { it.size <= 3_000_000 }?.let { FoodImageDecoder.decode(it, 720) }
        }
    }
    val context = LocalContext.current
    val animationsEnabled = remember(context) { systemAnimationsEnabled(context) }

    val fallbackStartedAt = remember { analysisClockMillis() }
    val startedAt = progress?.startedAtMillis ?: fallbackStartedAt
    val elapsedTenths by produceState(initialValue = 0L, startedAt) {
        while (true) {
            value = ((analysisClockMillis() - startedAt) / 100L).coerceAtLeast(0L)
            delay(100L)
        }
    }
    val activeStepIndex = when (progress?.stage) {
        AnalysisStage.PREPARING -> 0
        AnalysisStage.REQUESTING -> 1
        AnalysisStage.RESPONDING, AnalysisStage.FALLBACK -> 2
        AnalysisStage.VALIDATING -> 3
        null -> ((elapsedTenths / 25L).toInt().coerceIn(0, 2))
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .pointerInput(Unit) { detectTapGestures(onTap = {}) }
    ) {
        val previewSize = minOf(196.dp, maxHeight * 0.25f, (maxWidth - 64.dp).coerceAtLeast(100.dp))
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 20.dp)
        ) {
            // Animated pulsing ring + shimmering photo thumbnail.
            ShimmeringPhotoFrame(
                bitmap = bitmap,
                size = previewSize,
                animate = animationsEnabled
            )

            // Crisp 4-step stage bar: Prep -> Send -> Detect -> Macros.
            AnalysisFourStepIndicator(
                activeStep = activeStepIndex,
                isFallback = progress?.stage == AnalysisStage.FALLBACK,
                animate = animationsEnabled,
                modifier = Modifier
                    .widthIn(max = 340.dp)
                    .fillMaxWidth()
            )

            // Headline + live tenths-of-a-second elapsed timer.
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val headline = if (progress != null) {
                    stageLabel(progress)
                } else if (imageBytes != null) {
                    stringResource(R.string.home_analyzing_food)
                } else {
                    stringResource(R.string.home_looking_up_nutrition)
                }
                Text(
                    text = headline,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onBackground
                )

                val elapsedText = String.format(Locale.US, "%.1fs", elapsedTenths / 10.0)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = elapsedText,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AppColors.Calorie
                    )
                    val estimate = progress?.estimateSeconds
                    if (estimate != null && progress.estimateStillApplies(elapsedTenths / 10L)) {
                        Text(
                            text = "· ${estimateLabel(estimate)}",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f)
                        )
                    }
                }

                if (imageBytes != null || onMoveToBackground != null) {
                    Text(
                        text = "You can leave the app — we'll finish logging automatically in the background.",
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.66f),
                        modifier = Modifier
                            .widthIn(max = 320.dp)
                            .padding(top = 2.dp)
                    )
                }
            }

            WaitingFactCard(loadingContext = loadingContext)

            // Action row: prominent "Finish in background" right next to Cancel.
            if (onMoveToBackground != null || onCancel != null) {
                Row(
                    modifier = Modifier
                        .widthIn(max = 360.dp)
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onCancel != null) {
                        OutlinedButton(
                            onClick = onCancel,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text(
                                stringResource(R.string.action_cancel),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    if (onMoveToBackground != null) {
                        Button(
                            onClick = onMoveToBackground,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AppColors.Calorie,
                                contentColor = AppColors.OnCalorie
                            ),
                            modifier = Modifier
                                .weight(1.45f)
                                .heightIn(min = 48.dp)
                        ) {
                            Icon(
                                Icons.Filled.CloudDone,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "Finish in background",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShimmeringPhotoFrame(
    bitmap: android.graphics.Bitmap?,
    size: androidx.compose.ui.unit.Dp,
    animate: Boolean
) {
    val infiniteTransition = rememberInfiniteTransition(label = "photoAnalysis")
    val animatedPulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.07f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )
    val animatedShimmerProgress by infiniteTransition.animateFloat(
        initialValue = -0.5f,
        targetValue = 1.5f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmerProgress"
    )
    val pulseScale = if (animate) animatedPulseScale else 1f
    val shimmerProgress = if (animate) animatedShimmerProgress else 0f

    val shape = RoundedCornerShape(AppLayout.CardCorner + 4.dp)
    val accent = AppColors.Calorie

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(size + 22.dp)
    ) {
        // Subtle pulsing outer ring.
        Box(
            modifier = Modifier
                .size(size + 14.dp)
                .scale(pulseScale)
                .clip(RoundedCornerShape(AppLayout.CardCorner + 8.dp))
                .border(
                    width = 2.dp,
                    color = accent.copy(alpha = if (animate) 0.36f else 0.22f),
                    shape = RoundedCornerShape(AppLayout.CardCorner + 8.dp)
                )
        )
        Box(
            modifier = Modifier
                .size(size)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
            contentAlignment = Alignment.Center
        ) {
            if (bitmap != null) {
                androidx.compose.foundation.Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    Icons.Filled.Fastfood,
                    contentDescription = null,
                    tint = accent.copy(alpha = 0.8f),
                    modifier = Modifier.size(56.dp)
                )
            }

            // Sweeping translucent shimmer band across the thumbnail.
            if (animate) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val width = this.size.width
                    val height = this.size.height
                    val x = shimmerProgress * width
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = 0.30f),
                                Color.Transparent
                            ),
                            start = Offset(x - width * 0.35f, 0f),
                            end = Offset(x + width * 0.35f, height)
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun AnalysisFourStepIndicator(
    activeStep: Int,
    isFallback: Boolean,
    animate: Boolean,
    modifier: Modifier = Modifier
) {
    val labels = listOf("Prep", "Send", "Detect", "Macros")
    val accent = AppColors.Calorie
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f)
    val infiniteTransition = rememberInfiniteTransition(label = "stepPulse")
    val animatedPulse by infiniteTransition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(700, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "stepAlpha"
    )
    val pulse = if (animate) animatedPulse else 1f

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.Top
    ) {
        labels.forEachIndexed { index, label ->
            val isCompleted = index < activeStep
            val isActive = index == activeStep
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(2.dp)
                            .background(
                                when {
                                    index == 0 -> Color.Transparent
                                    index <= activeStep -> accent
                                    else -> muted
                                }
                            )
                    )
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    isCompleted -> accent
                                    isActive -> accent.copy(alpha = pulse)
                                    else -> muted
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isCompleted) {
                            Icon(
                                Icons.Filled.Check,
                                contentDescription = null,
                                tint = AppColors.OnCalorie,
                                modifier = Modifier.size(14.dp)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (isActive) AppColors.OnCalorie else Color.Transparent)
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(2.dp)
                            .background(
                                when {
                                    index == labels.lastIndex -> Color.Transparent
                                    index < activeStep -> accent
                                    else -> muted
                                }
                            )
                    )
                }
                Text(
                    text = if (isFallback && isActive) "Retry" else label,
                    fontSize = 11.sp,
                    fontWeight = if (isActive || isCompleted) FontWeight.SemiBold else FontWeight.Normal,
                    color = when {
                        isActive -> MaterialTheme.colorScheme.onBackground
                        isCompleted -> accent
                        else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                    },
                    textAlign = TextAlign.Center,
                    maxLines = 1
                )
            }
        }
    }
}
