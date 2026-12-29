package com.modlab.sandbox.engine.sandbox.pkg

import android.content.Intent
import android.content.pm.ResolveInfo
import com.modlab.sandbox.core.model.StealthPolicy
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class VirtualIntentQueryHelperTest {
    @Test
    fun `queryIntentActivities resolves virtual launcher activity and prefers enabled components`() = runTest {
        val store = VirtualPackageStore()
        store.put(samplePackage())
        val delegate = SandboxVirtualPackageDelegate(
            packageStore = store,
            resolver = VirtualComponentResolver(store),
            stealthPolicy = StealthPolicy(enabled = true),
            hostPackageName = HOST_PKG,
            activeGuestPackageName = GUEST_PKG,
        )
        val launchIntent = mockIntent(
            action = VirtualComponentResolver.ACTION_MAIN,
            categories = setOf(VirtualComponentResolver.CATEGORY_LAUNCHER),
            pkg = GUEST_PKG,
        )

        @Suppress("UNCHECKED_CAST")
        val result = delegate.resolveIntentQuery(
            "queryIntentActivities",
            launchIntent,
            emptyArray(),
        ) as List<ResolveInfo>

        assertEquals(2, result.size)
        assertEquals("com.example.guest.MainLauncherActivity", result.first().activityInfo.name)
        assertEquals(GUEST_PKG, result.first().activityInfo.packageName)
    }

    @Test
    fun `unmatched query targeting known virtual package returns empty list instead of null`() = runTest {
        val store = VirtualPackageStore()
        store.put(samplePackage())
        val delegate = SandboxVirtualPackageDelegate(
            packageStore = store,
            resolver = VirtualComponentResolver(store),
            hostPackageName = HOST_PKG,
            activeGuestPackageName = GUEST_PKG,
        )
        val missingIntent = mockIntent(action = "com.example.guest.ACTION_DOES_NOT_EXIST", pkg = GUEST_PKG)

        @Suppress("UNCHECKED_CAST")
        val result = delegate.resolveIntentQuery("queryIntentActivities", missingIntent, emptyArray())
            as? List<ResolveInfo>

        assertNotNull(result)
        assertTrue(result!!.isEmpty())
    }

    @Test
    fun `unmatched implicit query without target package returns null to allow host system resolution`() = runTest {
        val store = VirtualPackageStore()
        store.put(samplePackage())
        val delegate = SandboxVirtualPackageDelegate(
            packageStore = store,
            resolver = VirtualComponentResolver(store),
            hostPackageName = HOST_PKG,
            activeGuestPackageName = GUEST_PKG,
        )
        val browserIntent = mockIntent(action = Intent.ACTION_VIEW, scheme = "https", pkg = null)

        assertNull(delegate.resolveIntentQuery("queryIntentActivities", browserIntent, emptyArray()))
    }

    @Test
    fun `toActivityInfo preserves targetActivity for activity-alias components`() = runTest {
        val store = VirtualPackageStore()
        val alias = VirtualComponentRecord(
            packageName = GUEST_PKG,
            className = "com.example.guest.LauncherActivity.alias",
            kind = VirtualComponentKind.ACTIVITY,
            targetActivity = "com.example.guest.LauncherActivity",
        )
        val pkg = samplePackage().copy(components = samplePackage().components + alias)
        store.put(pkg)
        val delegate = SandboxVirtualPackageDelegate(
            packageStore = store,
            resolver = VirtualComponentResolver(store),
            hostPackageName = HOST_PKG,
            activeGuestPackageName = GUEST_PKG,
        )

        val info = delegate.toActivityInfo(alias, delegate.toApplicationInfo(pkg))
        assertEquals("com.example.guest.LauncherActivity.alias", info.name)
        assertEquals("com.example.guest.LauncherActivity", info.targetActivity)
    }

    private fun mockIntent(
        action: String? = null,
        categories: Set<String>? = null,
        pkg: String? = null,
        scheme: String? = null,
    ): Intent = mockk(relaxed = true) {
        every { this@mockk.action } returns action
        every { this@mockk.categories } returns categories
        every { this@mockk.`package` } returns pkg
        every { component } returns null
        every { this@mockk.scheme } returns scheme
        every { type } returns null
        every { data } returns null
    }

    private fun samplePackage(): VirtualPackageRecord = VirtualPackageRecord(
        packageName = GUEST_PKG,
        label = "Guest",
        versionName = "1.0.0",
        versionCode = 1L,
        baseApkPath = "/data/user/0/$HOST_PKG/files/modlab_sandbox/users/0/app/$GUEST_PKG/base.apk",
        nativeLibDir = "/data/user/0/$HOST_PKG/files/modlab_sandbox/users/0/lib/arm64-v8a/$GUEST_PKG",
        components = listOf(
            VirtualComponentRecord(
                packageName = GUEST_PKG,
                className = "com.example.guest.DisabledAliasActivity",
                kind = VirtualComponentKind.ACTIVITY,
                enabled = false,
                intentFilters = listOf(
                    VirtualIntentFilter(
                        actions = setOf(VirtualComponentResolver.ACTION_MAIN),
                        categories = setOf(VirtualComponentResolver.CATEGORY_LAUNCHER),
                    ),
                ),
            ),
            VirtualComponentRecord(
                packageName = GUEST_PKG,
                className = "com.example.guest.MainLauncherActivity",
                kind = VirtualComponentKind.ACTIVITY,
                enabled = true,
                intentFilters = listOf(
                    VirtualIntentFilter(
                        actions = setOf(VirtualComponentResolver.ACTION_MAIN),
                        categories = setOf(VirtualComponentResolver.CATEGORY_LAUNCHER),
                    ),
                ),
            ),
        ),
    )

    companion object {
        private const val HOST_PKG = "com.modlab.sandbox"
        private const val GUEST_PKG = "com.example.guest"
    }
}
