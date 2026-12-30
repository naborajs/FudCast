package com.apoorvdarshan.calorietracker.services.ai

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.apoorvdarshan.calorietracker.FudAIApp
import com.apoorvdarshan.calorietracker.MainActivity
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.services.NotificationService
import java.time.LocalDate
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Keeps ongoing photo meal analysis alive when the user minimizes or switches
 * away from FudCast, displaying stage progress and a Cancel action button.
 */
class PhotoAnalysisForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannels(this)
    }

    private var isForeground = false

    override fun onDestroy() {
        activeServiceSession.set(false)
        isForeground = false
        super.onDestroy()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        Log.w(TAG, "Foreground service timeout reached (fgsType=$fgsType); stopping cleanly")
        activeServiceSession.set(false)
        stopForegroundCompat()
        runCatching { NotificationManagerCompat.from(this).cancel(NOTIFICATION_ID_ONGOING) }
        stopSelf(startId)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                activeServiceSession.set(false)
                val jobId = intent.getStringExtra(EXTRA_JOB_ID)
                val app = application as? FudAIApp
                if (app != null) {
                    if (!jobId.isNullOrBlank()) {
                        app.container.photoAnalysisQueue.cancelJob(jobId)
                    } else {
                        app.container.photoAnalysisQueue.cancelActiveJob()
                    }
                }
                ensureForegroundBrieflyIfNeeded(jobId)
                stopForegroundCompat()
                runCatching { NotificationManagerCompat.from(this).cancel(NOTIFICATION_ID_ONGOING) }
                stopSelf(startId)
                return START_NOT_STICKY
            }
            ACTION_STOP -> {
                activeServiceSession.set(false)
                ensureForegroundBrieflyIfNeeded(intent.getStringExtra(EXTRA_JOB_ID))
                stopForegroundCompat()
                runCatching { NotificationManagerCompat.from(this).cancel(NOTIFICATION_ID_ONGOING) }
                stopSelf(startId)
                return START_NOT_STICKY
            }
            else -> {
                val jobId = intent?.getStringExtra(EXTRA_JOB_ID)
                if (!activeServiceSession.get()) {
                    ensureForegroundBrieflyIfNeeded(jobId)
                    stopForegroundCompat()
                    runCatching { NotificationManagerCompat.from(this).cancel(NOTIFICATION_ID_ONGOING) }
                    stopSelf(startId)
                    return START_NOT_STICKY
                }
                val title = intent?.getStringExtra(EXTRA_TITLE)
                    ?.takeIf { it.isNotBlank() }
                    ?: "Analyzing meal…"
                val text = intent?.getStringExtra(EXTRA_TEXT)
                    ?.takeIf { it.isNotBlank() }
                    ?: "We'll finish logging automatically in the background."
                val notification = buildOngoingNotification(this, jobId, title, text)
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        startForeground(
                            NOTIFICATION_ID_ONGOING,
                            notification,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                        )
                    } else {
                        startForeground(NOTIFICATION_ID_ONGOING, notification)
                    }
                    isForeground = true
                } catch (e: Exception) {
                    // Android 12+ may disallow startForeground from restricted background states.
                    activeServiceSession.set(false)
                    Log.w(TAG, "Unable to promote photo analysis service to foreground", e)
                    stopSelf(startId)
                    return START_NOT_STICKY
                }
                return START_NOT_STICKY
            }
        }
    }

    private fun ensureForegroundBrieflyIfNeeded(jobId: String?) {
        if (isForeground) return
        val notification = buildOngoingNotification(this, jobId, "Finishing meal scan…", "Wrapping up.")
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID_ONGOING,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            } else {
                startForeground(NOTIFICATION_ID_ONGOING, notification)
            }
            isForeground = true
        } catch (_: Exception) {
        }
    }

    private fun stopForegroundCompat() {
        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (_: Exception) {
        } finally {
            isForeground = false
        }
    }

    companion object {
        private const val TAG = "PhotoAnalysisFGS"

        const val CHANNEL_ANALYSIS = "fudcast_photo_analysis"
        const val CHANNEL_ANALYSIS_RESULTS = "fudcast_photo_analysis_results"

        const val ACTION_START_OR_UPDATE = "com.apoorvdarshan.calorietracker.action.PHOTO_ANALYSIS_UPDATE"
        const val ACTION_CANCEL = "com.apoorvdarshan.calorietracker.action.PHOTO_ANALYSIS_CANCEL"
        const val ACTION_STOP = "com.apoorvdarshan.calorietracker.action.PHOTO_ANALYSIS_STOP"

        const val EXTRA_JOB_ID = "extra_job_id"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_TEXT = "extra_text"

        const val NOTIFICATION_ID_ONGOING = 42001
        private const val REQUEST_OPEN_APP = 42010
        private const val REQUEST_CANCEL = 42011
        private const val REQUEST_OPEN_AUTO_LOG_BASE = 42100
        private const val REQUEST_OPEN_DRAFT_BASE = 46200
        private const val REQUEST_OPEN_FAILURE_BASE = 50300

        private val activeServiceSession = AtomicBoolean(false)

        fun ensureChannels(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val ongoing = NotificationChannel(
                CHANNEL_ANALYSIS,
                "Meal photo analysis",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows progress while FudCast analyzes meal photos in the background."
                setShowBadge(false)
            }
            val results = NotificationChannel(
                CHANNEL_ANALYSIS_RESULTS,
                "Background meal logs",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Confirms meals logged automatically while you were away."
            }
            mgr.createNotificationChannels(listOf(ongoing, results))
        }

        fun canPostNotifications(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
            return ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        }

        fun startOrUpdate(
            context: Context,
            jobId: String,
            title: String,
            text: String
        ) {
            ensureChannels(context)
            val intent = Intent(context, PhotoAnalysisForegroundService::class.java).apply {
                action = ACTION_START_OR_UPDATE
                putExtra(EXTRA_JOB_ID, jobId)
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_TEXT, text)
            }
            activeServiceSession.set(true)
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (e: Exception) {
                activeServiceSession.set(false)
                // Gracefully degrade on Android 12+ ForegroundServiceStartNotAllowedException / SecurityException.
                Log.w(TAG, "Foreground service start not allowed; updating silently if possible", e)
            }
        }

        fun updateNotificationIfRunning(
            context: Context,
            jobId: String,
            title: String,
            text: String
        ) {
            if (!activeServiceSession.get()) return
            if (!canPostNotifications(context)) return
            ensureChannels(context)
            val notification = buildOngoingNotification(context, jobId, title, text)
            try {
                NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_ONGOING, notification)
            } catch (_: SecurityException) {
            }
        }

        fun stop(context: Context) {
            val wasActive = activeServiceSession.getAndSet(false)
            if (wasActive) {
                val stopIntent = Intent(context, PhotoAnalysisForegroundService::class.java).apply {
                    action = ACTION_STOP
                }
                runCatching { context.startService(stopIntent) }
            }
            try {
                NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID_ONGOING)
            } catch (_: Exception) {
            }
        }

        fun buildOngoingNotification(
            context: Context,
            jobId: String?,
            title: String,
            text: String
        ): Notification {
            ensureChannels(context)
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openPending = PendingIntent.getActivity(
                context,
                REQUEST_OPEN_APP,
                openIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

            val cancelIntent = Intent(context, PhotoAnalysisForegroundService::class.java).apply {
                action = ACTION_CANCEL
                putExtra(EXTRA_JOB_ID, jobId)
            }
            val cancelPending = PendingIntent.getService(
                context,
                REQUEST_CANCEL,
                cancelIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

            return NotificationCompat.Builder(context, CHANNEL_ANALYSIS)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(openPending)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setProgress(0, 0, true)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .addAction(
                    android.R.drawable.ic_menu_close_clear_cancel,
                    context.getString(R.string.action_cancel),
                    cancelPending
                )
                .build()
        }

        fun postAutoLoggedNotification(
            context: Context,
            entryId: UUID,
            dishName: String,
            calories: Int,
            proteinGrams: Double,
            targetDate: LocalDate,
            isAddedToExisting: Boolean = false
        ) {
            if (!canPostNotifications(context)) return
            ensureChannels(context)
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(NotificationService.EXTRA_OPEN_REPORT_DATE, targetDate.toString())
                putExtra(NotificationService.EXTRA_OPEN_REPORT_TAB, "daily")
                putExtra("open_report_date", targetDate.toString())
                putExtra("open_entry_id", entryId.toString())
            }
            val requestCode = REQUEST_OPEN_AUTO_LOG_BASE + (entryId.hashCode() and 0x0FFF)
            val openPending = PendingIntent.getActivity(
                context,
                requestCode,
                openIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val title = if (isAddedToExisting) {
                "Added: $dishName · $calories kcal"
            } else {
                "Logged: $dishName · $calories kcal"
            }
            val proteinText = if (proteinGrams % 1.0 == 0.0) "${proteinGrams.toInt()}g" else String.format(Locale.US, "%.1fg", proteinGrams)
            val body = "Protein $proteinText · Tap to edit or delete"

            val notification = NotificationCompat.Builder(context, CHANNEL_ANALYSIS_RESULTS)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setContentIntent(openPending)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .build()
            try {
                NotificationManagerCompat.from(context).notify(requestCode, notification)
            } catch (_: SecurityException) {
            }
        }

        fun postDraftReadyNotification(
            context: Context,
            jobId: String,
            dishName: String,
            calories: Int,
            targetDate: LocalDate
        ) {
            if (!canPostNotifications(context)) return
            ensureChannels(context)
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(NotificationService.EXTRA_OPEN_REPORT_DATE, targetDate.toString())
                putExtra("open_report_date", targetDate.toString())
            }
            val requestCode = REQUEST_OPEN_DRAFT_BASE + (jobId.hashCode() and 0x0FFF)
            val openPending = PendingIntent.getActivity(
                context,
                requestCode,
                openIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_ANALYSIS_RESULTS)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("Meal ready to review")
                .setContentText("$dishName · $calories kcal · Tap to review and log")
                .setContentIntent(openPending)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build()
            try {
                NotificationManagerCompat.from(context).notify(requestCode, notification)
            } catch (_: SecurityException) {
            }
        }

        fun postFailureNotification(
            context: Context,
            jobId: String,
            message: String
        ) {
            if (!canPostNotifications(context)) return
            ensureChannels(context)
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val requestCode = REQUEST_OPEN_FAILURE_BASE + (jobId.hashCode() and 0x0FFF)
            val openPending = PendingIntent.getActivity(
                context,
                requestCode,
                openIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_ANALYSIS_RESULTS)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("Meal photo analysis failed")
                .setContentText(message)
                .setStyle(NotificationCompat.BigTextStyle().bigText(message))
                .setContentIntent(openPending)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build()
            try {
                NotificationManagerCompat.from(context).notify(requestCode, notification)
            } catch (_: SecurityException) {
            }
        }
    }
}
