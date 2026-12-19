package com.refocus.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationPermissionPolicyTest {

    @Test
    fun apiBelow33AllowsNotificationWithoutRuntimePermission() {
        assertTrue(NotificationPermissionPolicy.canPostNotification(sdkInt = 26, hasPostNotificationsPermission = false))
        assertTrue(NotificationPermissionPolicy.canPostNotification(sdkInt = 32, hasPostNotificationsPermission = false))
        assertEquals(
            ForegroundStartDecision.START_FOREGROUND,
            NotificationPermissionPolicy.resolveStartDecision(sdkInt = 32, hasPostNotificationsPermission = false)
        )
    }

    @Test
    fun api33To35AllowsNotificationWhenPermissionGranted() {
        listOf(33, 34, 35).forEach { api ->
            assertTrue(NotificationPermissionPolicy.canPostNotification(sdkInt = api, hasPostNotificationsPermission = true))
            assertEquals(
                ForegroundStartDecision.START_FOREGROUND,
                NotificationPermissionPolicy.resolveStartDecision(sdkInt = api, hasPostNotificationsPermission = true)
            )
        }
    }

    @Test
    fun api33To35FallsBackGracefullyWhenPermissionDenied() {
        listOf(33, 34, 35).forEach { api ->
            assertFalse(NotificationPermissionPolicy.canPostNotification(sdkInt = api, hasPostNotificationsPermission = false))
            assertEquals(
                ForegroundStartDecision.FALLBACK_STOP,
                NotificationPermissionPolicy.resolveStartDecision(sdkInt = api, hasPostNotificationsPermission = false)
            )
        }
    }

    @Test
    fun requiresSpecialUseServiceTypeOnlyOnApi34AndAbove() {
        assertFalse(NotificationPermissionPolicy.requiresSpecialUseServiceType(sdkInt = 26))
        assertFalse(NotificationPermissionPolicy.requiresSpecialUseServiceType(sdkInt = 33))
        assertTrue(NotificationPermissionPolicy.requiresSpecialUseServiceType(sdkInt = 34))
        assertTrue(NotificationPermissionPolicy.requiresSpecialUseServiceType(sdkInt = 35))
    }
}
