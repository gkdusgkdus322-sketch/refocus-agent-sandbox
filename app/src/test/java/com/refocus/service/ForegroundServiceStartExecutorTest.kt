package com.refocus.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ForegroundServiceStartExecutorTest {

    @Test
    fun api30AndBelowStartsForegroundSuccessfully() {
        var started = false
        val result = ForegroundServiceStartExecutor.execute(
            sdkInt = 30,
            decision = ForegroundStartDecision.START_WITH_VISIBLE_NOTIFICATION,
            startAction = { started = true }
        )

        assertTrue(started)
        assertEquals(ForegroundServiceStartResult.STARTED_VISIBLE, result)
        assertTrue(result.isRunning)
    }

    @Test
    fun api31AndAboveStartsForegroundSuccessfully() {
        listOf(31, 33, 34, 35).forEach { api ->
            var started = false
            val result = ForegroundServiceStartExecutor.execute(
                sdkInt = api,
                decision = ForegroundStartDecision.START_WITH_VISIBLE_NOTIFICATION,
                startAction = { started = true }
            )

            assertTrue(started)
            assertEquals(ForegroundServiceStartResult.STARTED_VISIBLE, result)
            assertTrue(result.isRunning)
        }
    }

    @Test
    fun api31AndAboveMapsBackgroundStartRestrictionSeparately() {
        listOf(31, 33, 34, 35).forEach { api ->
            val simulatedRestriction = IllegalStateException("Background FGS start denied")
            val result = ForegroundServiceStartExecutor.execute(
                sdkInt = api,
                decision = ForegroundStartDecision.START_WITH_VISIBLE_NOTIFICATION,
                startAction = { throw simulatedRestriction },
                isBackgroundStartNotAllowed = { error -> error === simulatedRestriction }
            )

            assertEquals(ForegroundServiceStartResult.STOPPED_BACKGROUND_RESTRICTION, result)
            assertFalse(result.isRunning)
        }
    }

    @Test(expected = IllegalStateException::class)
    fun unrelatedIllegalStateExceptionIsNotSwallowed() {
        ForegroundServiceStartExecutor.execute(
            sdkInt = 34,
            decision = ForegroundStartDecision.START_WITH_VISIBLE_NOTIFICATION,
            startAction = { throw IllegalStateException("Unrelated bug") },
            isBackgroundStartNotAllowed = { false }
        )
    }

    @Test(expected = IllegalStateException::class)
    fun api30AndBelowDoesNotClassifyIllegalStateAsBackgroundRestriction() {
        ForegroundServiceStartExecutor.execute(
            sdkInt = 30,
            decision = ForegroundStartDecision.START_WITH_VISIBLE_NOTIFICATION,
            startAction = { throw IllegalStateException("Legacy error") },
            isBackgroundStartNotAllowed = { true }
        )
    }

    @Test
    fun securityExceptionMapsSeparatelyFromBackgroundRestriction() {
        val result = ForegroundServiceStartExecutor.execute(
            sdkInt = 34,
            decision = ForegroundStartDecision.START_WITH_VISIBLE_NOTIFICATION,
            startAction = { throw SecurityException("Permission revoked") },
            isBackgroundStartNotAllowed = { true }
        )

        assertEquals(ForegroundServiceStartResult.STOPPED_SECURITY_EXCEPTION, result)
        assertFalse(result.isRunning)
    }

    @Test
    fun android13PlusDeniedPostNotificationsStillReportsServiceRunning() {
        val decision = NotificationPermissionPolicy.resolveStartDecision(
            sdkInt = 33,
            hasPostNotificationsPermission = false,
            hasSpecialUseFgsPermission = true
        )
        var started = false
        val result = ForegroundServiceStartExecutor.execute(
            sdkInt = 33,
            decision = decision,
            startAction = { started = true }
        )

        assertTrue(started)
        assertEquals(ForegroundServiceStartResult.STARTED_NOTIFICATION_SUPPRESSED, result)
        assertTrue(result.isRunning)
    }

    @Test
    fun missingSpecialUseFgsPermissionStopsWithoutCallingStartAction() {
        val decision = NotificationPermissionPolicy.resolveStartDecision(
            sdkInt = 35,
            hasPostNotificationsPermission = true,
            hasSpecialUseFgsPermission = false
        )
        var started = false
        val result = ForegroundServiceStartExecutor.execute(
            sdkInt = 35,
            decision = decision,
            startAction = { started = true }
        )

        assertFalse(started)
        assertEquals(ForegroundServiceStartResult.STOPPED_MISSING_FGS_PERMISSION, result)
        assertFalse(result.isRunning)
    }
}
