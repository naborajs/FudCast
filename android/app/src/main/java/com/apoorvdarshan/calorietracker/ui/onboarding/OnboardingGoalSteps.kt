package com.apoorvdarshan.calorietracker.ui.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DirectionsRun
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.automirrored.outlined.TrendingDown
import androidx.compose.material.icons.automirrored.outlined.TrendingFlat
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.TrackChanges
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.WeightGoal
import com.apoorvdarshan.calorietracker.ui.components.UnitToggle
import com.apoorvdarshan.calorietracker.ui.components.WEIGHT_WHEEL_LBS_PER_KG
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import java.time.LocalDate
import java.time.Period
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.abs

// -- Weights and dates as these pages and the plan write them --------------------------------

/** "70 kg", "154.3 lbs". */
@Composable
internal fun weightText(kg: Double, metric: Boolean, maxDecimals: Int = 1): String {
    val value = plainNumber(if (metric) kg else kg * WEIGHT_WHEEL_LBS_PER_KG, 0, maxDecimals)
    return "$value ${stringResource(if (metric) R.string.unit_kg else R.string.unit_lbs)}"
}

/** "−5 kg", "+10 lbs"; no sign when nothing changes. */
@Composable
internal fun weightChangeText(kg: Double, metric: Boolean, maxDecimals: Int = 1): String {
    val shown = if (metric) kg else kg * WEIGHT_WHEEL_LBS_PER_KG
    val sign = when {
        abs(shown) < 0.05 -> ""
        shown < 0 -> "−"
        else -> "+"
    }
    return sign + weightText(abs(kg), metric, maxDecimals)
}

/** The day the goal is reached at the chosen pace: "March 12, 2027". */
internal fun goalDateText(days: Int): String =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(Locale.getDefault())
        .format(OnboardingRules.goalDate(days))

// -- 6: Goal ----------------------------------------------------------------------------

@Composable
internal fun GoalStep(
    selected: WeightGoal,
    weightKg: Double,
    heightCm: Int,
    birthday: LocalDate,
    customText: String,
    resultNote: String?,
    classifying: Boolean,
    onSelect: (WeightGoal) -> Unit,
    onCustomTextChange: (String) -> Unit,
    onClassifyCustom: () -> Unit,
    onContinue: () -> Unit
) {
    val ageYears = Period.between(birthday, LocalDate.now()).years.coerceAtLeast(13)
    val bmiAdvice = BmiAdvisor.analyze(weightKg, heightCm, ageYears)
    val warning = BmiAdvisor.goalWarning(selected, weightKg, heightCm, ageYears)
    OnboardingPage(
        title = stringResource(R.string.onboarding_goal_title),
        subtitle = stringResource(R.string.onboarding_goal_subtitle),
        footer = { OnboardingFooter(text = stringResource(R.string.action_continue), onClick = onContinue) }
    ) {
        OnboardingCard {
            Text(
                bmiAdvice.headline,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (bmiAdvice.category == BmiAdvisor.Category.HEALTHY) AppColors.AccentBlue else AppColors.AccentOrange
            )
            Text(
                bmiAdvice.message,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = secondaryColor(),
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        for (goal in WeightGoal.entries) {
            OnboardingChoiceCard(
                icon = goalIcon(goal),
                title = stringResource(goal.displayNameRes),
                selected = goal == selected,
                onClick = { onSelect(goal) }
            )
        }
        if (warning != null) {
            OnboardingNotice(text = warning)
        }
        OnboardingCard(selected = resultNote != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.TrackChanges, contentDescription = null, tint = AppColors.AccentBlue, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(R.string.onboarding_goal_custom_title),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = customText,
                onValueChange = onCustomTextChange,
                placeholder = { Text(stringResource(R.string.onboarding_goal_custom_hint), fontSize = 13.sp) },
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = AppColors.AccentBlue,
                    cursorColor = AppColors.AccentBlue,
                    unfocusedBorderColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.16f)
                ),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            OnboardingTonalButton(
                text = stringResource(R.string.onboarding_goal_custom_cta),
                enabled = customText.isNotBlank() && !classifying,
                onClick = onClassifyCustom
            )
            if (classifying) {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.Center) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = AppColors.AccentBlue)
                }
            } else if (resultNote != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    resultNote,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Medium,
                    color = AppColors.AccentBlue
                )
            }
        }
    }
}

private fun goalIcon(goal: WeightGoal): ImageVector = when (goal) {
    WeightGoal.LOSE -> Icons.AutoMirrored.Outlined.TrendingDown
    WeightGoal.MAINTAIN -> Icons.AutoMirrored.Outlined.TrendingFlat
    WeightGoal.GAIN -> Icons.AutoMirrored.Outlined.TrendingUp
}

// -- 7: Target weight -------------------------------------------------------------------

