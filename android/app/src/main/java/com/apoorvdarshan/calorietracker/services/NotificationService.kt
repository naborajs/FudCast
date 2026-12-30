package com.apoorvdarshan.calorietracker.services

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.ComponentName
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.FudAIApp
import com.apoorvdarshan.calorietracker.data.PreferencesStore
import com.apoorvdarshan.calorietracker.models.FudAILinks
import com.apoorvdarshan.calorietracker.services.update.AndroidUpdateChecker
import com.apoorvdarshan.calorietracker.ui.home.DailyReportCalculator
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.apoorvdarshan.calorietracker.MainActivity
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.FastingSession
import com.apoorvdarshan.calorietracker.models.WaterReminderSchedule
import com.apoorvdarshan.calorietracker.models.formatFastingDuration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Schedules + fires the local reminders the app supports:
 *   - Weight log reminder: daily at 8:00am — gated by the master Notifications
 *     toggle so it tracks the system permission state and never fires silently
 *   - Streak reminder + Daily summary: present in code for parity with iOS but
 *     not wired to the Settings UI yet
 *
 * Uses inexact alarms (setAndAllowWhileIdle) — a daily nudge firing within a
 * few minutes of the chosen time is perfectly fine, and Play Store reserves
 * the exact-alarm permission for calendar / alarm-clock apps only.
 *
 * Also owns the "weight_goal" channel used from WeightRepository crossings.
 *
 * OriginOS / MIUI / HyperOS aggressive battery optimization can still kill
 * inexact alarms unless the app is whitelisted — Settings UI exposes a deep
 * link to the battery-optimization exception screen.
 */
class NotificationService(private val context: Context) {

