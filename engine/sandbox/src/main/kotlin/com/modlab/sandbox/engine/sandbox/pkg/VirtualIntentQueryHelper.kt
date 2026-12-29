package com.modlab.sandbox.engine.sandbox.pkg

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.ResolveInfo
import com.modlab.sandbox.engine.binder.proxies.ParceledListSliceFilter

/**
 * Resolves both single-target (`resolveIntent`, `resolveService`) and list-returning
 * (`queryIntentActivities`, `queryIntentServices`, `queryIntentReceivers`,
 * `queryIntentContentProviders`) `IPackageManager` queries against virtual packages.
 *
 * Returning a virtual `ParceledListSlice` (including an empty slice when an intent explicitly
 * targets a known virtual package with no matching component) prevents `PackageManagerProxy` from
 * rewriting the guest package name to the host package name and leaking host components such as
 * `com.modlab.sandbox.MainActivity` into guest processes.
 */
internal object VirtualIntentQueryHelper {
    private val SINGLE_RESOLVE_METHODS = setOf("resolveIntent", "resolveService")

    fun resolve(
        methodName: String,
        intent: Intent,
        includeMetaData: Boolean,
        userId: Int,
        activeGuestPackageName: String?,
        resolver: VirtualComponentResolver,
        packageLookup: (String) -> VirtualPackageRecord?,
        appInfoFactory: (VirtualPackageRecord, Boolean) -> ApplicationInfo,
        resolveInfoFactory: (VirtualComponentRecord, ApplicationInfo, Boolean) -> ResolveInfo,
    ): Any? {
        val kind = intentMethodToKind(methodName) ?: return null
        val component = intent.component
        val explicitPackage = component?.packageName ?: intent.`package`
        val query = VirtualIntentQuery(
            action = intent.action,
            categories = intent.categories?.toSet().orEmpty(),
            packageName = explicitPackage,
            className = component?.className,
            scheme = intent.scheme,
            mimeType = intent.type,
            authority = intent.data?.host,
        )
        val matches = resolver.resolveByQuery(query, kind, userId)
            .sortedByDescending { it.enabled }
        val appInfoCache = HashMap<String, ApplicationInfo>()
        val resolvedInfos = matches.mapNotNull { match ->
            val pkg = packageLookup(match.packageName) ?: return@mapNotNull null
            val appInfo = appInfoCache.getOrPut(pkg.packageName) { appInfoFactory(pkg, includeMetaData) }
            resolveInfoFactory(match, appInfo, includeMetaData)
        }
        return if (methodName in SINGLE_RESOLVE_METHODS) {
            resolvedInfos.firstOrNull()
        } else {
            val targetsKnownVirtual = !explicitPackage.isNullOrBlank() &&
                (explicitPackage == activeGuestPackageName || packageLookup(explicitPackage) != null)
            when {
                resolvedInfos.isNotEmpty() -> ParceledListSliceFilter.wrapAsParceledListSlice(resolvedInfos)
                targetsKnownVirtual -> ParceledListSliceFilter.wrapAsParceledListSlice(emptyList<ResolveInfo>())
                else -> null
            }
        }
    }

    private fun intentMethodToKind(methodName: String): VirtualComponentKind? = when (methodName) {
        "resolveIntent", "queryIntentActivities" -> VirtualComponentKind.ACTIVITY
        "resolveService", "queryIntentServices" -> VirtualComponentKind.SERVICE
        "queryIntentReceivers" -> VirtualComponentKind.RECEIVER
        "queryIntentContentProviders" -> VirtualComponentKind.PROVIDER
        else -> null
    }
}