@Composable
internal fun GoalWeightStep(
    state: OnboardingState,
    onChange: (Double) -> Unit,
    onToggleMetric: (Boolean) -> Unit,
    onContinue: () -> Unit
) {
    val problem = state.targetProblem
    val metric = state.weightMetric
    OnboardingPage(
        title = stringResource(R.string.onboarding_desired_weight_title),
        subtitle = stringResource(state.goal.displayNameRes),
        footer = {
            OnboardingFooter(
                text = stringResource(R.string.action_continue),
                onClick = onContinue,
                enabled = problem == null
            )
        }
    ) {
        UnitToggle(
            leftLabel = stringResource(R.string.unit_lbs),
            rightLabel = stringResource(R.string.unit_kg),
            isLeft = !metric,
            onSelect = { lbs -> onToggleMetric(!lbs) },
            modifier = Modifier.fillMaxWidth()
        )
        OnboardingLabeledCard(stringResource(R.string.settings_goal_weight)) {
            OnboardingWeightWheel(
                kg = state.goalWeightKg,
                metric = metric,
                unit = stringResource(if (metric) R.string.unit_kg else R.string.unit_lbs),
                onChange = onChange
            )
            OnboardingCardDivider()
            FlowRow(
                Modifier.fillMaxWidth().semantics(mergeDescendants = true) { },
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(Modifier.padding(end = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.progress_stat_current), style = MaterialTheme.typography.bodyLarge, color = secondaryColor())
                    Text(weightText(state.shownWeightKg, metric), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                }
                Text(
                    weightChangeText(state.shownGoalWeightKg - state.shownWeightKg, metric),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (problem == null) AppColors.AccentOrange else secondaryColor()
                )
            }
        }
        when {
            problem == OnboardingRules.TargetProblem.LOSE_NEEDS_LOWER ->
                OnboardingNotice(stringResource(R.string.settings_invalid_goal_lose))
            problem == OnboardingRules.TargetProblem.GAIN_NEEDS_HIGHER ->
                OnboardingNotice(stringResource(R.string.settings_invalid_goal_gain))
            state.targetIsBelowHealthyWeight ->
                OnboardingNotice(stringResource(R.string.onboarding_target_below_healthy_weight))
        }
    }
}

// -- 8: Pace ----------------------------------------------------------------------------

private enum class Pace(val weeklyKg: Double, val icon: ImageVector, val title: Int, val caption: Int) {
    SLOW(0.25, Icons.AutoMirrored.Outlined.DirectionsWalk, R.string.onboarding_pace_slow, R.string.onboarding_pace_caption_slow),
    RECOMMENDED(0.5, Icons.AutoMirrored.Outlined.DirectionsRun, R.string.onboarding_pace_recommended, R.string.onboarding_pace_caption_recommended),
    FAST(1.0, Icons.Outlined.Bolt, R.string.onboarding_pace_fast, R.string.onboarding_pace_caption_fast)
}

@Composable
internal fun GoalSpeedStep(
    state: OnboardingState,
    onSelect: (Double) -> Unit,
    onToggleMetric: (Boolean) -> Unit,
    onContinue: () -> Unit
) {
    val metric = state.weightMetric
    val pace = Pace.entries.minBy { abs(it.weeklyKg - state.weeklyChangeKg) }
    OnboardingPage(
        title = stringResource(R.string.onboarding_pace_title_change),
        subtitle = stringResource(
            if (state.goal == WeightGoal.GAIN) R.string.onboarding_pace_subtitle_gain else R.string.onboarding_pace_subtitle_lose
        ),
        footer = { OnboardingFooter(text = stringResource(R.string.action_continue), onClick = onContinue) }
    ) {
        UnitToggle(
            leftLabel = stringResource(R.string.unit_lbs),
            rightLabel = stringResource(R.string.unit_kg),
            isLeft = !metric,
            onSelect = { lbs -> onToggleMetric(!lbs) },
            modifier = Modifier.fillMaxWidth()
        )
        Column(
            Modifier.fillMaxWidth().padding(vertical = 12.dp).semantics(mergeDescendants = true) { },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(weightText(pace.weeklyKg, metric, maxDecimals = 2), fontSize = 48.sp, lineHeight = 56.sp, fontWeight = FontWeight.Bold, color = AppColors.AccentOrange)
            Text(stringResource(R.string.onboarding_pace_per_week), style = MaterialTheme.typography.bodyLarge, color = secondaryColor())
        }
        val tiles: @Composable (Modifier) -> Unit = { modifier ->
            for (choice in Pace.entries) {
                OnboardingTile(
                    icon = choice.icon,
                    title = stringResource(choice.title),
                    selected = choice == pace,
                    onClick = { onSelect(choice.weeklyKg) },
                    modifier = modifier,
                    detail = weightText(choice.weeklyKg, metric, maxDecimals = 2),
                    minHeight = 92.dp
                )
            }
        }
        // Three columns get too narrow for "Recommended" at the largest text sizes.
        if (LocalDensity.current.fontScale > 1.4f) {
            Column(verticalArrangement = Arrangement.spacedBy(OnboardingLayout.Spacing)) { tiles(Modifier.height(IntrinsicSize.Max)) }
        } else {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                tiles(Modifier.weight(1f))
            }
        }
        OnboardingCard(interaction = Modifier.semantics(mergeDescendants = true) { }) {
            val days = state.daysToGoal
            Text(
                buildAnnotatedString {
                    append(stringResource(R.string.onboarding_pace_reach_prefix))
                    withStyle(SpanStyle(color = AppColors.AccentBlue)) {
                        append(pluralStringResource(R.plurals.onboarding_pace_days_format, days, days))
                    }
                },
                fontSize = 17.sp,
                lineHeight = 23.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                goalDateText(days),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 4.dp)
            )
            Text(
                stringResource(pace.caption),
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = secondaryColor(),
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}
