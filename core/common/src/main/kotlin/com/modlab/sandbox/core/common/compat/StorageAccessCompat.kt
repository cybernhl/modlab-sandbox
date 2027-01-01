package com.modlab.sandbox.core.common.compat

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment

/**
 * Broad external-storage access changed shape at API 30:
 * - API 30+ uses all-files access (`MANAGE_EXTERNAL_STORAGE`), checked with
 *   [Environment.isExternalStorageManager] (added in API 30).
 * - API 29 has no all-files access. The host opts into legacy external storage
 *   (`requestLegacyExternalStorage`) and broad access is the runtime
 *   `WRITE_EXTERNAL_STORAGE` grant (which also covers reads).
 *
 * Version branching for broad storage access lives here only.
 */
object StorageAccessCompat {

    val legacyStoragePermissions: Array<String> = arrayOf(
        Manifest.permission.READ_EXTERNAL_STORAGE,
        Manifest.permission.WRITE_EXTERNAL_STORAGE,
    )

    fun supportsAllFilesAccess(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
        sdkInt >= Build.VERSION_CODES.R

    fun requiresLegacyStoragePermissions(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
        sdkInt in 1 until Build.VERSION_CODES.R

    fun isBroadStorageAccessGranted(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
        }
}
