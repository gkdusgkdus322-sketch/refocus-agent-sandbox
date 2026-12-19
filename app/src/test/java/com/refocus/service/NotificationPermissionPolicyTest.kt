package com.refocus.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationPermissionPolicyTest {

    @Test
    fun apiBelow33StartsForegroundWithVisibleNotificationWithoutRuntimePermission() {
        listOf(26, 32).forEach { api ->
            assertTrue(
                NotificationPermissionPolicy.canPostVisibleNotification(
                    sdkInt = api,
                    hasPostNotificationsPermission = false
                )
            )
            val decision = NotificationPermissionPolicy.resolveStartDecision(
                sdkInt = api,
                hasPostNotificationsPermission = false,
                hasSpecialUseFgsPermission = false
            )
            assertEquals(ForegroundStartDecision.START_WITH_VISIBLE_NOTIFICATION, decision)
            assertTrue(decision.shouldStartForeground)
            assertTrue(decision.notificationVisible)
            assertEquals(
                ForegroundServiceStartResult.STARTED_VISIBLE,
                NotificationPermissionPolicy.toStartedResult(decision)
            )
        }
    }

    @Test
    fun api33To35StartsForegroundWithVisibleNotificationWhenPermissionGranted() {
        listOf(33, 34, 35).forEach { api ->
            assertTrue(
                NotificationPermissionPolicy.canPostVisibleNotification(
                    sdkInt = api,
                    hasPostNotificationsPermission = true
                )
            )
            val decision = NotificationPermissionPolicy.resolveStartDecision(
                sdkInt = api,
                hasPostNotificationsPermission = true,
                hasSpecialUseFgsPermission = true
            )
            assertEquals(ForegroundStartDecision.START_WITH_VISIBLE_NOTIFICATION, decision)
            assertTrue(decision.shouldStartForeground)
            assertTrue(decision.notificationVisible)
            assertEquals(
                ForegroundServiceStartResult.STARTED_VISIBLE,
                NotificationPermissionPolicy.toStartedResult(decision)
            )
        }
    }

    @Test
    fun api33To35StillStartsForegroundWhenPostNotificationsDenied() {
        listOf(33, 34, 35).forEach { api ->
            assertFalse(
                NotificationPermissionPolicy.canPostVisibleNotification(
                    sdkInt = api,
                    hasPostNotificationsPermission = false
                )
            )
            val decision = NotificationPermissionPolicy.resolveStartDecision(
                sdkInt = api,
                hasPostNotificationsPermission = false,
                hasSpecialUseFgsPermission = true
            )
            assertEquals(ForegroundStartDecision.START_WITH_SUPPRESSED_NOTIFICATION, decision)
            assertTrue(decision.shouldStartForeground)
            assertFalse(decision.notificationVisible)
            assertEquals(
                ForegroundServiceStartResult.STARTED_NOTIFICATION_SUPPRESSED,
                NotificationPermissionPolicy.toStartedResult(decision)
            )
        }
    }

    @Test
    fun api34And35StopSeparatelyWhenSpecialUseFgsPermissionIsMissing() {
        listOf(34, 35).forEach { api ->
            val decision = NotificationPermissionPolicy.resolveStartDecision(
                sdkInt = api,
                hasPostNotificationsPermission = true,
                hasSpecialUseFgsPermission = false
            )
            assertEquals(ForegroundStartDecision.STOP_MISSING_FGS_PERMISSION, decision)
            assertFalse(decision.shouldStartForeground)
            assertFalse(decision.notificationVisible)
            assertEquals(
                ForegroundServiceStartResult.STOPPED_MISSING_FGS_PERMISSION,
                NotificationPermissionPolicy.toStartedResult(decision)
            )
        }
    }

    @Test
    fun api33DoesNotStopWhenSpecialUsePermissionFlagIsFalse() {
        val decision = NotificationPermissionPolicy.resolveStartDecision(
            sdkInt = 33,
            hasPostNotificationsPermission = false,
            hasSpecialUseFgsPermission = false
        )
        assertEquals(ForegroundStartDecision.START_WITH_SUPPRESSED_NOTIFICATION, decision)
        assertTrue(decision.shouldStartForeground)
        assertFalse(decision.notificationVisible)
    }

    @Test
    fun requiresSpecialUseServiceTypeOnlyOnApi34AndAbove() {
        assertFalse(NotificationPermissionPolicy.requiresSpecialUseServiceType(sdkInt = 26))
        assertFalse(NotificationPermissionPolicy.requiresSpecialUseServiceType(sdkInt = 33))
        assertTrue(NotificationPermissionPolicy.requiresSpecialUseServiceType(sdkInt = 34))
        assertTrue(NotificationPermissionPolicy.requiresSpecialUseServiceType(sdkInt = 35))
    }
}
