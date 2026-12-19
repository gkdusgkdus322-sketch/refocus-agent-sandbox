package com.refocus.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/**
 * Foreground service keeping an active Pomodoro focus session visible.
 *
 * targetSdk 35 / Android 14+ foregroundServiceType compatibility:
 * - Declares FOREGROUND_SERVICE, FOREGROUND_SERVICE_SPECIAL_USE, and
 *   PROPERTY_SPECIAL_USE_FGS_SUBTYPE in AndroidManifest.xml with
 *   android:foregroundServiceType="specialUse".
 * - Supplies ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE on API 34+
 *   (Build.VERSION_CODES.UPSIDE_DOWN_CAKE), as enforced on targetSdk 34/35.
 * - Guards foreground notification posting with Android 13+ (TIRAMISU)
 *   POST_NOTIFICATIONS runtime permission check and catches SecurityException
 *   so the service falls back gracefully via stopSelf() instead of crashing.
 */
class PomodoroForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val startDecision = NotificationPermissionPolicy.resolveStartDecision(
            sdkInt = Build.VERSION.SDK_INT,
            hasPostNotificationsPermission = isPostNotificationsGranted()
        )
        if (startDecision == ForegroundStartDecision.FALLBACK_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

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

        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, serviceType)
        } catch (_: SecurityException) {
            // Permission revoked or foreground service start restricted at runtime (API 33-35).
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        return START_NOT_STICKY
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
