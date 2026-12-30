package com.apoorvdarshan.calorietracker.ui.settings

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.outlined.AccessAlarm
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BatteryAlert
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.LocalDining
import androidx.compose.material.icons.outlined.MonitorWeight
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Percent
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.TrackChanges
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.WaterQuickAddPresets
import com.apoorvdarshan.calorietracker.models.WaterUnit
import com.apoorvdarshan.calorietracker.services.DailySummaryPolicy
import com.apoorvdarshan.calorietracker.services.MealPatternAnalyzer
import com.apoorvdarshan.calorietracker.services.SmartMealReminderService
import com.apoorvdarshan.calorietracker.ui.components.AppChip
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.AppMeaning
import com.apoorvdarshan.calorietracker.ui.components.AppSectionTitle
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialog
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialogActions
import com.apoorvdarshan.calorietracker.ui.components.WheelPicker
import com.apoorvdarshan.calorietracker.ui.util.clockTimePattern
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private enum class ReminderTimeTarget(val title: String) {
    STREAK("Food reminder time"),
    DAILY_SUMMARY("Daily summary time"),
    WEEKLY_SUMMARY("Weekly summary time"),
    WEIGHT("Weight reminder time"),
    BODY_FAT("Body fat reminder time")
}

private val ISO_WEEKDAY_LABELS = listOf(
    7 to "Sun",
    1 to "Mon",
    2 to "Tue",
    3 to "Wed",
    4 to "Thu",
    5 to "Fri",
    6 to "Sat"
)

@Composable
internal fun TrackingSettings(
    ui: SettingsUiState,
    vm: SettingsViewModel,
    container: AppContainer,
    onNotificationsToggle: (Boolean) -> Unit,
    onDailySummaryToggle: (Boolean) -> Unit,
    openBatteryOptimizationSettings: () -> Unit,
    onSheet: (SettingsSheet) -> Unit
) {
    SectionCard {
        SettingRow(
            stringResource(R.string.settings_meal_times),
            stringResource(R.string.settings_meal_times_customize),
            icon = Icons.Outlined.Schedule,
            color = AppMeaning.Food
        ) { onSheet(SettingsSheet.MEAL_TIMES) }
    }
    SectionCard(title = "Photo Scanning") {
        ToggleRow(
            "Auto-log minimized photo scans",
            ui.autoLogBackgroundPhotos,
            subtitle = "Save backgrounded meal analyses automatically and notify you to review or edit",
            icon = Icons.Outlined.CloudSync,
            color = AppMeaning.Food,
            onChange = vm::setAutoLogBackgroundPhotos
        )
        SettingsDivider()
        ToggleRow(
            "Fast photo mode",
            ui.fastPhotoMode,
            subtitle = "Faster minimal-thinking scan",
            icon = Icons.Outlined.AutoAwesome,
            color = AppMeaning.Food,
            onChange = vm::setFastPhotoMode
        )
    }
    SectionCard(target = SettingsTarget.WATER) {
        ToggleRow(
            stringResource(R.string.settings_water_tracking),
            ui.waterTrackingEnabled,
            icon = Icons.Filled.WaterDrop,
            color = AppMeaning.Water,
            switchModifier = Modifier.testTag("settings.water.enabled"),
            help = R.string.settings_help_water_tracking,
            onChange = vm::setWaterTrackingEnabled
        )
        if (ui.waterTrackingEnabled) {
            SettingsDivider()
            SettingRow(
                stringResource(R.string.settings_water_goal),
                ui.waterUnit.format(ui.waterDailyGoalMl),
                icon = Icons.Outlined.TrackChanges,
                color = AppMeaning.Water
            ) { onSheet(SettingsSheet.WATER_GOAL) }
            SettingsDivider()
            SettingChoiceRow(stringResource(R.string.settings_water_unit), ui.waterUnit, WaterUnit.entries,
                Icons.Outlined.Straighten, optionLabel = {
                    stringResource(if (it == WaterUnit.MILLILITERS) R.string.settings_water_unit_ml else R.string.settings_water_unit_fl_oz)
                }, color = AppMeaning.Water, onSelect = vm::setWaterUnit)
            SettingsDivider()
            SettingRow(
                stringResource(R.string.settings_water_quick_add),
                WaterQuickAddPresets.summary(ui.waterQuickAddPresetsMl, ui.waterUnit),
                icon = Icons.Outlined.AddCircleOutline,
                color = AppMeaning.Water
            ) { onSheet(SettingsSheet.WATER_QUICK_ADD) }
        }
    }
    SectionCard(target = SettingsTarget.FASTING) {
        ToggleRow(
            stringResource(R.string.settings_fasting_tracking),
            ui.fastingTrackingEnabled,
            icon = Icons.Outlined.Timer,
            color = AppMeaning.Fasting,
            help = R.string.settings_help_fasting_tracking,
            onChange = vm::setFastingTrackingEnabled
        )
        if (ui.fastingTrackingEnabled) {
            SettingsDivider()
            SettingRow(
                stringResource(R.string.settings_fasting_goal),
                stringResource(R.string.settings_fasting_goal_value, ui.fastingDefaultGoalMinutes / 60),
                icon = Icons.Outlined.TrackChanges,
                color = AppMeaning.Fasting
            ) { onSheet(SettingsSheet.FASTING_GOAL) }
        }
    }
    com.apoorvdarshan.calorietracker.ui.wrapped.WrappedSettingsRow(container)
    SectionCard(target = SettingsTarget.NOTIFICATIONS) {
        ToggleRow(
            stringResource(R.string.settings_notifications),
            ui.notificationsEnabled,
            icon = Icons.Outlined.Notifications,
            switchModifier = Modifier.testTag("settings.notifications.enabled"),
            help = R.string.settings_help_notifications,
            onChange = onNotificationsToggle
        )
        if (ui.notificationsEnabled) {
            SettingsDivider()
            NotificationTypeRows(
                ui = ui,
                vm = vm,
                container = container,
                onDailySummaryChange = onDailySummaryToggle
            )
            SettingsDivider()
            SettingRow(
                stringResource(R.string.settings_battery_opt),
                stringResource(R.string.settings_battery_opt_value),
                icon = Icons.Outlined.BatteryAlert,
                color = AppMeaning.Warning,
                help = R.string.settings_help_battery
            ) { openBatteryOptimizationSettings() }
        }
    }
}