    fun createChannels() {
        val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val streak = NotificationChannel(
            CHANNEL_STREAK,
            context.getString(R.string.notif_channel_streak),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply { description = context.getString(R.string.notif_channel_streak_desc) }

        val daily = NotificationChannel(
            CHANNEL_DAILY,
            context.getString(R.string.notif_channel_daily),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply { description = context.getString(R.string.notif_channel_daily_desc) }

        val weekly = NotificationChannel(
            CHANNEL_WEEKLY,
            "Weekly summary",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply { description = "Weekly recap of your nutrition, hydration, and workouts." }

        val nutritionGoal = NotificationChannel(
            CHANNEL_NUTRITION_GOAL,
            "Daily goals & streaks",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply { description = "Celebrates calorie, protein, hydration, and logging streak milestones." }

        val goal = NotificationChannel(
            CHANNEL_WEIGHT_GOAL,
            context.getString(R.string.notif_channel_weight_goal),
            NotificationManager.IMPORTANCE_HIGH
        ).apply { description = context.getString(R.string.notif_channel_weight_goal_desc) }

        val weight = NotificationChannel(
            CHANNEL_WEIGHT_LOG,
            context.getString(R.string.notif_channel_weight_log),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply { description = context.getString(R.string.notif_channel_weight_log_desc) }

        val bodyFat = NotificationChannel(
            CHANNEL_BODY_FAT_LOG,
            context.getString(R.string.notif_channel_body_fat),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply { description = context.getString(R.string.notif_channel_body_fat_desc) }

        val appUpdate = NotificationChannel(
            CHANNEL_APP_UPDATE,
            context.getString(R.string.notif_channel_updates),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply { description = context.getString(R.string.notif_channel_updates_desc) }

        val water = NotificationChannel(
            CHANNEL_WATER,
            context.getString(R.string.notif_channel_water),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply { description = context.getString(R.string.notif_channel_water_desc) }

        val announcements = NotificationChannel(
            CHANNEL_ANNOUNCEMENTS,
            context.getString(R.string.notif_channel_announcements),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply { description = context.getString(R.string.notif_channel_announcements_desc) }

        // High importance: the end of a rest should reach a phone in a pocket.
        val workoutRest = NotificationChannel(
            CHANNEL_WORKOUT_REST,
            context.getString(R.string.notif_channel_workout_rest),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.notif_channel_workout_rest_desc)
            enableVibration(true)
        }

        mgr.createNotificationChannels(
            listOf(streak, daily, weekly, nutritionGoal, goal, weight, bodyFat, appUpdate, water, announcements, workoutRest)
        )
    }

    fun canPostNotifications(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun ensureFastingChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        mgr.createNotificationChannel(
            NotificationChannel(
                CHANNEL_FASTING,
                context.getString(R.string.notif_channel_fasting),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply { description = context.getString(R.string.notif_channel_fasting_desc) }
        )
    }

    fun removeFastingChannel() {
        cancelFastingGoal()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            mgr.deleteNotificationChannel(CHANNEL_FASTING)
        }
    }

    fun scheduleFastingGoal(session: FastingSession?) {
        cancelFastingGoal()
        if (session == null || !session.isActive) return
        val triggerAt = session.goalAt.toEpochMilli()
        if (triggerAt <= System.currentTimeMillis()) return
        ensureFastingChannel()

        val intent = explicitBroadcastIntent(FastingGoalReceiver::class.java) {
            putExtra(EXTRA_FASTING_GOAL_MINUTES, session.goalMinutes)
        }
        val pending = PendingIntent.getBroadcast(
            context,
            REQUEST_FASTING,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
    }

    fun cancelFastingGoal() {
        val pending = broadcastPendingIntent(
            REQUEST_FASTING,
            FastingGoalReceiver::class.java,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE
        )
        if (pending != null) {
            val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            alarm.cancel(pending)
            pending.cancel()
        }
    }

    // -- Workout rest timer (one-shot) -----------------------------------

    /**
     * Arms the alert for a rest that ends while the app is in the background. Like the fasting
     * goal it uses an inexact alarm (no exact-alarm permission), so it can arrive a little after
     * the countdown; in the foreground the receiver posts it only for a rest the app did not
     * announce itself ([WorkoutRestTimerController.shouldNotify]).
     */
    fun scheduleWorkoutRest(endsAtMillis: Long, exerciseName: String) {
        if (endsAtMillis <= System.currentTimeMillis()) {
            cancelWorkoutRest()
            return
        }
        val pending = broadcastPendingIntent(
            REQUEST_WORKOUT_REST,
            WorkoutRestReceiver::class.java,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        ) {
            putExtra(EXTRA_REST_EXERCISE_NAME, exerciseName)
            putExtra(EXTRA_REST_ENDS_AT, endsAtMillis)
        } ?: return
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endsAtMillis, pending)
    }

    fun cancelWorkoutRest() {
        val pending = broadcastPendingIntent(
            REQUEST_WORKOUT_REST,
            WorkoutRestReceiver::class.java,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE
        )
        if (pending != null) {
            val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            alarm.cancel(pending)
            pending.cancel()
        }
    }

    fun showWorkoutRestComplete(exerciseName: String) {
        val content = activityPendingIntent(REQUEST_WORKOUT_REST, MainActivity::class.java)
        val text = context.getString(R.string.notif_workout_rest_text, exerciseName)
        val notif = NotificationCompat.Builder(context, CHANNEL_WORKOUT_REST)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.notif_workout_rest_title))
            .setContentText(text)
            .setContentIntent(content)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        NotificationManagerCompat.from(context).notifySafely(context, WORKOUT_REST_NOTIFICATION_ID, notif)
    }

    fun showGoalReached() {
        val content = activityPendingIntent(0, MainActivity::class.java)
        val notif = NotificationCompat.Builder(context, CHANNEL_WEIGHT_GOAL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.notif_goal_weight_title))
            .setContentText(context.getString(R.string.notif_goal_weight_text))
            .setContentIntent(content)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        NotificationManagerCompat.from(context).notifySafely(context, GOAL_NOTIFICATION_ID, notif)
    }

    /** Post a "new version available" notification. Tapping it opens the Play Store listing
     *  (market:// → web fallback), mirroring the About screen's open-store behavior. */
    fun showUpdateAvailable() {
        val pi = AndroidUpdateChecker.playStoreLaunchPendingIntent(context, REQUEST_APP_UPDATE)
        val notif = NotificationCompat.Builder(context, CHANNEL_APP_UPDATE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.notif_update_title))
            .setContentText(context.getString(R.string.notif_update_text))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        NotificationManagerCompat.from(context).notifySafely(context, APP_UPDATE_NOTIFICATION_ID, notif)
    }

    fun updateTrialReminder(end: java.util.Date?) {
        val request = 7091
        val state = context.getSharedPreferences("hosted-trial-reminder", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (end == null || end.time <= now) {
            cancel(request)
            state.edit().remove("expiry").apply()
            return
        }
        // Preserve an unchanged alarm, including one delayed by Android's power management.
        val pending = broadcastPendingIntent(request, ReminderReceiver::class.java,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE)
        if (state.getLong("expiry", 0) == end.time && pending != null) return
        cancel(request)
        state.edit().remove("expiry").apply()
        val fire = end.time - 24L * 60 * 60 * 1000
        if (fire <= now) return
        val pi = broadcastPendingIntent(request, ReminderReceiver::class.java,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT) {
            putExtra(EXTRA_CHANNEL, CHANNEL_ANNOUNCEMENTS)
            putExtra(EXTRA_TITLE, context.getString(R.string.hosted_trial_reminder_title))
            putExtra(EXTRA_TEXT, context.getString(R.string.hosted_trial_reminder_body))
            putExtra(EXTRA_REQUEST, request)
            putExtra("trialExpiry", end.time)
        } ?: return
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, fire, pi)
        state.edit().putLong("expiry", end.time).apply()
    }

    fun cancelWhatsNew() {
        NotificationManagerCompat.from(context).cancel(WHATS_NEW_NOTIFICATION_ID)
    }

    // -- Product Hunt launch (one-shot, absolute time) -------------------

    /**
     * Arms the one-shot Product Hunt launch reminder exactly once. Safe to call on every
     * launch: no-op once the flag is set, and retried on later launches while the
     * notification permission is still missing.
     *
     * @return true when the reminder is wanted but POST_NOTIFICATIONS is not granted, so the
     *   caller can run the permission request and call this again on grant.
     */
    suspend fun scheduleProductHuntLaunchReminderIfNeeded(prefs: PreferencesStore): Boolean {
        if (prefs.productHuntLaunchNotificationScheduled.first()) return false
        // Respect the in-app Notifications master toggle — never ask or arm while opted out.
        // Leave the scheduled flag clear so enabling notifications later can still arm it.
        if (!prefs.notificationsEnabled.first()) return false
        when (val plan = ProductHuntLaunchReminder.plan(System.currentTimeMillis())) {
            ProductHuntLaunchReminder.Plan.Skip -> {
                prefs.setProductHuntLaunchNotificationScheduled(true)
                return false
            }
            ProductHuntLaunchReminder.Plan.FireNow -> {
                if (!canPostNotifications()) return true
                showProductHuntLaunch()
            }
            is ProductHuntLaunchReminder.Plan.ScheduleAt -> {
                if (!canPostNotifications()) return true
                scheduleProductHuntLaunch(plan.triggerAtMillis)
            }
        }
        prefs.setProductHuntLaunchNotificationScheduled(true)
        return false
    }

    fun scheduleProductHuntLaunch(triggerAtMillis: Long) {
        val pending = broadcastPendingIntent(
            REQUEST_PRODUCT_HUNT,
            ProductHuntLaunchReceiver::class.java,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        ) ?: return
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending)
    }

    fun cancelProductHuntLaunch() = cancel(REQUEST_PRODUCT_HUNT)

    /** Post the launch notification now. Tapping it opens the Product Hunt page. */
    fun showProductHuntLaunch() {
        val open = PendingIntent.getActivity(
            context,
            REQUEST_PRODUCT_HUNT,
            Intent(Intent.ACTION_VIEW, Uri.parse(FudAILinks.PRODUCT_HUNT)).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val text = context.getString(R.string.notif_product_hunt_text)
        val notif = NotificationCompat.Builder(context, CHANNEL_ANNOUNCEMENTS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.notif_product_hunt_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        NotificationManagerCompat.from(context).notifySafely(context, PRODUCT_HUNT_NOTIFICATION_ID, notif)
    }

    // -- Scheduling ------------------------------------------------------

    fun scheduleStreakReminder(hour: Int, minute: Int) = schedule(
        REQUEST_STREAK, hour, minute, CHANNEL_STREAK,
        title = context.getString(R.string.notif_streak_title),
        text = context.getString(R.string.notif_streak_text)
    )

    fun scheduleDailySummary(hour: Int, minute: Int) = schedule(
        REQUEST_DAILY, hour, minute, CHANNEL_DAILY,
        title = context.getString(R.string.notif_summary_title),
        text = context.getString(R.string.notif_summary_text)
    )

    fun scheduleWeeklySummary(dayOfWeek: Int, hour: Int, minute: Int) {
        val safeDay = dayOfWeek.coerceIn(1, 7)
        val safeHour = hour.coerceIn(0, 23)
        val safeMinute = minute.coerceIn(0, 59)
        val triggerAt = nextWeeklyFireMillis(safeDay, safeHour, safeMinute)
        val targetDate = DailySummaryPolicy.reportDateFor(
            java.time.Instant.ofEpochMilli(triggerAt).atZone(ZoneId.systemDefault()).toLocalDate(),
            safeHour
        )
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = broadcastPendingIntent(
            REQUEST_WEEKLY,
            ReminderReceiver::class.java,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        ) {
            action = ACTION_WEEKLY_SUMMARY
            putExtra(EXTRA_CHANNEL, CHANNEL_WEEKLY)
            putExtra(EXTRA_TITLE, "Your weekly summary")
            putExtra(EXTRA_TEXT, "Tap to review your past 7 days.")
            putExtra(EXTRA_REQUEST, REQUEST_WEEKLY)
            putExtra(EXTRA_WEEKLY_DAY_OF_WEEK, safeDay)
            putExtra(EXTRA_SCHEDULED_HOUR, safeHour)
            putExtra(EXTRA_SCHEDULED_MINUTE, safeMinute)
            putExtra(EXTRA_TARGET_DATE, targetDate.toString())
        } ?: return

        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
    }

    private val goalAlertsMutex = Mutex()

    /**
     * Evaluates and posts calorie target, protein goal, hydration goal, and logging streak
     * milestone notifications for [date], strictly deduplicated via `prefs.goalAlertsSentState`.
     */
    suspend fun checkAndNotifyDailyGoals(date: LocalDate, container: AppContainer) = goalAlertsMutex.withLock {
        if (!container.prefs.notificationsEnabled.first() ||
            !container.prefs.goalReachedNotificationsEnabled.first() ||
            !canPostNotifications()
        ) return@withLock

        val foods = container.foodRepository.loggedEntries.first()
        val waters = container.waterRepository.entries.first()
        val workouts = container.workoutRepository.completedSessions.first()
        val profile = container.profileRepository.current()
        val waterEnabled = container.prefs.waterTrackingEnabled.first()
        val waterGoalMl = container.prefs.waterDailyGoalMl.first()
        val energyUnit = container.prefs.energyUnit.first()
        val waterUnit = container.prefs.waterUnit.first()

        val report = DailyReportCalculator.computeDaily(
            date = date,
            allFoods = foods,
            allWaters = waters,
            allWorkouts = workouts,
            calorieGoal = profile?.effectiveCalories ?: 0,
            proteinGoal = profile?.effectiveProtein ?: 0,
            carbsGoal = profile?.effectiveCarbs ?: 0,
            fatGoal = profile?.effectiveFat ?: 0,
            waterGoalMl = waterGoalMl
        )

        val unitLabel = if (energyUnit == com.apoorvdarshan.calorietracker.models.EnergyUnit.KJ) "kJ" else "kcal"
        val calDisplay = "${energyUnit.displayValue(report.totalCalories)} / ${energyUnit.displayValue(report.calorieGoal)} $unitLabel"
        val waterDisplay = "${waterUnit.format(report.waterMl)} / ${waterUnit.format(report.waterGoalMl)}"

        val today = LocalDate.now()
        val alreadySent = DailySummaryPolicy.parseAlertState(container.prefs.goalAlertsSentState.first())
        val alerts = DailySummaryPolicy.evaluateGoalAlerts(
            date = date,
            totalCalories = report.totalCalories,
            calorieGoal = report.calorieGoal,
            totalProtein = report.totalProtein,
            proteinGoal = report.proteinGoal,
            waterMl = report.waterMl,
            waterGoalMl = report.waterGoalMl,
            waterTrackingEnabled = waterEnabled,
            activeStreakDays = report.activeStreakDays,
            alreadySentKeys = alreadySent,
            calorieDisplay = calDisplay,
            waterDisplay = waterDisplay,
            today = today
        )
        if (alerts.isEmpty()) return@withLock

        val updatedKeys = alreadySent.toMutableSet()
        alerts.forEach { alert ->
            val requestCode = when (alert.kind) {
                GoalAlertKind.CALORIE_TARGET -> REQUEST_GOAL_CALORIE
                GoalAlertKind.PROTEIN_GOAL -> REQUEST_GOAL_PROTEIN
                GoalAlertKind.WATER_GOAL -> REQUEST_GOAL_WATER
                GoalAlertKind.STREAK_MILESTONE -> REQUEST_GOAL_STREAK
            }
            val openIntent = Intent(context, MainActivity::class.java).apply {
                component = ComponentName(context, MainActivity::class.java)
                setPackage(context.packageName)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_OPEN_REPORT_DATE, date.toString())
                putExtra(EXTRA_OPEN_REPORT_TAB, "daily")
            }
            val contentPi = PendingIntent.getActivity(
                context,
                requestCode,
                openIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val notif = NotificationCompat.Builder(context, CHANNEL_NUTRITION_GOAL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(alert.title)
                .setContentText(alert.body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(alert.body))
                .setContentIntent(contentPi)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build()
            NotificationManagerCompat.from(context).notifySafely(context, requestCode, notif)
            updatedKeys += alert.key
        }

        container.prefs.setGoalAlertsSentState(
            DailySummaryPolicy.encodeAlertState(updatedKeys, today = LocalDate.now())
        )
    }

    fun scheduleWeightReminder(hour: Int = 8, minute: Int = 0) = schedule(
        REQUEST_WEIGHT, hour, minute, CHANNEL_WEIGHT_LOG,
        title = context.getString(R.string.notif_weight_log_title),
        text = context.getString(R.string.notif_weight_log_text)
    )

    fun scheduleBodyFatReminder(hour: Int = 8, minute: Int = 0) = schedule(
        REQUEST_BODY_FAT, hour, minute, CHANNEL_BODY_FAT_LOG,
        title = context.getString(R.string.notif_body_fat_log_title),
        text = context.getString(R.string.notif_body_fat_log_text)
    )

    /** Removes every earlier water alarm, then arms the daily one or [repeat]'s slots (#815). */
    fun scheduleWaterReminder(
        hour: Int = 14,
        minute: Int = 0,
        repeat: WaterReminderSchedule = WaterReminderSchedule()
    ) = waterAlarms.replace(hour, minute, repeat)

    private val waterAlarms = WaterReminderAlarms(
        context = context,
        notificationId = REQUEST_WATER,
        cancelDailyAlarm = { cancel(REQUEST_WATER) },
        setDailyAlarm = { hour, minute ->
            schedule(
                REQUEST_WATER, hour, minute, CHANNEL_WATER,
                title = context.getString(R.string.notif_water_title),
                text = context.getString(R.string.notif_water_text)
            )
        }
    )

    fun cancelStreakReminder() = cancel(REQUEST_STREAK)
    fun cancelDailySummary() = cancel(REQUEST_DAILY)
    fun cancelWeeklySummary() = cancel(REQUEST_WEEKLY)
    fun cancelWeightReminder() = cancel(REQUEST_WEIGHT)
    fun cancelBodyFatReminder() = cancel(REQUEST_BODY_FAT)
    fun cancelWaterReminder() = waterAlarms.cancelAll()

    private fun explicitBroadcastIntent(
        cls: Class<*>,
        configure: Intent.() -> Unit = {}
    ): Intent = Intent(context, cls).apply {
        component = ComponentName(context, cls)
        setPackage(context.packageName)
        configure()
    }

    private fun broadcastPendingIntent(
        requestCode: Int,
        cls: Class<*>,
        flags: Int,
        configure: Intent.() -> Unit = {}
    ): PendingIntent? = PendingIntent.getBroadcast(
        context,
        requestCode,
        explicitBroadcastIntent(cls, configure),
        flags
    )

    private fun activityPendingIntent(requestCode: Int, cls: Class<*>): PendingIntent {
        val intent = Intent(context, cls).apply {
            component = ComponentName(context, cls)
            setPackage(context.packageName)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun schedule(requestCode: Int, hour: Int, minute: Int, channel: String, title: String, text: String) {
        val safeHour = hour.coerceIn(0, 23)
        val safeMinute = minute.coerceIn(0, 59)
        val triggerAt = nextDailyFireMillis(safeHour, safeMinute)
        val targetDate = if (channel == CHANNEL_DAILY) {
            DailySummaryPolicy.reportDateFor(
                java.time.Instant.ofEpochMilli(triggerAt).atZone(ZoneId.systemDefault()).toLocalDate(),
                safeHour
            )
        } else {
            null
        }
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = broadcastPendingIntent(
            requestCode,
            ReminderReceiver::class.java,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        ) {
            putExtra(EXTRA_CHANNEL, channel)
            putExtra(EXTRA_TITLE, title)
            putExtra(EXTRA_TEXT, text)
            putExtra(EXTRA_REQUEST, requestCode)
            putExtra(EXTRA_SCHEDULED_HOUR, safeHour)
            putExtra(EXTRA_SCHEDULED_MINUTE, safeMinute)
            if (targetDate != null) {
                putExtra(EXTRA_TARGET_DATE, targetDate.toString())
            }
        } ?: return

        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
    }

    private fun cancel(requestCode: Int) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = broadcastPendingIntent(
            requestCode,
            ReminderReceiver::class.java,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE
        )
        if (pi != null) {
            am.cancel(pi)
            pi.cancel()
        }
    }

    companion object {
        const val CHANNEL_STREAK = "streak_reminder"
        const val CHANNEL_DAILY = "daily_summary"
        const val CHANNEL_WEEKLY = "weekly_summary"
        const val CHANNEL_NUTRITION_GOAL = "nutrition_goal"
        const val CHANNEL_WEIGHT_GOAL = "weight_goal"
        const val CHANNEL_WEIGHT_LOG = "weight_log_reminder"
        const val CHANNEL_BODY_FAT_LOG = "body_fat_log_reminder"
        const val CHANNEL_APP_UPDATE = "app_update"
        const val CHANNEL_WATER = "water_reminder"
        const val CHANNEL_FASTING = "fasting_goal"
        const val CHANNEL_ANNOUNCEMENTS = "announcements"
        const val CHANNEL_WORKOUT_REST = "workout_rest"
        const val ACTION_WEEKLY_SUMMARY = "com.apoorvdarshan.calorietracker.ACTION_WEEKLY_SUMMARY"
        const val EXTRA_REST_EXERCISE_NAME = "rest_exercise_name"
        const val EXTRA_REST_ENDS_AT = "rest_ends_at"
        const val EXTRA_CHANNEL = "channel"
        const val EXTRA_TITLE = "title"
        const val EXTRA_TEXT = "text"
        const val EXTRA_REQUEST = "request"
        const val EXTRA_SCHEDULED_HOUR = "scheduled_hour"
        const val EXTRA_SCHEDULED_MINUTE = "scheduled_minute"
        const val EXTRA_WEEKLY_DAY_OF_WEEK = "weekly_day_of_week"
        const val EXTRA_FASTING_GOAL_MINUTES = "fasting_goal_minutes"
        const val EXTRA_OPEN_REPORT_DATE = "open_daily_report_date"
        const val EXTRA_OPEN_REPORT_TAB = "open_report_tab"
        const val EXTRA_MEAL_LOG_ACTION = "meal_log_action"
        const val EXTRA_TARGET_DATE = "target_date"
        private const val GOAL_NOTIFICATION_ID = 4242
        private const val APP_UPDATE_NOTIFICATION_ID = 5555
        private const val PRODUCT_HUNT_NOTIFICATION_ID = 6666
        private const val WORKOUT_REST_NOTIFICATION_ID = 7777
        private const val WHATS_NEW_NOTIFICATION_ID = 8888
        private const val REQUEST_STREAK = 1001
        private const val REQUEST_DAILY = 1002
        private const val REQUEST_WEIGHT = 1003
        private const val REQUEST_BODY_FAT = 1004
        private const val REQUEST_APP_UPDATE = 1005
        private const val REQUEST_WATER = 1006
        private const val REQUEST_FASTING = 1007
        private const val REQUEST_PRODUCT_HUNT = 1008
        private const val REQUEST_WORKOUT_REST = 1009
        internal const val REQUEST_WEEKLY = 1010
        private const val REQUEST_GOAL_CALORIE = 1011
        private const val REQUEST_GOAL_PROTEIN = 1012
        private const val REQUEST_GOAL_WATER = 1013
        private const val REQUEST_GOAL_STREAK = 1014

        internal fun nextDailyFireMillis(
            hour: Int,
            minute: Int,
            nowMillis: Long = System.currentTimeMillis()
        ): Long {
            val now = Calendar.getInstance().apply { timeInMillis = nowMillis }
            val fire = (now.clone() as Calendar).apply {
                set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
                set(Calendar.MINUTE, minute.coerceIn(0, 59))
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                if (timeInMillis <= nowMillis + 60_000L) add(Calendar.DAY_OF_MONTH, 1)
            }
            return fire.timeInMillis
        }

        internal fun nextWeeklyFireMillis(
            isoDayOfWeek: Int,
            hour: Int,
            minute: Int,
            zone: ZoneId = ZoneId.systemDefault(),
            nowMillis: Long = System.currentTimeMillis()
        ): Long {
            val targetDay = DayOfWeek.of(isoDayOfWeek.coerceIn(1, 7))
            val now = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(nowMillis), zone)
            val targetTime = LocalTime.of(hour.coerceIn(0, 23), minute.coerceIn(0, 59))
            var candidate = now.with(TemporalAdjusters.nextOrSame(targetDay))
                .with(targetTime)
                .withSecond(0)
                .withNano(0)
            if (candidate.toInstant().toEpochMilli() <= nowMillis + 60_000L) {
                candidate = candidate.plusWeeks(1)
            }
            return candidate.toInstant().toEpochMilli()
        }
    }
}

/**
 * When to remind users that Fud AI is live on Product Hunt: at the launch moment
 * (Sept 29, 2026, 12:01 AM Pacific), immediately if the user updates during launch
 * day, and never once that day has passed. Pure so the window logic is testable.
 */
object ProductHuntLaunchReminder {
    val LAUNCH_ZONE: ZoneId = ZoneId.of("America/Los_Angeles")
    val LAUNCH_AT_MILLIS: Long =
        ZonedDateTime.of(2026, 9, 29, 0, 1, 0, 0, LAUNCH_ZONE).toInstant().toEpochMilli()
    private const val LAUNCH_DAY_MILLIS = 24L * 60 * 60 * 1000

    sealed interface Plan {
        /** Launch day is over — a late reminder would just be noise. */
        data object Skip : Plan
        /** Already inside launch day; fire right away so the user can still vote. */
        data object FireNow : Plan
        data class ScheduleAt(val triggerAtMillis: Long) : Plan
    }

    fun plan(nowMillis: Long, launchAtMillis: Long = LAUNCH_AT_MILLIS): Plan = when {
        nowMillis >= launchAtMillis + LAUNCH_DAY_MILLIS -> Plan.Skip
        nowMillis >= launchAtMillis -> Plan.FireNow
        else -> Plan.ScheduleAt(launchAtMillis)
    }
}

/** Fired by the one-shot Product Hunt launch alarm. */
class ProductHuntLaunchReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        val app = context.applicationContext as? FudAIApp
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val enabled = app?.container?.prefs?.notificationsEnabled?.first() == true &&
                    NotificationService(context).canPostNotifications()
                if (enabled) {
                    NotificationService(context).showProductHuntLaunch()
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}

/**
 * Fired by the rest-timer alarm. Posts only when the app's notifications are on, and in the
 * foreground only for a rest the app did not announce with its haptic (a late alarm for a rest
 * that ended in the background, or one saved before the process restarted).
 */
class WorkoutRestReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val exerciseName = intent.getStringExtra(NotificationService.EXTRA_REST_EXERCISE_NAME).orEmpty()
        val endsAtMillis = intent.getLongExtra(NotificationService.EXTRA_REST_ENDS_AT, 0L)
        val container = (context.applicationContext as? FudAIApp)?.container ?: return
        // Read on the main thread, where the rest controller changes.
        if (!container.workoutRestTimer.shouldNotify(endsAtMillis)) return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (container.prefs.notificationsEnabled.first()) {
                    NotificationService(context).showWorkoutRestComplete(exerciseName)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}

/** One-shot fasting-goal alert. The session itself stays active until the user ends it. */
class FastingGoalReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? FudAIApp ?: return
        val goalMinutes = intent.getIntExtra(
            NotificationService.EXTRA_FASTING_GOAL_MINUTES,
            16 * 60
        )
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val container = app.container
                val enabled = container.prefs.notificationsEnabled.first() &&
                    container.prefs.fastingTrackingEnabled.first() &&
                    container.prefs.fastingGoalNotificationEnabled.first() &&
                    container.notifications.canPostNotifications()
                val active = container.fastingRepository.active()
                if (!enabled || active == null || !active.isActive) return@launch

                val openIntent = Intent(context, MainActivity::class.java).apply {
                    component = ComponentName(context, MainActivity::class.java)
                    setPackage(context.packageName)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val open = PendingIntent.getActivity(
                    context,
                    0,
                    openIntent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                val text = context.getString(
                    R.string.notif_fasting_goal_text,
                    formatFastingDuration(goalMinutes.toLong() * 60)
                )
                val notification = NotificationCompat.Builder(context, NotificationService.CHANNEL_FASTING)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle(context.getString(R.string.notif_fasting_goal_title))
                    .setContentText(text)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                    .setContentIntent(open)
                    .setAutoCancel(true)
                    .build()
                NotificationManagerCompat.from(context).notifySafely(context, 1007, notification)
            } finally {
                pendingResult.finish()
            }
        }
    }
}

/**
 * Restores an active fast's one-shot goal alarm (and other scheduled reminders/timers)
 * after reboot, app replacement, clock change, or timezone change.
 */
class FastingBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED &&
            action != Intent.ACTION_TIME_CHANGED &&
            action != Intent.ACTION_TIMEZONE_CHANGED
        ) return
        val app = context.applicationContext as? FudAIApp ?: return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val enabled = app.container.prefs.notificationsEnabled.first() &&
                    app.container.prefs.fastingTrackingEnabled.first() &&
                    app.container.prefs.fastingGoalNotificationEnabled.first() &&
                    app.container.notifications.canPostNotifications()
                if (enabled) {
                    app.container.notifications.scheduleFastingGoal(app.container.fastingRepository.active())
                } else {
                    app.container.notifications.cancelFastingGoal()
                }
                // Re-arm an active workout rest timer alarm after reboot/time/timezone change.
                val activeRest = app.container.workoutRestTimer.timer.value
                if (activeRest != null) {
                    app.container.notifications.scheduleWorkoutRest(
                        activeRest.endsAt.toEpochMilli(),
                        activeRest.exerciseName
                    )
                }
                // Alarms don't survive a reboot. If we already intended to remind the user,
                // re-arm a future ScheduleAt — or fire immediately when boot lands during launch day.
                val phEnabled = app.container.prefs.notificationsEnabled.first() &&
                    app.container.prefs.productHuntLaunchNotificationScheduled.first() &&
                    app.container.notifications.canPostNotifications()
                if (phEnabled) {
                    when (val phPlan = ProductHuntLaunchReminder.plan(System.currentTimeMillis())) {
                        is ProductHuntLaunchReminder.Plan.ScheduleAt ->
                            app.container.notifications.scheduleProductHuntLaunch(phPlan.triggerAtMillis)
                        ProductHuntLaunchReminder.Plan.FireNow ->
                            app.container.notifications.showProductHuntLaunch()
                        ProductHuntLaunchReminder.Plan.Skip -> Unit
                    }
                }
                // The other reminders too: at startup the app re-arms them only after a few seconds,
                // and Android may close it before that when nothing but this receiver runs.
                app.container.rescheduleReminders()
                // Alarms don't survive a reboot: re-arm "Your Wrapped is ready" if it is due.
                com.apoorvdarshan.calorietracker.ui.wrapped.WrappedNotifications.refresh(context, app.container)
            } finally {
                pendingResult.finish()
            }
        }
    }
}

