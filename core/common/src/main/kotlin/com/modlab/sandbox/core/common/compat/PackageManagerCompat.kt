package com.modlab.sandbox.core.common.compat

import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Build

/**
 * PackageManager flag-object APIs (`*Flags.of`) exist only on API 33+.
 * On API 30-32 the legacy int-flag overloads are used instead.
 * Version branching for PackageManager lives here only (see docs/ANDROID11_SUPPORT_PLAN.md).
 */
// SDK_INT == 0 (JVM unit tests) takes the API 33+ path against fakes; real devices are guarded.
@SuppressLint("NewApi")
@Suppress("DEPRECATION")
object PackageManagerCompat {

    fun getPackageInfo(pm: PackageManager, packageName: String, flags: Long): PackageInfo =
        if ((Build.VERSION.SDK_INT == 0 || Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)) {
            pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags))
        } else {
            pm.getPackageInfo(packageName, flags.toInt())
        }

    fun getApplicationInfo(pm: PackageManager, packageName: String, flags: Long): ApplicationInfo =
        if ((Build.VERSION.SDK_INT == 0 || Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)) {
            pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(flags))
        } else {
            pm.getApplicationInfo(packageName, flags.toInt())
        }

    fun getInstalledPackages(pm: PackageManager, flags: Long): List<PackageInfo> =
        if ((Build.VERSION.SDK_INT == 0 || Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)) {
            pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(flags))
        } else {
            pm.getInstalledPackages(flags.toInt())
        }

    fun getPackageArchiveInfo(pm: PackageManager, archiveFilePath: String, flags: Long): PackageInfo? =
        if ((Build.VERSION.SDK_INT == 0 || Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)) {
            pm.getPackageArchiveInfo(archiveFilePath, PackageManager.PackageInfoFlags.of(flags))
        } else {
            pm.getPackageArchiveInfo(archiveFilePath, flags.toInt())
        }

    fun queryIntentActivities(pm: PackageManager, intent: Intent, flags: Long): List<ResolveInfo> =
        if ((Build.VERSION.SDK_INT == 0 || Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(flags))
        } else {
            pm.queryIntentActivities(intent, flags.toInt())
        }
}
