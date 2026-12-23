package com.apoorvdarshan.calorietracker.ui.voice

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.services.voice.OrbMode
import com.apoorvdarshan.calorietracker.services.voice.VoiceMascotProfile
import kotlin.math.roundToInt

/** The shared floating entry point on Home and the workout diary. Circular clip removes any
 *  square ripple/highlight box, and vertical drag lets the user move it up or down smoothly. */
@Composable
fun VoiceAssistantButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 60.dp,
    profile: VoiceMascotProfile = VoiceMascotProfile(),
    /** Whether a screen in the same window is drawn over this one. */
    covered: Boolean = false
) {
    val label = stringResource(R.string.voice_talk_to_fud_ai)
    val screen by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val density = LocalDensity.current
    val maxUpPx = with(density) { -320.dp.toPx() }
    val maxDownPx = with(density) { 12.dp.toPx() }
    var dragOffsetY by rememberSaveable { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed || isDragging) 0.92f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 460f),
        label = "voice_orb_scale"
    )
    // Stay in-layout while dragging, fading, or under a sheet so coordinates always match.
    val apart = !covered && !isDragging && screen.isAtLeast(Lifecycle.State.RESUMED) && LocalWindowInfo.current.isWindowFocused
    Box(
        modifier
            .offset { IntOffset(0, dragOffsetY.roundToInt()) }
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { isDragging = true },
                    onDragEnd = { isDragging = false },
                    onDragCancel = { isDragging = false },
                    onVerticalDrag = { _, dragAmount ->
                        dragOffsetY = (dragOffsetY + dragAmount).coerceIn(maxUpPx, maxDownPx)
                    }
                )
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .semantics {
                contentDescription = label
                stateDescription = profile.name
                role = Role.Button
            }
            .testTag("voiceAssistantButton")
    ) {
        VoiceMascot(
            mode = OrbMode.IDLE,
            profile = profile,
            modifier = Modifier.fillMaxSize(),
            apart = apart
        )
    }
}
