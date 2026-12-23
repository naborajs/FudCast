package com.apoorvdarshan.calorietracker.ui.onboarding

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Clean, focused welcome screen: logo at top, short two-line headline, prominent centered
 * Get Started button, and a quiet returning-user link directly underneath.
 */
@Composable
internal fun WelcomeStep(onStart: () -> Unit, onUsedBefore: () -> Unit) {
    val logoScale = remember { Animatable(0.86f) }
    val contentAlpha = remember { Animatable(0f) }
    val contentLift = remember { Animatable(18f) }

    LaunchedEffect(Unit) {
        launch { logoScale.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 340f)) }
        delay(80)
        launch { contentAlpha.animateTo(1f, tween(340, easing = FastOutSlowInEasing)) }
        launch { contentLift.animateTo(0f, spring(dampingRatio = 0.84f, stiffness = 320f)) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .onboardingColumn()
            .padding(vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Logo pinned cleanly toward the top third
        Column(
            modifier = Modifier.padding(top = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_fudcast_logo),
                contentDescription = stringResource(R.string.onboarding_logo_description),
                modifier = Modifier
                    .size(96.dp)
                    .graphicsLayer {
                        scaleX = logoScale.value
                        scaleY = logoScale.value
                    }
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "FudCast",
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.2.sp,
                color = secondaryColor()
            )
        }

        // Centerpiece: bold headline + prominent primary CTA + quiet returning-user link
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    alpha = contentAlpha.value
                    translationY = contentLift.value
                },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                Modifier.semantics(mergeDescendants = true) { heading() },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                WelcomeHeadline(stringResource(R.string.onboarding_welcome_line1), MaterialTheme.colorScheme.onBackground)
                WelcomeHeadline(stringResource(R.string.onboarding_welcome_line2), AppColors.AccentOrange)
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = "Private, local-first nutrition & macro tracking.",
                fontSize = 15.sp,
                lineHeight = 22.sp,
                color = secondaryColor(),
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(32.dp))
            Button(
                onClick = onStart,
                shape = RoundedCornerShape(32.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 58.dp)
                    .testTag("onboarding.getStarted")
            ) {
                Text(
                    text = stringResource(R.string.action_get_started),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(Modifier.height(8.dp))
            OnboardingQuietButton(
                text = stringResource(R.string.returning_entry),
                onClick = onUsedBefore,
                color = AppColors.AccentBlue,
                modifier = Modifier.testTag("onboarding.returningEntry")
            )
        }

        // Subtle footer note
        Text(
            text = "On-device first · Bring your own AI key",
            fontSize = 12.sp,
            color = secondaryColor().copy(alpha = 0.7f),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(bottom = 8.dp)
        )
    }
}

@Composable
private fun WelcomeHeadline(text: String, color: Color) {
    Text(
        text = text,
        fontSize = 38.sp,
        lineHeight = 44.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.8).sp,
        color = color,
        textAlign = TextAlign.Center
    )
}
