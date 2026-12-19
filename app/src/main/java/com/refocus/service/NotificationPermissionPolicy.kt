package com.refocus.service

enum class ForegroundStartDecision(
    val shouldStartForeground: Boolean,
    val notificationVisible: Boolean
) {
    /** API < 33, or API 33+ with POST_NOTIFICATIONS granted. */
    START_WITH_VISIBLE_NOTIFICATION(shouldStartForeground = true, notificationVisible = true),

    /**
     * API 33+ with POST_NOTIFICATIONS denied.
     * Per Android documentation, denying POST_NOTIFICATIONS does NOT forbid starting a
     * foreground service: the service must still call startForeground() with a valid
     * Notification; the system suppresses the drawer notification while keeping the FGS active.
     */
    START_WITH_SUPPRESSED_NOTIFICATION(shouldStartForeground = true, notificationVisible = false),

    /** API 34+ when required FOREGROUND_SERVICE_SPECIAL_USE permission is missing. */
    STOP_MISSING_FGS_PERMISSION(shouldStartForeground = false, notificationVisible = false)
}

enum class ForegroundServiceStartResult(val isRunning: Boolean) {
    STARTED_VISIBLE(isRunning = true),
    STARTED_NOTIFICATION_SUPPRESSED(isRunning = true),
    STOPPED_MISSING_FGS_PERMISSION(isRunning = false),
    STOPPED_BACKGROUND_RESTRICTION(isRunning = false),
    STOPPED_SECURITY_EXCEPTION(isRunning = false),
    STOPPED_BY_ACTION(isRunning = false)
}

/**
 * Pure Kotlin policy for PomodoroForegroundService so Android 13+/14+ (targetSdk 35)
 * notification visibility and foreground-service permission rules are unit tested under JUnit 4.
 */
object NotificationPermissionPolicy {
    /** Android 12 (Build.VERSION_CODES.S), introduces ForegroundServiceStartNotAllowedException. */
    const val ANDROID_12_S_API = 31

    /** Android 13 (Build.VERSION_CODES.TIRAMISU). */
    const val ANDROID_13_TIRAMISU_API = 33

    /** Android 14 (Build.VERSION_CODES.UPSIDE_DOWN_CAKE). */
    const val ANDROID_14_UPSIDE_DOWN_CAKE_API = 34

    /**
     * Returns true when the foreground notification is expected to be visible in the drawer.
     * On API 32 and below, POST_NOTIFICATIONS does not exist so notifications are visible by default.
     */
    fun canPostVisibleNotification(
        sdkInt: Int,
        hasPostNotificationsPermission: Boolean
    ): Boolean {
        return sdkInt < ANDROID_13_TIRAMISU_API || hasPostNotificationsPermission
    }

    /**
     * Resolves how PomodoroForegroundService should start:
     * - Missing FOREGROUND_SERVICE_SPECIAL_USE on API 34+ stops safely.
     * - Missing POST_NOTIFICATIONS on API 33+ still starts the foreground service with a
     *   valid Notification, recording notification visibility as suppressed.
     */
    fun resolveStartDecision(
        sdkInt: Int,
        hasPostNotificationsPermission: Boolean,
        hasSpecialUseFgsPermission: Boolean = true
    ): ForegroundStartDecision {
        if (requiresSpecialUseServiceType(sdkInt) && !hasSpecialUseFgsPermission) {
            return ForegroundStartDecision.STOP_MISSING_FGS_PERMISSION
        }
        return if (canPostVisibleNotification(sdkInt, hasPostNotificationsPermission)) {
            ForegroundStartDecision.START_WITH_VISIBLE_NOTIFICATION
        } else {
            ForegroundStartDecision.START_WITH_SUPPRESSED_NOTIFICATION
        }
    }

    /**
     * Maps a successfully started decision to the observable service start result.
     */
    fun toStartedResult(decision: ForegroundStartDecision): ForegroundServiceStartResult {
        return when (decision) {
            ForegroundStartDecision.START_WITH_VISIBLE_NOTIFICATION ->
                ForegroundServiceStartResult.STARTED_VISIBLE
            ForegroundStartDecision.START_WITH_SUPPRESSED_NOTIFICATION ->
                ForegroundServiceStartResult.STARTED_NOTIFICATION_SUPPRESSED
            ForegroundStartDecision.STOP_MISSING_FGS_PERMISSION ->
                ForegroundServiceStartResult.STOPPED_MISSING_FGS_PERMISSION
        }
    }

    /**
     * Returns true when startForeground requires FOREGROUND_SERVICE_TYPE_SPECIAL_USE
     * on Android 14+ (API 34+, targetSdk 35).
     */
    /**
     * Returns true only when running on Android 12+ (API 31+) and the thrown error is
     * a ForegroundServiceStartNotAllowedException background start restriction.
     */
    fun isBackgroundStartRestriction(
        sdkInt: Int,
        isForegroundServiceStartNotAllowed: Boolean
    ): Boolean {
        return sdkInt >= ANDROID_12_S_API && isForegroundServiceStartNotAllowed
    }

    fun requiresSpecialUseServiceType(sdkInt: Int): Boolean {
        return sdkInt >= ANDROID_14_UPSIDE_DOWN_CAKE_API
    }
}
