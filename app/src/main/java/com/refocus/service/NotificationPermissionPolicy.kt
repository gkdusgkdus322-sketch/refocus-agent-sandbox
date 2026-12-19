package com.refocus.service

enum class ForegroundStartDecision {
    START_FOREGROUND,
    FALLBACK_STOP
}

/**
 * Pure Kotlin permission policy for PomodoroForegroundService so API-level gating
 * can be unit tested deterministically under JUnit 4 without Robolectric.
 */
object NotificationPermissionPolicy {
    /** Android 13 (Build.VERSION_CODES.TIRAMISU). */
    const val ANDROID_13_TIRAMISU_API = 33

    /** Android 14 (Build.VERSION_CODES.UPSIDE_DOWN_CAKE). */
    const val ANDROID_14_UPSIDE_DOWN_CAKE_API = 34

    /**
     * Posting a foreground notification requires runtime POST_NOTIFICATIONS permission
     * starting on Android 13 (API 33). On API 32 and below it is allowed by default.
     */
    fun canPostNotification(
        sdkInt: Int,
        hasPostNotificationsPermission: Boolean
    ): Boolean {
        return sdkInt < ANDROID_13_TIRAMISU_API || hasPostNotificationsPermission
    }

    /**
     * Decides whether the service may enter foreground mode or should stop gracefully.
     */
    fun resolveStartDecision(
        sdkInt: Int,
        hasPostNotificationsPermission: Boolean
    ): ForegroundStartDecision {
        return if (canPostNotification(sdkInt, hasPostNotificationsPermission)) {
            ForegroundStartDecision.START_FOREGROUND
        } else {
            ForegroundStartDecision.FALLBACK_STOP
        }
    }

    /**
     * Returns true when startForeground requires FOREGROUND_SERVICE_TYPE_SPECIAL_USE
     * on Android 14+ (API 34+, targetSdk 35).
     */
    fun requiresSpecialUseServiceType(sdkInt: Int): Boolean {
        return sdkInt >= ANDROID_14_UPSIDE_DOWN_CAKE_API
    }
}
