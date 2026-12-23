package com.apoorvdarshan.calorietracker.ui.onboarding

import android.Manifest
import android.app.TimePickerDialog
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.DateFormat
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Accessibility
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MonitorWeight
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Percent
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.ui.components.GlassSwitch
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.apoorvdarshan.calorietracker.ui.util.clockTimePattern
import java.time.LocalTime
import java.time.format.DateTimeFormatter

// -- 9: Notifications -------------------------------------------------------------------

/** Continue asks for the permission and schedules the user's customized reminders. */
@Composable
internal fun NotificationsStep(
    state: OnboardingState,
    hasBodyFat: Boolean,
    onStreakChange: (Boolean, Int, Int) -> Unit,
    onDailySummaryChange: (Boolean, Int, Int) -> Unit,
    onWeightChange: (Boolean, Int, Int) -> Unit,
    onBodyFatChange: (Boolean, Int, Int) -> Unit,
    onAnswer: (Boolean) -> Unit
) {
    val context = LocalContext.current
    var asking by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        asking = false
        onAnswer(granted)
    }
    val allow = {
        val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            onAnswer(true)
        } else if (!asking) {
            asking = true
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    OnboardingPage(
        title = stringResource(R.string.onboarding_notifications_title),
        subtitle = stringResource(R.string.onboarding_notifications_subtitle),
        footer = {
            OnboardingFooter(text = stringResource(R.string.action_continue), onClick = allow) {
                OnboardingQuietButton(stringResource(R.string.workout_rest_skip), onClick = { onAnswer(false) })
            }
        }
    ) {
        EditableReminderCard(
            icon = Icons.Outlined.Restaurant,
            accent = AppColors.AccentOrange,
            enabled = state.streakReminderEnabled,
            hour = state.streakReminderHour,
            minute = state.streakReminderMinute,
            title = stringResource(R.string.notif_streak_title),
            text = stringResource(R.string.notif_streak_text),
            onToggle = { onStreakChange(it, state.streakReminderHour, state.streakReminderMinute) },
            onTimePicked = { h, m -> onStreakChange(true, h, m) }
        )
        EditableReminderCard(
            icon = Icons.Outlined.MonitorWeight,
            accent = AppColors.AccentBlue,
            enabled = state.weightReminderEnabled,
            hour = state.weightReminderHour,
            minute = state.weightReminderMinute,
            title = stringResource(R.string.notif_weight_log_title),
            text = stringResource(R.string.notif_weight_log_text),
            onToggle = { onWeightChange(it, state.weightReminderHour, state.weightReminderMinute) },
            onTimePicked = { h, m -> onWeightChange(true, h, m) }
        )
        EditableReminderCard(
            icon = Icons.Outlined.NotificationsActive,
            accent = AppColors.AccentBlue,
            enabled = state.dailySummaryEnabled,
            hour = state.dailySummaryHour,
            minute = state.dailySummaryMinute,
            title = stringResource(R.string.onboarding_notif_daily_summary_title),
            text = stringResource(R.string.onboarding_notif_daily_summary_text),
            onToggle = { onDailySummaryChange(it, state.dailySummaryHour, state.dailySummaryMinute) },
            onTimePicked = { h, m -> onDailySummaryChange(true, h, m) }
        )
        if (hasBodyFat) {
            EditableReminderCard(
                icon = Icons.Outlined.Percent,
                accent = AppColors.AccentOrange,
                enabled = state.bodyFatReminderEnabled,
                hour = state.bodyFatReminderHour,
                minute = state.bodyFatReminderMinute,
                title = stringResource(R.string.notif_body_fat_log_title),
                text = stringResource(R.string.notif_body_fat_log_text),
                onToggle = { onBodyFatChange(it, state.bodyFatReminderHour, state.bodyFatReminderMinute) },
                onTimePicked = { h, m -> onBodyFatChange(true, h, m) }
            )
        }
        Text(
            stringResource(R.string.onboarding_notif_tap_time),
            fontSize = 12.sp,
            color = secondaryColor(),
            modifier = Modifier.padding(horizontal = 4.dp)
        )
    }
}