/** Fired by the alarm. Posts the notification when eligible and re-schedules it +24h. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val channel = intent.getStringExtra(NotificationService.EXTRA_CHANNEL) ?: return
        val title = intent.getStringExtra(NotificationService.EXTRA_TITLE) ?: return
        val text = intent.getStringExtra(NotificationService.EXTRA_TEXT) ?: return
        val request = intent.getIntExtra(NotificationService.EXTRA_REQUEST, -1)

        val trialExpiry = intent.getLongExtra("trialExpiry", 0)
        if (trialExpiry > 0) {
            if (System.currentTimeMillis() >= trialExpiry) return
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val app = context.applicationContext as? FudAIApp ?: return@launch
                    if (app.container.prefs.notificationsEnabled.first() &&
                        app.container.notifications.canPostNotifications()
                    ) {
                        postNotification(context, channel, title, text, request)
                    }
                } finally { pending.finish() }
            }
            return
        }
        // A slot of the repeating water reminder (#815) re-arms itself for its own time of day
        // and is posted only while the saved schedule still asks for it.
        if (WaterReminderAlarms.isSlot(intent)) {
            WaterReminderAlarms.deliverSlot(context, intent, goAsync()) { id ->
                postNotification(context, channel, title, text, id)
            }
            return
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = context.applicationContext as? FudAIApp ?: return@launch
                val container = app.container
                val prefs = container.prefs
                val isWeekly = intent.action == NotificationService.ACTION_WEEKLY_SUMMARY ||
                    channel == NotificationService.CHANNEL_WEEKLY
                val enabled = prefs.notificationsEnabled.first() && when {
                    isWeekly -> prefs.weeklySummaryEnabled.first()
                    channel == NotificationService.CHANNEL_DAILY -> prefs.dailySummaryEnabled.first()
                    channel == NotificationService.CHANNEL_STREAK -> prefs.streakReminderEnabled.first()
                    channel == NotificationService.CHANNEL_WEIGHT_LOG -> prefs.weightReminderEnabled.first()
                    channel == NotificationService.CHANNEL_BODY_FAT_LOG -> prefs.bodyFatReminderEnabled.first()
                    channel == NotificationService.CHANNEL_WATER ->
                        prefs.waterTrackingEnabled.first() && prefs.waterReminderEnabled.first()
                    else -> true
                }
                if (!enabled) {
                    cancelAlarmFor(container.notifications, channel, isWeekly)
                    return@launch
                }

                // Re-arm first so suppressing today's streak nudge (or a transient storage failure)
                // never disables tomorrow's explicitly enabled reminder.
                rearm(context, intent, request)

                if (isWeekly) {
                    postWeeklySummarySuspend(
                        context = context,
                        fallbackText = text,
                        request = if (request > 0) request else NotificationService.REQUEST_WEEKLY,
                        intent = intent
                    )
                    return@launch
                }

                if (channel == NotificationService.CHANNEL_DAILY) {
                    postDailySummarySuspend(
                        context = context,
                        fallbackTitle = title,
                        fallbackText = text,
                        request = request,
                        intent = intent
                    )
                    return@launch
                }

                if (channel != NotificationService.CHANNEL_STREAK) {
                    postNotification(context, channel, title, text, request)
                    return@launch
                }

                val hasLoggedToday = try {
                    container.foodRepository
                        .entriesForDate(LocalDate.now())
                        .first()
                        .isNotEmpty()
                } catch (error: Exception) {
                    // Fail open: a temporary DataStore read problem should not silently drop a
                    // reminder the user explicitly enabled. Tomorrow is already re-armed above.
                    Log.w(TAG, "Unable to check today's food entries", error)
                    false
                }

                if (ReminderDispatchPolicy.shouldPost(
                        isStreakReminder = true,
                        hasLoggedToday = hasLoggedToday
                    )
                ) {
                    postNotification(context, channel, title, text, request)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun cancelAlarmFor(notifications: NotificationService, channel: String, isWeekly: Boolean) {
        when {
            isWeekly -> notifications.cancelWeeklySummary()
            channel == NotificationService.CHANNEL_DAILY -> notifications.cancelDailySummary()
            channel == NotificationService.CHANNEL_STREAK -> notifications.cancelStreakReminder()
            channel == NotificationService.CHANNEL_WEIGHT_LOG -> notifications.cancelWeightReminder()
            channel == NotificationService.CHANNEL_BODY_FAT_LOG -> notifications.cancelBodyFatReminder()
            channel == NotificationService.CHANNEL_WATER -> notifications.cancelWaterReminder()
        }
    }

    private suspend fun postWeeklySummarySuspend(
        context: Context,
        fallbackText: String,
        request: Int,
        intent: Intent
    ) {
        val app = context.applicationContext as? FudAIApp
        val container = app?.container
        val hour = container?.prefs?.weeklySummaryHour?.first()
            ?: intent.getIntExtra(NotificationService.EXTRA_SCHEDULED_HOUR, 19)
        val endDate = intent.getStringExtra(NotificationService.EXTRA_TARGET_DATE)
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?: DailySummaryPolicy.reportDateFor(LocalDate.now(), hour)
        val dayMonthFmt = DateTimeFormatter.ofPattern("MMM d", Locale.getDefault())
        val startDate = endDate.minusDays(6)
        val title = "Weekly summary · ${startDate.format(dayMonthFmt)} – ${endDate.format(dayMonthFmt)}"

        val body = if (container != null) {
            runCatching {
                val foods = container.foodRepository.loggedEntries.first()
                val waters = container.waterRepository.entries.first()
                val workouts = container.workoutRepository.completedSessions.first()
                val weights = container.weightRepository.entries.first()
                val profile = container.profileRepository.current()
                val report = DailyReportCalculator.computeWeekly(
                    endDate = endDate,
                    allFoods = foods,
                    allWaters = waters,
                    allWorkouts = workouts,
                    allWeights = weights,
                    calorieGoal = profile?.effectiveCalories ?: 0,
                    proteinGoal = profile?.effectiveProtein ?: 0,
                    carbsGoal = profile?.effectiveCarbs ?: 0,
                    fatGoal = profile?.effectiveFat ?: 0,
                    waterGoalMl = container.prefs.waterDailyGoalMl.first()
                )
                DailyReportCalculator.formatWeeklyNotificationBody(
                    report = report,
                    energyUnit = container.prefs.energyUnit.first(),
                    waterUnit = container.prefs.waterUnit.first()
                )
            }.onFailure { Log.w(TAG, "Unable to build weekly summary", it) }.getOrNull()
        } else null

        val weeklyIntent = Intent(context, MainActivity::class.java).apply {
            component = ComponentName(context, MainActivity::class.java)
            setPackage(context.packageName)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(NotificationService.EXTRA_OPEN_REPORT_DATE, endDate.toString())
            putExtra(NotificationService.EXTRA_OPEN_REPORT_TAB, "weekly")
        }
        val weeklyPi = PendingIntent.getActivity(
            context, request * 10 + 3, weeklyIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val finalBody = body ?: fallbackText
        val notif = NotificationCompat.Builder(context, NotificationService.CHANNEL_WEEKLY)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(finalBody)
            .setStyle(NotificationCompat.BigTextStyle().bigText(finalBody))
            .setContentIntent(weeklyPi)
            .addAction(0, "Open Weekly Report", weeklyPi)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        NotificationManagerCompat.from(context).notifySafely(context, request, notif)
    }

    private suspend fun postDailySummarySuspend(
        context: Context,
        fallbackTitle: String,
        fallbackText: String,
        request: Int,
        intent: Intent
    ) {
        val app = context.applicationContext as? FudAIApp
        val scheduledHour = app?.container?.prefs?.dailySummaryHour?.first()
            ?: intent.getIntExtra(NotificationService.EXTRA_SCHEDULED_HOUR, 21)
        val today = LocalDate.now()
        val reportDate = intent.getStringExtra(NotificationService.EXTRA_TARGET_DATE)
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?: DailySummaryPolicy.reportDateFor(today, scheduledHour)
        val dayMonthFmt = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault())
        val title = if (reportDate.isBefore(today)) {
            "Yesterday's summary · ${reportDate.format(dayMonthFmt)}"
        } else {
            "Today's summary · ${reportDate.format(dayMonthFmt)}"
        }
        val dynamicText = runCatching { dailySummaryText(context, reportDate, today) }
            .onFailure { Log.w(TAG, "Unable to build daily summary", it) }
            .getOrNull()
        postDailySummaryNotification(
            context = context,
            title = if (dynamicText != null) title else fallbackTitle,
            text = dynamicText ?: fallbackText,
            reportDate = reportDate,
            request = request
        )
    }

    private fun postDailySummaryNotification(
        context: Context,
        title: String,
        text: String,
        reportDate: LocalDate,
        request: Int
    ) {
        val dailyIntent = Intent(context, MainActivity::class.java).apply {
            component = ComponentName(context, MainActivity::class.java)
            setPackage(context.packageName)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(NotificationService.EXTRA_OPEN_REPORT_DATE, reportDate.toString())
            putExtra(NotificationService.EXTRA_OPEN_REPORT_TAB, "daily")
        }
        val weeklyIntent = Intent(context, MainActivity::class.java).apply {
            component = ComponentName(context, MainActivity::class.java)
            setPackage(context.packageName)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(NotificationService.EXTRA_OPEN_REPORT_DATE, reportDate.toString())
            putExtra(NotificationService.EXTRA_OPEN_REPORT_TAB, "weekly")
        }
        val dailyPi = PendingIntent.getActivity(
            context, request * 10 + 1, dailyIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val weeklyPi = PendingIntent.getActivity(
            context, request * 10 + 2, weeklyIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notif = NotificationCompat.Builder(context, NotificationService.CHANNEL_DAILY)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(dailyPi)
            .addAction(0, "Daily Report", dailyPi)
            .addAction(0, "Weekly Report", weeklyPi)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notifySafely(context, request, notif)
    }

    private suspend fun dailySummaryText(context: Context, reportDate: LocalDate, today: LocalDate = LocalDate.now()): String? {
        val app = context.applicationContext as? FudAIApp ?: return null
        val container = app.container
        val foods = container.foodRepository.loggedEntries.first()
        val waters = container.waterRepository.entries.first()
        val workouts = container.workoutRepository.completedSessions.first()
        val profile = container.profileRepository.current()
        val energyUnit = container.prefs.energyUnit.first()
        val waterUnit = container.prefs.waterUnit.first()
        val report = DailyReportCalculator.computeDaily(
            date = reportDate,
            allFoods = foods,
            allWaters = waters,
            allWorkouts = workouts,
            calorieGoal = profile?.effectiveCalories ?: 0,
            proteinGoal = profile?.effectiveProtein ?: 0,
            carbsGoal = profile?.effectiveCarbs ?: 0,
            fatGoal = profile?.effectiveFat ?: 0,
            waterGoalMl = container.prefs.waterDailyGoalMl.first()
        )
        val localText = DailyReportCalculator.formatNotificationBody(
            report = report,
            energyUnit = energyUnit,
            waterUnit = waterUnit,
            today = today
        )

        if (!container.prefs.healthConnectEnabled.first()) return localText
        if (!container.health.hasEnergyRead() || !container.health.hasBackgroundRead()) return localText
        val energy = container.health.readEnergyForDay(reportDate) ?: return localText
        val profileBmr = profile?.bmr?.roundToInt()
        val burned = DailySummaryPolicy.resolveBurnedCalories(
            measuredTotalCalories = energy.totalCalories,
            externalActiveCalories = energy.activeCalories,
            profileBmrCalories = profileBmr
        ) ?: return localText
        val balance = DailySummaryPolicy.balance(eatenCalories = report.totalCalories, burnedCalories = burned)
        // The balance is decided in kcal; only the numbers shown convert.
        val shownEaten = energyUnit.displayValue(balance.eatenCalories)
        val shownBurned = energyUnit.displayValue(balance.burnedCalories)
        val shownDifference = energyUnit.displayValue(balance.differenceCalories)

        val balanceLine = when (balance.direction) {
            CalorieBalanceDirection.DEFICIT -> context.getString(
                energyUnit.pick(R.string.notif_summary_deficit, R.string.notif_summary_deficit_kj),
                shownEaten,
                shownBurned,
                shownDifference
            )
            CalorieBalanceDirection.SURPLUS -> context.getString(
                energyUnit.pick(R.string.notif_summary_surplus, R.string.notif_summary_surplus_kj),
                shownEaten,
                shownBurned,
                shownDifference
            )
            CalorieBalanceDirection.BALANCED -> context.getString(
                energyUnit.pick(R.string.notif_summary_balanced, R.string.notif_summary_balanced_kj),
                shownEaten,
                shownBurned
            )
        }
        return "$localText\n$balanceLine"
    }

    private fun postNotification(
        context: Context,
        channel: String,
        title: String,
        text: String,
        request: Int
    ) {
        val openIntent = Intent(context, MainActivity::class.java).apply {
            component = ComponentName(context, MainActivity::class.java)
            setPackage(context.packageName)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val open = PendingIntent.getActivity(
            context,
            if (request > 0) request else 1000,
            openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notif = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notifySafely(context, request, notif)
    }

    private fun rearm(context: Context, intent: Intent, request: Int) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val channel = intent.getStringExtra(NotificationService.EXTRA_CHANNEL)
        val isWeekly = intent.action == NotificationService.ACTION_WEEKLY_SUMMARY ||
            channel == NotificationService.CHANNEL_WEEKLY
        val isDaily = channel == NotificationService.CHANNEL_DAILY
        val hour = intent.getIntExtra(NotificationService.EXTRA_SCHEDULED_HOUR, -1)
        val minute = intent.getIntExtra(NotificationService.EXTRA_SCHEDULED_MINUTE, -1)
        val nextFire = when {
            isWeekly && hour in 0..23 && minute in 0..59 -> {
                val day = intent.getIntExtra(NotificationService.EXTRA_WEEKLY_DAY_OF_WEEK, 7)
                NotificationService.nextWeeklyFireMillis(day, hour, minute)
            }
            hour in 0..23 && minute in 0..59 -> {
                NotificationService.nextDailyFireMillis(hour, minute)
            }
            else -> System.currentTimeMillis() + 24L * 60 * 60 * 1000
        }
        val reIntent = Intent(context, ReminderReceiver::class.java).apply {
            action = intent.action
            component = ComponentName(context, ReminderReceiver::class.java)
            setPackage(context.packageName)
            putExtras(intent)
            if ((isDaily || isWeekly) && hour in 0..23) {
                val targetDate = DailySummaryPolicy.reportDateFor(
                    java.time.Instant.ofEpochMilli(nextFire).atZone(ZoneId.systemDefault()).toLocalDate(),
                    hour
                )
                putExtra(NotificationService.EXTRA_TARGET_DATE, targetDate.toString())
            }
        }
        val pi = PendingIntent.getBroadcast(
            context, request, reIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextFire, pi)
    }

    private companion object {
        const val TAG = "ReminderReceiver"
    }
}

private fun NotificationManagerCompat.notifySafely(
    context: Context,
    id: Int,
    notif: android.app.Notification
) {
    val canNotify = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED
    if (!canNotify) return

    try {
        notify(id, notif)
    } catch (_: SecurityException) {
        // Permission can still be revoked between the explicit check and notify().
    }
}
