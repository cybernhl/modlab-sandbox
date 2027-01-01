package com.modlab.sandbox.engine.binder.proxies

import android.content.Intent
import android.content.pm.PackageManager
import android.os.IBinder
import com.modlab.sandbox.core.error.AppResult
import com.modlab.sandbox.engine.binder.BinderContext
import com.modlab.sandbox.engine.binder.proxies.LegacyStoragePermissionBridge.Companion.ACTION_REQUEST_PERMISSIONS
import com.modlab.sandbox.engine.binder.proxies.LegacyStoragePermissionBridge.Companion.EXTRA_REQUEST_PERMISSIONS_NAMES
import com.modlab.sandbox.engine.binder.proxies.LegacyStoragePermissionBridge.Companion.EXTRA_REQUEST_PERMISSIONS_RESULTS
import com.modlab.sandbox.engine.binder.proxies.LegacyStoragePermissionBridge.Companion.PERM_READ_EXTERNAL_STORAGE
import com.modlab.sandbox.engine.binder.proxies.LegacyStoragePermissionBridge.Companion.PERM_READ_MEDIA_AUDIO
import com.modlab.sandbox.engine.binder.proxies.LegacyStoragePermissionBridge.Companion.PERM_READ_MEDIA_IMAGES
import com.modlab.sandbox.engine.binder.proxies.LegacyStoragePermissionBridge.Companion.PERM_READ_MEDIA_VIDEO
import com.modlab.sandbox.engine.binder.proxies.LegacyStoragePermissionBridge.Companion.PERM_READ_MEDIA_VISUAL_USER_SELECTED
import com.modlab.sandbox.engine.binder.proxies.LegacyStoragePermissionBridge.Companion.PERM_WRITE_EXTERNAL_STORAGE
import com.modlab.sandbox.engine.binder.proxies.LegacyStoragePermissionBridge.Companion.RESULT_WHO_REQUEST_PERMISSIONS
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LegacyStoragePermissionBridgeTest {
    private class FakePermissionIntentAdapter : PermissionIntentAdapter {
        val actions = mutableMapOf<Intent, String>()
        val stringArrays = mutableMapOf<Intent, MutableMap<String, Array<String>>>()
        val intArrays = mutableMapOf<Intent, MutableMap<String, IntArray>>()

        fun seed(intent: Intent, action: String? = null, names: Array<String>? = null, results: IntArray? = null) {
            if (action != null) actions[intent] = action
            if (names != null) {
                stringArrays.getOrPut(intent) { mutableMapOf() }[EXTRA_REQUEST_PERMISSIONS_NAMES] = names
            }
            if (results != null) {
                intArrays.getOrPut(intent) { mutableMapOf() }[EXTRA_REQUEST_PERMISSIONS_RESULTS] = results
            }
        }

        override fun readAction(intent: Intent): String? = actions[intent]

        override fun readStringArrayExtra(intent: Intent, key: String): Array<String>? = stringArrays[intent]?.get(key)

        override fun readIntArrayExtra(intent: Intent, key: String): IntArray? = intArrays[intent]?.get(key)

        override fun cloneWithPermissions(intent: Intent, key: String, permissions: Array<String>): Intent {
            val cloned = mockk<Intent>(relaxed = true)
            actions[intent]?.let { actions[cloned] = it }
            val copiedStrings = stringArrays[intent]?.toMutableMap() ?: mutableMapOf()
            copiedStrings[key] = permissions
            stringArrays[cloned] = copiedStrings
            intArrays[intent]?.let { intArrays[cloned] = it.toMutableMap() }
            return cloned
        }

        override fun writePermissionResults(
            intent: Intent,
            namesKey: String,
            names: Array<String>,
            resultsKey: String,
            results: IntArray,
        ) {
            stringArrays.getOrPut(intent) { mutableMapOf() }[namesKey] = names
            intArrays.getOrPut(intent) { mutableMapOf() }[resultsKey] = results
        }
    }

    private class FakeResultInfo(val mRequestCode: Int, val mResultWho: String?, val mData: Intent?)

    private interface FakeActivityManager {
        fun checkPermission(permission: String, pid: Int, uid: Int): Int
    }

    private interface FakePermissionManager {
        fun checkPermission(packageName: String, permissionName: String, persistentDeviceId: String, userId: Int): Int

        fun shouldShowRequestPermissionRationale(
            permissionName: String,
            packageName: String,
            deviceId: Int,
            userId: Int,
        ): Boolean
    }

    private interface FakePackageManager {
        fun checkPermission(permName: String, packageName: String, userId: Int): Int
    }

    private interface FakeActivityTaskManager {
        fun startActivity(
            caller: Any?,
            callingPackage: String?,
            callingFeatureId: String?,
            intent: Intent?,
            resolvedType: String?,
            resultTo: IBinder?,
            resultWho: String?,
            requestCode: Int,
            flags: Int,
            profilerInfo: Any?,
            options: Any?,
        ): Int
    }

    private fun context(targetSdk: Int, deviceSdk: Int = 33) = BinderContext(
        hostPackageName = HOST_PKG,
        guestPackageName = GUEST_PKG,
        userId = 0,
        hostUid = HOST_UID,
        guestTargetSdkVersion = targetSdk,
        deviceSdkInt = deviceSdk,
    )

    @Test
    fun `modern and unset targetSdk guests bypass legacy storage bridge completely`() {
        for (sdk in listOf(33, 35, 0)) {
            val adapter = FakePermissionIntentAdapter()
            val bridge = LegacyStoragePermissionBridge(context(sdk), intentAdapter = adapter)
            val observedPerms = mutableListOf<String>()
            val amTarget = object : FakeActivityManager {
                override fun checkPermission(permission: String, pid: Int, uid: Int): Int {
                    observedPerms += permission
                    return PackageManager.PERMISSION_DENIED
                }
            }
            val amProxy = (
                ActivityManagerProxy(context(sdk), legacyStorageBridge = bridge)
                    .createProxyForTarget(amTarget) as AppResult.Success
                ).data as FakeActivityManager

            assertEquals(
                PackageManager.PERMISSION_DENIED,
                amProxy.checkPermission(PERM_READ_EXTERNAL_STORAGE, 100, HOST_UID),
            )
            assertEquals(listOf(PERM_READ_EXTERNAL_STORAGE), observedPerms)

            val pmObserved = mutableListOf<String>()
            val permTarget = object : FakePermissionManager {
                override fun checkPermission(
                    packageName: String,
                    permissionName: String,
                    persistentDeviceId: String,
                    userId: Int,
                ): Int = PackageManager.PERMISSION_DENIED

                override fun shouldShowRequestPermissionRationale(
                    permissionName: String,
                    packageName: String,
                    deviceId: Int,
                    userId: Int,
                ): Boolean {
                    pmObserved += permissionName
                    return false
                }
            }
            val permProxy = (
                PermissionManagerProxy(context(sdk), legacyStorageBridge = bridge)
                    .createProxyForTarget(permTarget) as AppResult.Success
                ).data as FakePermissionManager
            assertFalse(permProxy.shouldShowRequestPermissionRationale(PERM_READ_EXTERNAL_STORAGE, GUEST_PKG, 0, 0))
            assertEquals(listOf(PERM_READ_EXTERNAL_STORAGE), pmObserved)

            val reqIntent = mockk<Intent>(relaxed = true)
            adapter.seed(reqIntent, ACTION_REQUEST_PERMISSIONS, arrayOf(PERM_READ_EXTERNAL_STORAGE))
            val args = arrayOf<Any?>(null, HOST_PKG, null, reqIntent, null, mockk<IBinder>(), null, 7)
            assertFalse(bridge.rewriteRequestPermissionsStartArgs(args))
            assertFalse(bridge.hasPendingRequests())
        }
    }

    @Test
    fun `ActivityManagerProxy bridges legacy storage checks and preserves args and unrelated UIDs`() {
        var allFilesGranted = false
        val granted = mutableSetOf<String>()
        val bridge = LegacyStoragePermissionBridge(
            binderContext = context(30),
            isExternalStorageManager = { allFilesGranted },
        )
        val calls = mutableListOf<Pair<String, Int>>()
        val target = object : FakeActivityManager {
            override fun checkPermission(permission: String, pid: Int, uid: Int): Int {
                calls += permission to uid
                return if (permission in
                    granted
                ) {
                    PackageManager.PERMISSION_GRANTED
                } else {
                    PackageManager.PERMISSION_DENIED
                }
            }
        }
        val proxy = (
            ActivityManagerProxy(context(30), legacyStorageBridge = bridge)
                .createProxyForTarget(target) as AppResult.Success
            ).data as FakeActivityManager

        assertEquals(PackageManager.PERMISSION_DENIED, proxy.checkPermission(PERM_READ_EXTERNAL_STORAGE, 1, HOST_UID))
        assertEquals(
            listOf(
                PERM_READ_MEDIA_IMAGES,
                PERM_READ_MEDIA_VIDEO,
                PERM_READ_MEDIA_AUDIO,
                PERM_READ_MEDIA_VISUAL_USER_SELECTED,
            ),
            calls.map { it.first },
        )

        calls.clear()
        granted += PERM_READ_MEDIA_VISUAL_USER_SELECTED
        assertEquals(PackageManager.PERMISSION_GRANTED, proxy.checkPermission(PERM_READ_EXTERNAL_STORAGE, 1, HOST_UID))

        calls.clear()
        granted.clear()
        allFilesGranted = true
        assertEquals(PackageManager.PERMISSION_GRANTED, proxy.checkPermission(PERM_WRITE_EXTERNAL_STORAGE, 1, HOST_UID))
        assertTrue(calls.isEmpty())

        allFilesGranted = false
        assertEquals(PackageManager.PERMISSION_DENIED, proxy.checkPermission(PERM_READ_EXTERNAL_STORAGE, 1, 99999))
        assertEquals(listOf(PERM_READ_EXTERNAL_STORAGE to 99999), calls)
    }

    @Test
    fun `PermissionManagerProxy and PackageManagerProxy bridge legacy checks and rationale`() {
        val bridge = LegacyStoragePermissionBridge(
            binderContext = context(30),
            isExternalStorageManager = { false },
        )
        val seen = mutableListOf<Triple<String, String, String>>()
        val permTarget = object : FakePermissionManager {
            override fun checkPermission(
                packageName: String,
                permissionName: String,
                persistentDeviceId: String,
                userId: Int,
            ): Int {
                seen += Triple("check", packageName, permissionName)
                return if (permissionName == PERM_READ_MEDIA_IMAGES) {
                    PackageManager.PERMISSION_GRANTED
                } else {
                    PackageManager.PERMISSION_DENIED
                }
            }

            override fun shouldShowRequestPermissionRationale(
                permissionName: String,
                packageName: String,
                deviceId: Int,
                userId: Int,
            ): Boolean {
                seen += Triple("rationale", packageName, permissionName)
                return permissionName == PERM_READ_MEDIA_IMAGES
            }
        }
        val permProxy = (
            PermissionManagerProxy(context(30), legacyStorageBridge = bridge)
                .createProxyForTarget(permTarget) as AppResult.Success
            ).data as FakePermissionManager

        assertEquals(
            PackageManager.PERMISSION_GRANTED,
            permProxy.checkPermission(GUEST_PKG, PERM_WRITE_EXTERNAL_STORAGE, "default:0", 0),
        )
        assertTrue(seen.any { it == Triple("check", HOST_PKG, PERM_READ_MEDIA_IMAGES) })
        assertTrue(permProxy.shouldShowRequestPermissionRationale(PERM_READ_EXTERNAL_STORAGE, GUEST_PKG, 0, 0))
        assertTrue(seen.any { it == Triple("rationale", HOST_PKG, PERM_READ_MEDIA_IMAGES) })

        seen.clear()
        assertEquals(
            PackageManager.PERMISSION_DENIED,
            permProxy.checkPermission("com.other.app", PERM_READ_EXTERNAL_STORAGE, "default:0", 0),
        )
        assertEquals(listOf(Triple("check", "com.other.app", PERM_READ_EXTERNAL_STORAGE)), seen)

        val pkgTarget = object : FakePackageManager {
            override fun checkPermission(permName: String, packageName: String, userId: Int): Int =
                if (packageName == HOST_PKG && permName == PERM_READ_MEDIA_VIDEO) {
                    PackageManager.PERMISSION_GRANTED
                } else {
                    PackageManager.PERMISSION_DENIED
                }
        }
        val pkgProxy = (
            PackageManagerProxy(context(30), legacyStorageBridge = bridge)
                .createProxyForTarget(pkgTarget) as AppResult.Success
            ).data as FakePackageManager
        assertEquals(
            PackageManager.PERMISSION_GRANTED,
            pkgProxy.checkPermission(PERM_READ_EXTERNAL_STORAGE, GUEST_PKG, 0),
        )
    }

    private fun createAtmProxy(bridge: LegacyStoragePermissionBridge, onIntent: (Intent?) -> Unit) = (
        ActivityTaskManagerProxy(context(30), legacyStorageBridge = bridge)
            .createProxyForTarget(
                object : FakeActivityTaskManager {
                    override fun startActivity(
                        caller: Any?,
                        callingPackage: String?,
                        callingFeatureId: String?,
                        intent: Intent?,
                        resolvedType: String?,
                        resultTo: IBinder?,
                        resultWho: String?,
                        requestCode: Int,
                        flags: Int,
                        profilerInfo: Any?,
                        options: Any?,
                    ): Int {
                        onIntent(intent)
                        return 0
                    }
                },
            ) as AppResult.Success
        ).data as FakeActivityTaskManager

    @Test
    fun `ActivityTaskManagerProxy and rewriter roundtrip mixed grant`() {
        val adapter = FakePermissionIntentAdapter()
        val bridge = LegacyStoragePermissionBridge(
            binderContext = context(30),
            isExternalStorageManager = { false },
            intentAdapter = adapter,
        )
        val rewriter = PermissionResultTransactionRewriter(bridge)
        var capturedIntent: Intent? = null
        val atmProxy = createAtmProxy(bridge) { capturedIntent = it }

        val originalIntent = mockk<Intent>(relaxed = true)
        val originalPerms = arrayOf(PERM_CAMERA, PERM_READ_EXTERNAL_STORAGE, PERM_WRITE_EXTERNAL_STORAGE)
        adapter.seed(originalIntent, ACTION_REQUEST_PERMISSIONS, originalPerms)
        atmProxy.startActivity(
            null, GUEST_PKG, null, originalIntent, null, mockk(), RESULT_WHO_REQUEST_PERMISSIONS, 1001, 0, null, null,
        )
        assertArrayEquals(
            arrayOf(PERM_CAMERA, PERM_READ_MEDIA_IMAGES, PERM_READ_MEDIA_VIDEO, PERM_READ_MEDIA_AUDIO),
            adapter.readStringArrayExtra(capturedIntent!!, EXTRA_REQUEST_PERMISSIONS_NAMES),
        )

        val resultData = mockk<Intent>(relaxed = true)
        adapter.seed(
            resultData,
            names = arrayOf(PERM_CAMERA, PERM_READ_MEDIA_IMAGES, PERM_READ_MEDIA_VIDEO, PERM_READ_MEDIA_AUDIO),
            results = intArrayOf(0, 0, -1, -1),
        )
        assertEquals(
            1,
            rewriter.rewriteResultInfos(listOf(FakeResultInfo(1001, RESULT_WHO_REQUEST_PERMISSIONS, resultData))),
        )
        assertArrayEquals(originalPerms, adapter.readStringArrayExtra(resultData, EXTRA_REQUEST_PERMISSIONS_NAMES))
        assertArrayEquals(intArrayOf(0, 0, 0), adapter.readIntArrayExtra(resultData, EXTRA_REQUEST_PERMISSIONS_RESULTS))
        assertFalse(bridge.hasPendingRequests())
    }

    @Test
    fun `rewriter synthesizes partial photo grant and preserves full denial`() {
        val adapter = FakePermissionIntentAdapter()
        var visualSelectedGranted = true
        val bridge = LegacyStoragePermissionBridge(
            binderContext = context(30),
            isExternalStorageManager = { false },
            isVisualUserSelectedGranted = { visualSelectedGranted },
            intentAdapter = adapter,
        )
        val rewriter = PermissionResultTransactionRewriter(bridge)
        val atmProxy = createAtmProxy(bridge) {}

        val partialIntent = mockk<Intent>(relaxed = true)
        adapter.seed(partialIntent, ACTION_REQUEST_PERMISSIONS, arrayOf(PERM_READ_EXTERNAL_STORAGE))
        atmProxy.startActivity(null, GUEST_PKG, null, partialIntent, null, mockk(), null, 1002, 0, null, null)
        val partialResult = mockk<Intent>(relaxed = true)
        adapter.seed(
            partialResult,
            names = arrayOf(PERM_READ_MEDIA_IMAGES, PERM_READ_MEDIA_VIDEO, PERM_READ_MEDIA_AUDIO),
            results = intArrayOf(-1, -1, -1),
        )
        assertEquals(1, rewriter.rewriteResultInfos(listOf(FakeResultInfo(1002, null, partialResult))))
        assertArrayEquals(intArrayOf(0), adapter.readIntArrayExtra(partialResult, EXTRA_REQUEST_PERMISSIONS_RESULTS))

        visualSelectedGranted = false
        val deniedIntent = mockk<Intent>(relaxed = true)
        val perms = arrayOf(PERM_CAMERA, PERM_READ_EXTERNAL_STORAGE, PERM_WRITE_EXTERNAL_STORAGE)
        adapter.seed(deniedIntent, ACTION_REQUEST_PERMISSIONS, perms)
        atmProxy.startActivity(
            null, GUEST_PKG, null, deniedIntent, null, mockk(), RESULT_WHO_REQUEST_PERMISSIONS, 1003, 0, null, null,
        )
        val deniedResult = mockk<Intent>(relaxed = true)
        adapter.seed(
            deniedResult,
            names = arrayOf(PERM_CAMERA, PERM_READ_MEDIA_IMAGES, PERM_READ_MEDIA_VIDEO, PERM_READ_MEDIA_AUDIO),
            results = intArrayOf(-1, -1, -1, -1),
        )
        assertEquals(
            1,
            rewriter.rewriteResultInfos(listOf(FakeResultInfo(1003, RESULT_WHO_REQUEST_PERMISSIONS, deniedResult))),
        )
        assertArrayEquals(
            intArrayOf(-1, -1, -1),
            adapter.readIntArrayExtra(deniedResult, EXTRA_REQUEST_PERMISSIONS_RESULTS),
        )
    }

    @Test
    fun `canceled request clears pending state and unrelated ActivityResult is untouched`() {
        val adapter = FakePermissionIntentAdapter()
        val bridge = LegacyStoragePermissionBridge(context(30), intentAdapter = adapter)
        val rewriter = PermissionResultTransactionRewriter(bridge)

        val reqIntent = mockk<Intent>(relaxed = true)
        adapter.seed(reqIntent, ACTION_REQUEST_PERMISSIONS, arrayOf(PERM_READ_EXTERNAL_STORAGE))
        val args = arrayOf<Any?>(null, HOST_PKG, null, reqIntent, null, mockk<IBinder>(), null, 2001)
        assertTrue(bridge.rewriteRequestPermissionsStartArgs(args))
        assertTrue(bridge.hasPendingRequests())

        val unrelated = FakeResultInfo(9999, null, mockk(relaxed = true))
        assertEquals(0, rewriter.rewriteResultInfos(listOf(unrelated)))
        assertTrue(bridge.hasPendingRequests())

        val canceled = FakeResultInfo(2001, RESULT_WHO_REQUEST_PERMISSIONS, null)
        assertEquals(0, rewriter.rewriteResultInfos(listOf(canceled)))
        assertFalse(bridge.hasPendingRequests())
    }

    @Test
    fun `API 29 device passes legacy storage permissions through natively`() {
        val adapter = FakePermissionIntentAdapter()
        val bridge = LegacyStoragePermissionBridge(
            binderContext = context(targetSdk = 29, deviceSdk = 29),
            isExternalStorageManager = { false },
            intentAdapter = adapter,
        )
        val observed = mutableListOf<String>()
        val target = object : FakeActivityManager {
            override fun checkPermission(permission: String, pid: Int, uid: Int): Int {
                observed += permission
                return PackageManager.PERMISSION_GRANTED
            }
        }
        val proxy = (
            ActivityManagerProxy(context(targetSdk = 29, deviceSdk = 29), legacyStorageBridge = bridge)
                .createProxyForTarget(target) as AppResult.Success
            ).data as FakeActivityManager

        assertEquals(PackageManager.PERMISSION_GRANTED, proxy.checkPermission(PERM_READ_EXTERNAL_STORAGE, 1, HOST_UID))
        assertEquals(PackageManager.PERMISSION_GRANTED, proxy.checkPermission(PERM_WRITE_EXTERNAL_STORAGE, 1, HOST_UID))
        assertEquals(listOf(PERM_READ_EXTERNAL_STORAGE, PERM_WRITE_EXTERNAL_STORAGE), observed)

        val reqIntent = mockk<Intent>(relaxed = true)
        adapter.seed(
            reqIntent,
            ACTION_REQUEST_PERMISSIONS,
            arrayOf(PERM_READ_EXTERNAL_STORAGE, PERM_WRITE_EXTERNAL_STORAGE),
        )
        val args = arrayOf<Any?>(null, HOST_PKG, null, reqIntent, null, mockk<IBinder>(), null, 3001)
        assertFalse(bridge.rewriteRequestPermissionsStartArgs(args))
        assertFalse(bridge.hasPendingRequests())
    }

    @Test
    fun `API 30 device bridges only WRITE to the native READ grant`() {
        val adapter = FakePermissionIntentAdapter()
        val bridge = LegacyStoragePermissionBridge(
            binderContext = context(targetSdk = 29, deviceSdk = 30),
            isExternalStorageManager = { false },
            intentAdapter = adapter,
        )
        val observed = mutableListOf<String>()
        val target = object : FakeActivityManager {
            override fun checkPermission(permission: String, pid: Int, uid: Int): Int {
                observed += permission
                return if (permission == PERM_READ_EXTERNAL_STORAGE) {
                    PackageManager.PERMISSION_GRANTED
                } else {
                    PackageManager.PERMISSION_DENIED
                }
            }
        }
        val proxy = (
            ActivityManagerProxy(context(targetSdk = 29, deviceSdk = 30), legacyStorageBridge = bridge)
                .createProxyForTarget(target) as AppResult.Success
            ).data as FakeActivityManager

        assertEquals(PackageManager.PERMISSION_GRANTED, proxy.checkPermission(PERM_READ_EXTERNAL_STORAGE, 1, HOST_UID))
        assertEquals(PackageManager.PERMISSION_GRANTED, proxy.checkPermission(PERM_WRITE_EXTERNAL_STORAGE, 1, HOST_UID))
        assertEquals(listOf(PERM_READ_EXTERNAL_STORAGE, PERM_READ_EXTERNAL_STORAGE), observed)

        val readOnlyIntent = mockk<Intent>(relaxed = true)
        adapter.seed(readOnlyIntent, ACTION_REQUEST_PERMISSIONS, arrayOf(PERM_READ_EXTERNAL_STORAGE))
        val readOnlyArgs = arrayOf<Any?>(null, HOST_PKG, null, readOnlyIntent, null, mockk<IBinder>(), null, 3002)
        assertFalse(bridge.rewriteRequestPermissionsStartArgs(readOnlyArgs))

        val writeIntent = mockk<Intent>(relaxed = true)
        adapter.seed(writeIntent, ACTION_REQUEST_PERMISSIONS, arrayOf(PERM_CAMERA, PERM_WRITE_EXTERNAL_STORAGE))
        val writeArgs = arrayOf<Any?>(null, HOST_PKG, null, writeIntent, null, mockk<IBinder>(), null, 3003)
        assertTrue(bridge.rewriteRequestPermissionsStartArgs(writeArgs))
        val rewrittenIntent = writeArgs[3] as Intent
        assertArrayEquals(
            arrayOf(PERM_CAMERA, PERM_READ_EXTERNAL_STORAGE),
            adapter.readStringArrayExtra(rewrittenIntent, EXTRA_REQUEST_PERMISSIONS_NAMES),
        )

        val resultData = mockk<Intent>(relaxed = true)
        adapter.seed(
            resultData,
            names = arrayOf(PERM_CAMERA, PERM_READ_EXTERNAL_STORAGE),
            results = intArrayOf(-1, 0),
        )
        assertTrue(bridge.restorePermissionResult(3003, RESULT_WHO_REQUEST_PERMISSIONS, resultData))
        assertArrayEquals(
            arrayOf(PERM_CAMERA, PERM_WRITE_EXTERNAL_STORAGE),
            adapter.readStringArrayExtra(resultData, EXTRA_REQUEST_PERMISSIONS_NAMES),
        )
        assertArrayEquals(intArrayOf(-1, 0), adapter.readIntArrayExtra(resultData, EXTRA_REQUEST_PERMISSIONS_RESULTS))
    }

    companion object {
        private const val HOST_PKG = "com.modlab.sandbox"
        private const val GUEST_PKG = "com.example.legacy"
        private const val HOST_UID = 10426
        private const val PERM_CAMERA = "android.permission.CAMERA"
    }
}
