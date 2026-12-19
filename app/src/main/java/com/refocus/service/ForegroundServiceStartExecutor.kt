package com.refocus.service

/**
 * Executes a foreground service start attempt and classifies platform failures distinctly:
 * - Android 12+ (API 31+) ForegroundServiceStartNotAllowedException (IllegalStateException subclass)
 *   -> [ForegroundServiceStartResult.STOPPED_BACKGROUND_RESTRICTION]
 * - [SecurityException] -> [ForegroundServiceStartResult.STOPPED_SECURITY_EXCEPTION]
 * - Missing FOREGROUND_SERVICE_SPECIAL_USE on API 34+
 *   -> [ForegroundServiceStartResult.STOPPED_MISSING_FGS_PERMISSION]
 * - Android 13+ POST_NOTIFICATIONS denied (start succeeds with suppressed notification)
 *   -> [ForegroundServiceStartResult.STARTED_NOTIFICATION_SUPPRESSED]
 *
 * Unrelated [IllegalStateException] instances are rethrown so genuine logic bugs remain visible.
 */
object ForegroundServiceStartExecutor {

    fun execute(
        sdkInt: Int,
        decision: ForegroundStartDecision,
        startAction: () -> Unit,
        isBackgroundStartNotAllowed: (Throwable) -> Boolean = { false }
    ): ForegroundServiceStartResult {
        if (!decision.shouldStartForeground) {
            return ForegroundServiceStartResult.STOPPED_MISSING_FGS_PERMISSION
        }

        return try {
            startAction()
            NotificationPermissionPolicy.toStartedResult(decision)
        } catch (_: SecurityException) {
            ForegroundServiceStartResult.STOPPED_SECURITY_EXCEPTION
        } catch (illegalStateException: IllegalStateException) {
            if (NotificationPermissionPolicy.isBackgroundStartRestriction(
                    sdkInt = sdkInt,
                    isForegroundServiceStartNotAllowed = isBackgroundStartNotAllowed(illegalStateException)
                )
            ) {
                ForegroundServiceStartResult.STOPPED_BACKGROUND_RESTRICTION
            } else {
                throw illegalStateException
            }
        }
    }
}
