package com.modlab.sandbox.core.common.compat

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/**
 * `POST_NOTIFICATIONS` is a runtime permission only on API 33+.
 * On API 30-32 notifications are granted by default and requesting the
 * (nonexistent) permission would be auto-denied, so callers must not launch
 * a permission request there. Version branching for notifications lives
 * here only (see docs/ANDROID11_SUPPORT_PLAN.md).
 */
object NotificationPermissionCompat {

    fun requiresRuntimePermission(sdkInt: Int = Build.VERSION.SDK_INT): Boolean {
        return sdkInt >= Build.VERSION_CODES.TIRAMISU
    }

    fun isGranted(context: Context): Boolean {
        if (!requiresRuntimePermission()) {
            return true
        }
        val result = context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
        return result == PackageManager.PERMISSION_GRANTED
    }
}
