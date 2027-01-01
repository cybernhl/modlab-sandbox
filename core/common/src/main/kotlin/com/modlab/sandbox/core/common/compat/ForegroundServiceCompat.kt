package com.modlab.sandbox.core.common.compat

import android.os.Build

/**
 * `ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE` and the manifest
 * `foregroundServiceType="specialUse"` value exist only on API 34+.
 * On API 30-33 the manifest value parses to no type, so passing the
 * special-use type bit to `Service.startForeground(id, notification, type)`
 * can be rejected as not a subset of the declared types, leaving the stub
 * service unpromoted and exposed to the foreground-service start timeout.
 * Callers must use the two-argument `startForeground` below API 34.
 * Version branching for foreground services lives here only
 * (see docs/ANDROID11_SUPPORT_PLAN.md).
 */
object ForegroundServiceCompat {

    fun supportsSpecialUseType(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
        sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
}