@Composable
private fun EditableReminderCard(
    icon: ImageVector,
    accent: Color,
    enabled: Boolean,
    hour: Int,
    minute: Int,
    title: String,
    text: String,
    onToggle: (Boolean) -> Unit,
    onTimePicked: (Int, Int) -> Unit
) {
    val context = LocalContext.current
    val timeLabel = remember(hour, minute) {
        DateTimeFormatter.ofPattern(clockTimePattern(context)).format(LocalTime.of(hour.coerceIn(0, 23), minute.coerceIn(0, 59)))
    }
    val openPicker = {
        TimePickerDialog(
            context,
            { _, h, m -> onTimePicked(h, m) },
            hour.coerceIn(0, 23),
            minute.coerceIn(0, 59),
            DateFormat.is24HourFormat(context)
        ).show()
    }
    OnboardingCard(selected = enabled) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Icon(icon, contentDescription = null, tint = if (enabled) accent else secondaryColor(), modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
                Text(text, fontSize = 13.sp, lineHeight = 18.sp, color = secondaryColor())
            }
            Spacer(Modifier.width(10.dp))
            GlassSwitch(checked = enabled, onCheckedChange = onToggle)
        }
        Row(
            Modifier
                .padding(start = 34.dp, top = 10.dp)
                .clip(RoundedCornerShape(10.dp))
                .background((if (enabled) AppColors.AccentBlue else MaterialTheme.colorScheme.onBackground).copy(alpha = 0.08f))
                .clickable(role = Role.Button, onClick = openPicker)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Outlined.Schedule,
                contentDescription = null,
                tint = if (enabled) AppColors.AccentBlue else secondaryColor(),
                modifier = Modifier.size(14.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                timeLabel,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) AppColors.AccentBlue else secondaryColor()
            )
        }
    }
}

// -- 10: Health Connect -----------------------------------------------------------------

/** The main button connects and goes on, as on iPhone. Once connected it only goes on. */
@Composable
internal fun HealthConnectStep(
    container: AppContainer,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    onContinue: () -> Unit
) {
    val hcLauncher = rememberLauncherForActivityResult(
        container.health.permissionRequestContract()
    ) { granted ->
        // Every downstream read/write path checks its own permission. A partial grant is a
        // valid connection and must not trap the user in a repeated permission loop.
        onToggle(granted.any { it in container.health.permissions })
        onContinue()
    }
    val context = LocalContext.current
    val available = remember { container.health.isAvailable() }
    val unavailableMessage = stringResource(R.string.onboarding_health_unavailable)
    // Some devices refuse Health Connect's permission or settings screen with a
    // SecurityException (Play vitals, 7.2); say so instead of crashing onboarding.
    fun openHealthConnect(open: () -> Unit) {
        runCatching(open).onFailure { error ->
            Log.w("Onboarding", "Health Connect screen refused to open", error)
            Toast.makeText(context, unavailableMessage, Toast.LENGTH_SHORT).show()
        }
    }
    OnboardingPage(
        title = stringResource(R.string.onboarding_health_title),
        subtitle = stringResource(R.string.onboarding_health_subtitle),
        footer = {
            if (available && !enabled) {
                OnboardingFooter(
                    text = stringResource(R.string.onboarding_health_connect),
                    onClick = { openHealthConnect { hcLauncher.launch(container.health.connectPermissions) } }
                ) {
                    OnboardingQuietButton(stringResource(R.string.workout_rest_skip), onClick = onContinue)
                }
            } else {
                OnboardingFooter(text = stringResource(R.string.action_continue), onClick = onContinue) {
                    if (available) {
                        OnboardingQuietButton(
                            text = stringResource(R.string.settings_manage_health_access),
                            onClick = { openHealthConnect { context.startActivity(container.health.manageAccessIntent()) } }
                        )
                    }
                }
            }
        }
    ) {
        OnboardingCard(padding = 20.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                OnboardingFeatureRow(Icons.Outlined.Restaurant, stringResource(R.string.onboarding_health_feature_nutrition), AppColors.AccentOrange)
                OnboardingFeatureRow(Icons.Outlined.MonitorWeight, stringResource(R.string.onboarding_health_feature_weight), AppColors.AccentBlue)
                OnboardingFeatureRow(Icons.Outlined.Accessibility, stringResource(R.string.onboarding_health_feature_body), AppColors.AccentOrange)
                OnboardingFeatureRow(Icons.AutoMirrored.Outlined.DirectionsWalk, stringResource(R.string.onboarding_health_feature_steps), AppColors.AccentBlue)
            }
            if (enabled || !available) {
                OnboardingCardDivider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val color = if (available) AppColors.AccentBlue else secondaryColor()
                    Icon(
                        if (available) Icons.Filled.CheckCircle else Icons.Outlined.Info,
                        contentDescription = null,
                        tint = color,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(16.dp))
                    Text(
                        if (available) stringResource(R.string.onboarding_health_connected) else unavailableMessage,
                        style = MaterialTheme.typography.bodyLarge,
                        color = color
                    )
                }
            }
        }
    }
}
