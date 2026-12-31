package com.modlab.sandbox.core.common.compat

import android.os.Build
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class NotificationPermissionCompatTest {

    @Test
    fun `runtime permission is not required below API 33`() {
        assertFalse(NotificationPermissionCompat.requiresRuntimePermission(30))
        assertFalse(NotificationPermissionCompat.requiresRuntimePermission(31))
        assertFalse(NotificationPermissionCompat.requiresRuntimePermission(32))
    }

    @Test
    fun `runtime permission is required from API 33`() {
        assertTrue(NotificationPermissionCompat.requiresRuntimePermission(Build.VERSION_CODES.TIRAMISU))
        assertTrue(NotificationPermissionCompat.requiresRuntimePermission(34))
        assertTrue(NotificationPermissionCompat.requiresRuntimePermission(35))
    }
}