@Composable
private fun NotificationTypeRows(
    ui: SettingsUiState,
    vm: SettingsViewModel,
    container: AppContainer,
    onDailySummaryChange: (Boolean) -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val timeFormatter = remember(ctx) { DateTimeFormatter.ofPattern(clockTimePattern(ctx)) }
    fun formatTime(hour: Int, minute: Int): String =
        LocalTime.of(hour.coerceIn(0, 23), minute.coerceIn(0, 59)).format(timeFormatter)

    val allEntries by container.foodRepository.entries.collectAsState(initial = emptyList())
    var smartEnabled by remember(ctx) { mutableStateOf(SmartMealReminderService.isEnabled(ctx)) }
    var smartLead by remember(ctx) { mutableIntStateOf(SmartMealReminderService.leadMinutes(ctx)) }
    var editingTime by remember { mutableStateOf<ReminderTimeTarget?>(null) }

    val learnedWindows = remember(allEntries, smartLead) {
        MealPatternAnalyzer.analyze(allEntries, leadMinutes = smartLead)
    }

    Text(
        stringResource(R.string.settings_notification_types),
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        color = settingsGrey,
        modifier = Modifier.padding(start = AppLayout.CardPadding, end = AppLayout.CardPadding, top = 10.dp)
    )
    ToggleRow(
        stringResource(R.string.settings_notif_food_reminders),
        ui.streakReminderEnabled,
        icon = Icons.Outlined.LocalDining,
        color = AppMeaning.Food,
        help = R.string.settings_help_food_reminders,
        onChange = vm::setStreakReminderEnabled
    )
    if (ui.streakReminderEnabled) {
        SettingRow(
            label = "Reminder time",
            value = formatTime(ui.streakReminderHour, ui.streakReminderMinute),
            icon = Icons.Outlined.Schedule,
            color = AppMeaning.Food
        ) { editingTime = ReminderTimeTarget.STREAK }
    }
    SettingsDivider()
    ToggleRow(
        "Smart meal reminders",
        smartEnabled,
        icon = Icons.Outlined.AccessAlarm,
        color = AppMeaning.Food,
        onChange = { on ->
            smartEnabled = on
            SmartMealReminderService.setEnabled(ctx, on)
            scope.launch { SmartMealReminderService.refreshAlarms(ctx) }
        }
    )
    if (smartEnabled) {
        Column(
            modifier = Modifier.padding(start = SettingsTextInset, end = AppLayout.CardPadding, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(10, 15, 30).forEach { mins ->
                    AppChip(
                        "${mins}m before",
                        selected = smartLead == mins,
                        onClick = {
                            smartLead = mins
                            SmartMealReminderService.setLeadMinutes(ctx, mins)
                            scope.launch { SmartMealReminderService.refreshAlarms(ctx) }
                        }
                    )
                }
            }
            if (learnedWindows.isEmpty()) {
                SettingNote("Log at least 2 meals per slot (Breakfast, Lunch, Snack, Dinner) to learn your eating times automatically.")
            } else {
                learnedWindows.forEach { w ->
                    SettingNote(w.formatLabel(smartLead))
                }
            }
        }
    }
    SettingsDivider()
    ToggleRow(
        stringResource(R.string.settings_notif_daily_summary),
        ui.dailySummaryEnabled,
        icon = Icons.Outlined.GraphicEq,
        help = R.string.settings_help_daily_summary,
        onChange = onDailySummaryChange
    )
    if (ui.dailySummaryEnabled) {
        val formattedDaily = formatTime(ui.dailySummaryHour, ui.dailySummaryMinute)
        val recapHint = if (DailySummaryPolicy.isYesterdayRecap(ui.dailySummaryHour)) {
            "At $formattedDaily this summarizes yesterday"
        } else {
            "At $formattedDaily this summarizes today"
        }
        SettingRow(
            label = "Daily summary time",
            value = formattedDaily,
            icon = Icons.Outlined.Schedule
        ) { editingTime = ReminderTimeTarget.DAILY_SUMMARY }
        SettingNote(recapHint)
    }
    SettingsDivider()
    ToggleRow(
        "Weekly summary",
        ui.weeklySummaryEnabled,
        subtitle = "7-day calories, macros, hydration, and workout recap",
        icon = Icons.Outlined.CalendarMonth,
        onChange = vm::setWeeklySummaryEnabled
    )
    if (ui.weeklySummaryEnabled) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(start = SettingsTextInset, end = AppLayout.CardPadding, bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ISO_WEEKDAY_LABELS.forEach { (isoDay, label) ->
                AppChip(
                    label,
                    selected = ui.weeklySummaryDayOfWeek == isoDay,
                    onClick = { vm.setWeeklySummaryDayOfWeek(isoDay) }
                )
            }
        }
        SettingRow(
            label = "Weekly summary time",
            value = formatTime(ui.weeklySummaryHour, ui.weeklySummaryMinute),
            icon = Icons.Outlined.Schedule
        ) { editingTime = ReminderTimeTarget.WEEKLY_SUMMARY }
    }
    SettingsDivider()
    ToggleRow(
        stringResource(R.string.settings_notif_weight_reminder),
        ui.weightReminderEnabled,
        icon = Icons.Outlined.MonitorWeight,
        color = AppMeaning.Body,
        help = R.string.settings_help_weight_reminder,
        onChange = vm::setWeightReminderEnabled
    )
    if (ui.weightReminderEnabled) {
        SettingRow(
            label = "Weight reminder time",
            value = formatTime(ui.weightReminderHour, ui.weightReminderMinute),
            icon = Icons.Outlined.Schedule,
            color = AppMeaning.Body
        ) { editingTime = ReminderTimeTarget.WEIGHT }
    }
    SettingsDivider()
    ToggleRow(
        stringResource(R.string.settings_notif_body_fat_reminder),
        ui.bodyFatReminderEnabled,
        icon = Icons.Outlined.Percent,
        color = AppMeaning.Body,
        help = R.string.settings_help_body_fat_reminder,
        onChange = vm::setBodyFatReminderEnabled
    )
    if (ui.bodyFatReminderEnabled) {
        SettingRow(
            label = "Body fat reminder time",
            value = formatTime(ui.bodyFatReminderHour, ui.bodyFatReminderMinute),
            icon = Icons.Outlined.Schedule,
            color = AppMeaning.Body
        ) { editingTime = ReminderTimeTarget.BODY_FAT }
    }
    if (ui.waterTrackingEnabled) {
        SettingsDivider()
        ToggleRow(
            stringResource(R.string.settings_notif_water_reminder),
            ui.waterReminderEnabled,
            icon = Icons.Filled.WaterDrop,
            color = AppMeaning.Water,
            help = R.string.settings_help_water_reminder,
            onChange = vm::setWaterReminderEnabled
        )
        if (ui.waterReminderEnabled) WaterReminderRepeatRows(vm)
    }
    if (ui.fastingTrackingEnabled) {
        SettingsDivider()
        ToggleRow(
            stringResource(R.string.settings_notif_fasting_goal),
            ui.fastingGoalNotificationEnabled,
            icon = Icons.Outlined.Timer,
            color = AppMeaning.Fasting,
            help = R.string.settings_help_fasting_goal,
            onChange = vm::setFastingGoalNotificationEnabled
        )
    }
    SettingsDivider()
    ToggleRow(
        stringResource(R.string.settings_notif_goal_alerts),
        ui.goalReachedNotificationsEnabled,
        icon = Icons.Outlined.TrackChanges,
        help = R.string.settings_help_goal_alerts,
        onChange = vm::setGoalReachedNotificationsEnabled
    )
    SettingsDivider()
    ToggleRow(
        stringResource(R.string.settings_notif_app_updates),
        ui.appUpdateNotificationsEnabled,
        icon = Icons.Outlined.SystemUpdate,
        help = R.string.settings_help_app_updates,
        onChange = vm::setAppUpdateNotificationsEnabled
    )
    val noneSelected = !ui.streakReminderEnabled &&
        !smartEnabled &&
        !ui.dailySummaryEnabled &&
        !ui.weeklySummaryEnabled &&
        !ui.weightReminderEnabled &&
        !ui.bodyFatReminderEnabled &&
        (!ui.waterTrackingEnabled || !ui.waterReminderEnabled) &&
        (!ui.fastingTrackingEnabled || !ui.fastingGoalNotificationEnabled) &&
        !ui.goalReachedNotificationsEnabled &&
        !ui.appUpdateNotificationsEnabled
    if (noneSelected) {
        SettingNote(stringResource(R.string.settings_notif_none_selected), Modifier.padding(top = 8.dp))
    }

    editingTime?.let { target ->
        val (initialHour, initialMinute) = when (target) {
            ReminderTimeTarget.STREAK -> ui.streakReminderHour to ui.streakReminderMinute
            ReminderTimeTarget.DAILY_SUMMARY -> ui.dailySummaryHour to ui.dailySummaryMinute
            ReminderTimeTarget.WEEKLY_SUMMARY -> ui.weeklySummaryHour to ui.weeklySummaryMinute
            ReminderTimeTarget.WEIGHT -> ui.weightReminderHour to ui.weightReminderMinute
            ReminderTimeTarget.BODY_FAT -> ui.bodyFatReminderHour to ui.bodyFatReminderMinute
        }
        ReminderTimePickerDialog(
            title = target.title,
            initialHour = initialHour,
            initialMinute = initialMinute,
            label = { minOfDay -> formatTime(minOfDay / 60, minOfDay % 60) },
            onConfirm = { h, m ->
                editingTime = null
                when (target) {
                    ReminderTimeTarget.STREAK -> vm.setStreakReminderTime(h, m)
                    ReminderTimeTarget.DAILY_SUMMARY -> vm.setDailySummaryTime(h, m)
                    ReminderTimeTarget.WEEKLY_SUMMARY -> vm.setWeeklySummaryTime(h, m)
                    ReminderTimeTarget.WEIGHT -> vm.setWeightReminderTime(h, m)
                    ReminderTimeTarget.BODY_FAT -> vm.setBodyFatReminderTime(h, m)
                }
            },
            onDismiss = { editingTime = null }
        )
    }
}

@Composable
private fun ReminderTimePickerDialog(
    title: String,
    initialHour: Int,
    initialMinute: Int,
    label: (Int) -> String,
    onConfirm: (Int, Int) -> Unit,
    onDismiss: () -> Unit
) {
    val initialTotal = (initialHour.coerceIn(0, 23) * 60 + initialMinute.coerceIn(0, 59))
    val options = remember(initialTotal) {
        ((0 until 24 * 60 step 15) + initialTotal).distinct().sorted()
    }
    var picked by remember(initialTotal) { mutableIntStateOf(initialTotal) }
    FudGlassDialog(onDismissRequest = onDismiss) {
        AppSectionTitle(title)
        WheelPicker(
            items = options,
            selected = picked,
            onSelect = { picked = it },
            modifier = Modifier.fillMaxWidth(),
            label = label
        )
        FudGlassDialogActions(
            primaryText = stringResource(R.string.action_done),
            onPrimary = { onConfirm(picked / 60, picked % 60) },
            dismissText = stringResource(R.string.action_cancel),
            onDismiss = onDismiss
        )
    }
}
