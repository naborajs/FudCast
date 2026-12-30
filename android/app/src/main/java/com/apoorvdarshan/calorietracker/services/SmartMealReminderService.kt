package com.apoorvdarshan.calorietracker.services

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.apoorvdarshan.calorietracker.FudAIApp
import com.apoorvdarshan.calorietracker.MainActivity
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.MealType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.Calendar
import java.util.Locale

/**
 * Schedules local-only adaptive meal reminders slightly before each learned eating window
 * ("Have you eaten lunch? If yes, take a picture.") with direct Snap Photo & Gallery actions.
 */
object SmartMealReminderService {
    private const val PREFS_NAME = "fudcast_meal_reminders"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_LEAD_MINUTES = "lead_minutes"
    const val CHANNEL_ID = "meal_pattern_reminder"
    private const val EXTRA_MEAL_TYPE = "meal_type"
    private const val EXTRA_TYPICAL_MIN = "typical_minute"
    private const val EXTRA_LEAD_MIN = "lead_minutes"
    private const val REQUEST_BASE = 2100

    fun isEnabled(context: Context): Boolean =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_ENABLED, true)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun leadMinutes(context: Context): Int =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_LEAD_MINUTES, 15).coerceIn(5, 60)

    fun setLeadMinutes(context: Context, minutes: Int) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putInt(KEY_LEAD_MINUTES, minutes.coerceIn(5, 60)).apply()
    }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        mgr.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "Smart meal reminders",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Adaptive meal reminders timed shortly before you usually eat."
            }
        )
    }

    suspend fun refreshAlarms(context: Context) {
        val app = context.applicationContext as? FudAIApp ?: return
        val notificationsEnabled = app.container.prefs.notificationsEnabled.first()
        if (!notificationsEnabled || !app.container.notifications.canPostNotifications() || !isEnabled(context)) {
            cancelAll(context)
            return
        }
        val lead = leadMinutes(context)
        val foods = app.container.foodRepository.entries.first()
        val windows = MealPatternAnalyzer.analyze(foods, LocalDate.now(), lead)
        ensureChannel(context)
        cancelAll(context)
        windows.forEach { window ->
            scheduleWindow(context, window, lead)
        }
    }

    fun scheduleWindow(context: Context, window: LearnedMealWindow, leadMinutes: Int) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val requestCode = REQUEST_BASE + window.mealType.ordinal
        val intent = Intent(context, SmartMealReminderReceiver::class.java).apply {
            component = ComponentName(context, SmartMealReminderReceiver::class.java)
            setPackage(context.packageName)
            putExtra(EXTRA_MEAL_TYPE, window.mealType.name)
            putExtra(EXTRA_TYPICAL_MIN, window.typicalMinuteOfDay)
            putExtra(EXTRA_LEAD_MIN, leadMinutes)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val nowMillis = System.currentTimeMillis()
        val now = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val fire = (now.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, window.remindHour)
            set(Calendar.MINUTE, window.remindMinute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= nowMillis + 60_000L) add(Calendar.DAY_OF_MONTH, 1)
        }
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, fire.timeInMillis, pi)
    }

    fun cancelAll(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        MealType.entries.forEach { meal ->
            val intent = Intent(context, SmartMealReminderReceiver::class.java).apply {
                component = ComponentName(context, SmartMealReminderReceiver::class.java)
                setPackage(context.packageName)
            }
            val pi = PendingIntent.getBroadcast(
                context,
                REQUEST_BASE + meal.ordinal,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE
            )
            if (pi != null) {
                am.cancel(pi)
                pi.cancel()
            }
        }
    }

    internal fun postMealPrompt(context: Context, mealType: MealType) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) return
        ensureChannel(context)
        val mealLabel = mealType.name.lowercase(Locale.getDefault())
        val requestCode = REQUEST_BASE + mealType.ordinal

        val cameraIntent = Intent(context, MainActivity::class.java).apply {
            component = ComponentName(context, MainActivity::class.java)
            setPackage(context.packageName)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(NotificationService.EXTRA_MEAL_LOG_ACTION, "camera")
        }
        val galleryIntent = Intent(context, MainActivity::class.java).apply {
            component = ComponentName(context, MainActivity::class.java)
            setPackage(context.packageName)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(NotificationService.EXTRA_MEAL_LOG_ACTION, "gallery")
        }
        val cameraPi = PendingIntent.getActivity(
            context, requestCode * 10 + 1, cameraIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val galleryPi = PendingIntent.getActivity(
            context, requestCode * 10 + 2, galleryIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Time for $mealLabel?")
            .setContentText("Have you eaten $mealLabel? If yes, take a picture or upload from Gallery.")
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText("Have you eaten $mealLabel? If yes, take a picture or upload from Gallery.")
            )
            .setContentIntent(cameraPi)
            .addAction(0, "Snap Photo", cameraPi)
            .addAction(0, "From Gallery", galleryPi)
            .setAutoCancel(true)
            .build()

        runCatching { NotificationManagerCompat.from(context).notify(requestCode, notif) }
    }
}

class SmartMealReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val mealName = intent.getStringExtra("meal_type") ?: return
        val mealType = runCatching { MealType.valueOf(mealName) }.getOrNull() ?: return
        val typicalMin = intent.getIntExtra("typical_minute", -1)
        if (typicalMin < 0) return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = context.applicationContext as? FudAIApp ?: return@launch
                if (!app.container.prefs.notificationsEnabled.first() || !SmartMealReminderService.isEnabled(context)) {
                    return@launch
                }
                val todayEntries = app.container.foodRepository.entriesForDate(LocalDate.now()).first()
                if (MealPatternAnalyzer.shouldSendReminder(mealType, typicalMin, todayEntries)) {
                    SmartMealReminderService.postMealPrompt(context, mealType)
                }
                // Recompute tomorrow's alarms from latest logged meal pattern.
                SmartMealReminderService.refreshAlarms(context)
            } catch (e: Exception) {
                Log.w("SmartMealReminder", "Failed to deliver meal reminder", e)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
