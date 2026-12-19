package com.refocus.service

import android.Manifest
import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/**
 * Foreground service keeping an active Pomodoro focus session alive.
 *
 * Android 13+/14+ (targetSdk 35) compatibility:
 * - Declares FOREGROUND_SERVICE, FOREGROUND_SERVICE_SPECIAL_USE, POST_NOTIFICATIONS, and
 *   PROPERTY_SPECIAL_USE_FGS_SUBTYPE in AndroidManifest.xml with
 *   android:foregroundServiceType="specialUse".
 * - Denying POST_NOTIFICATIONS on Android 13+ (TIRAMISU) does NOT forbid starting a
 *   foreground service. The service always builds a valid Notification and calls
 *   ServiceCompat.startForeground(...), distinguishing visible vs suppressed states via
 *   [lastStartResult].
 * - Missing FOREGROUND_SERVICE_SPECIAL_USE permission on API 34+ (UPSIDE_DOWN_CAKE) and
 *   unexpected runtime SecurityException failures are handled separately by stopping safely
 *   without crashing.
 */
class PomodoroForegroundService : Service() {

    @Volatile
    var lastStartResult: ForegroundServiceStartResult? = null
        private set

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            lastStartResult = ForegroundServiceStartResult.STOPPED_BY_ACTION
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val startDecision = NotificationPermissionPolicy.resolveStartDecision(
            sdkInt = Build.VERSION.SDK_INT,
            hasPostNotificationsPermission = isPostNotificationsGranted(),
            hasSpecialUseFgsPermission = isSpecialUseFgsPermissionGranted()
        )
        if (!startDecision.shouldStartForeground) {
            lastStartResult = ForegroundServiceStartResult.STOPPED_MISSING_FGS_PERMISSION
            stopSelf()
            return START_NOT_STICKY
        }

        // Always create the channel and supply a valid Notification even when
        // POST_NOTIFICATIONS is denied so startForeground() complies with Android 13-15 rules.
        ensureNotificationChannel()
        val notification = buildFocusNotification()
        val serviceType = if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            NotificationPermissionPolicy.requiresSpecialUseServiceType(Build.VERSION.SDK_INT)
        ) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }

        val startResult = ForegroundServiceStartExecutor.execute(
            sdkInt = Build.VERSION.SDK_INT,
            decision = startDecision,
            startAction = {
                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, serviceType)
            },
            isBackgroundStartNotAllowed = { error -> isForegroundServiceStartNotAllowed(error) }
        )
        lastStartResult = startResult
        if (!startResult.isRunning) {
            // Handle API 31+ background start restrictions and SecurityException separately
            // from Android 13+ POST_NOTIFICATIONS denial (where startResult.isRunning == true).
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun isForegroundServiceStartNotAllowed(error: Throwable): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Api31ForegroundServiceErrorClassifier.isStartNotAllowed(error)
        } else {
            false
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private object Api31ForegroundServiceErrorClassifier {
        fun isStartNotAllowed(error: Throwable): Boolean {
            return error is ForegroundServiceStartNotAllowedException
        }
    }

    private fun isPostNotificationsGranted(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun isSpecialUseFgsPermissionGranted(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.FOREGROUND_SERVICE_SPECIAL_USE
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Focus Timer",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Shows active Pomodoro focus session progress"
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    private fun buildFocusNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Re:Focus Session Active")
            .setContentText("Pomodoro focus timer is running.")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "refocus_pomodoro_channel"
        const val NOTIFICATION_ID = 1001
        const val ACTION_STOP = "com.refocus.service.action.STOP"
    }
}
