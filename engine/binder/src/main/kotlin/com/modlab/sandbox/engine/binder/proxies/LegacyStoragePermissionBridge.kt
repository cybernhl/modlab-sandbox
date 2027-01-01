package com.modlab.sandbox.engine.binder.proxies

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.IBinder
import com.modlab.sandbox.engine.binder.BinderContext
import com.modlab.sandbox.engine.binder.InvocationContext
import com.modlab.sandbox.engine.binder.RewriteOptions

/**
 * Abstraction over Android [Intent] extra reads/writes so [LegacyStoragePermissionBridge]
 * can be unit-tested on the JVM without Robolectric.
 */
interface PermissionIntentAdapter {
    fun readAction(intent: Intent): String?

    fun readStringArrayExtra(intent: Intent, key: String): Array<String>?

    fun readIntArrayExtra(intent: Intent, key: String): IntArray?

    fun cloneWithPermissions(intent: Intent, key: String, permissions: Array<String>): Intent

    fun writePermissionResults(
        intent: Intent,
        namesKey: String,
        names: Array<String>,
        resultsKey: String,
        results: IntArray,
    )
}

object AndroidPermissionIntentAdapter : PermissionIntentAdapter {
    override fun readAction(intent: Intent): String? = intent.action

    override fun readStringArrayExtra(intent: Intent, key: String): Array<String>? =
        runCatching { intent.getStringArrayExtra(key) }.getOrNull()

    override fun readIntArrayExtra(intent: Intent, key: String): IntArray? =
        runCatching { intent.getIntArrayExtra(key) }.getOrNull()

    override fun cloneWithPermissions(intent: Intent, key: String, permissions: Array<String>): Intent =
        Intent(intent).apply {
            putExtra(key, permissions)
        }

    override fun writePermissionResults(
        intent: Intent,
        namesKey: String,
        names: Array<String>,
        resultsKey: String,
        results: IntArray,
    ) {
        intent.putExtra(namesKey, names)
        intent.putExtra(resultsKey, results)
    }
}

/**
 * Generic compatibility bridge for legacy guests (`targetSdk <= 32`) running inside ModLab's
 * `targetSdk = 35` host process. The mapping depends on the device API level:
 * - API 29: `READ_EXTERNAL_STORAGE` / `WRITE_EXTERNAL_STORAGE` are native runtime
 *   permissions (the host declares both and opts into legacy external storage), so
 *   checks and requests pass through untouched. Translating them to `READ_MEDIA_*`
 *   would target permissions that do not exist yet and always be denied.
 * - API 30-32: `READ_EXTERNAL_STORAGE` is still native; `WRITE_EXTERNAL_STORAGE` no
 *   longer exists, so write checks/requests bridge to the read grant or all-files access.
 * - API 33+: requesting the legacy permissions on a `targetSdk >= 33` host is silently
 *   auto-denied with no dialog, so checks/requests translate to `READ_MEDIA_*` /
 *   partial access / all-files access, and results are restored to the legacy names.
 *
 * Guests with `targetSdk >= 33` (or unset) bypass this bridge completely with zero behavior change.
 */
class LegacyStoragePermissionBridge(
    private val binderContext: BinderContext,
    private val isExternalStorageManager: () -> Boolean = ::defaultIsExternalStorageManager,
    private val isVisualUserSelectedGranted: () -> Boolean = { false },
    private val intentAdapter: PermissionIntentAdapter = AndroidPermissionIntentAdapter,
) {
    private data class PendingPermissionRequest(
        val requestCode: Int?,
        val originalPermissions: List<String>,
        val rewrittenPermissions: List<String>,
    )

    private val pendingLock = Any()
    private val pendingRequests = ArrayDeque<PendingPermissionRequest>()

    private enum class BridgeMode {
        NATIVE_LEGACY,
        SCOPED_LEGACY,
        MEDIA,
    }

    // SDK_INT is 0 in JVM unit tests; treat it as a modern device so the media
    // translation path stays exercised against fakes.
    private val bridgeMode: BridgeMode
        get() = when (binderContext.deviceSdkInt) {
            in 1..Build.VERSION_CODES.Q -> BridgeMode.NATIVE_LEGACY
            in Build.VERSION_CODES.R..Build.VERSION_CODES.S_V2 -> BridgeMode.SCOPED_LEGACY
            else -> BridgeMode.MEDIA
        }

    fun hasPendingRequests(): Boolean = synchronized(pendingLock) { pendingRequests.isNotEmpty() }

    /**
     * Bridges a legacy storage permission check for the active guest identity.
     *
     * Returns `null` when the invocation is not eligible for bridging so the caller proceeds normally.
     */
    fun interceptCheckPermission(
        invocation: InvocationContext,
        rewriteOptions: RewriteOptions = RewriteOptions.PACKAGE_AND_ATTRIBUTION_ONLY,
    ): Any? {
        val permIndex = if (binderContext.isLegacyStorageGuest) {
            invocation.args.indexOfFirst { it is String && it in LEGACY_STORAGE_PERMISSIONS }
        } else {
            -1
        }
        if (permIndex < 0 || !isSelfPermissionCheck(invocation, permIndex)) return null
        return when (bridgeMode) {
            // API 29 grants the legacy permissions natively; never translate them.
            BridgeMode.NATIVE_LEGACY -> null
            BridgeMode.SCOPED_LEGACY -> interceptScopedLegacyCheck(invocation, permIndex, rewriteOptions)
            BridgeMode.MEDIA -> interceptMediaCheck(invocation, permIndex, rewriteOptions)
        }
    }

    // API 30-32 still grants READ_EXTERNAL_STORAGE natively; only the removed
    // WRITE_EXTERNAL_STORAGE needs bridging to the read grant / all-files access.
    private fun interceptScopedLegacyCheck(
        invocation: InvocationContext,
        permIndex: Int,
        rewriteOptions: RewriteOptions,
    ): Any? = when {
        invocation.args[permIndex] == PERM_READ_EXTERNAL_STORAGE -> null
        isExternalStorageManager() -> PackageManager.PERMISSION_GRANTED
        else -> probeStoragePermissions(
            invocation,
            permIndex,
            rewriteOptions,
            listOf(PERM_READ_EXTERNAL_STORAGE),
        )
    }

    private fun interceptMediaCheck(
        invocation: InvocationContext,
        permIndex: Int,
        rewriteOptions: RewriteOptions,
    ): Int = if (isExternalStorageManager()) {
        PackageManager.PERMISSION_GRANTED
    } else {
        probeStoragePermissions(
            invocation,
            permIndex,
            rewriteOptions,
            MODERN_STORAGE_CHECK_PERMISSIONS,
        )
    }

    private fun probeStoragePermissions(
        invocation: InvocationContext,
        permIndex: Int,
        rewriteOptions: RewriteOptions,
        probePermissions: List<String>,
    ): Int {
        invocation.rewriteArgs(rewriteOptions)
        val originalPerm = invocation.args[permIndex]
        return try {
            val granted = probePermissions.any { probePerm ->
                invocation.args[permIndex] = probePerm
                invocation.proceed() == PackageManager.PERMISSION_GRANTED
            }
            if (granted) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED
        } finally {
            invocation.args[permIndex] = originalPerm
        }
    }

    /**
     * Convenience wrapper that either returns the bridged permission check result or rewrites
     * arguments and proceeds with the underlying Binder call.
     */
    fun interceptCheckPermissionOrProceed(
        invocation: InvocationContext,
        options: RewriteOptions = RewriteOptions.DEFAULT,
    ): Any? = interceptCheckPermission(invocation, options) ?: run {
        invocation.rewriteArgs(options)
        invocation.proceed()
    }

    /**
     * Rewrites legacy storage permission arguments in `shouldShowRequestPermissionRationale`
     * to the permission that actually exists on this device (`READ_MEDIA_IMAGES` on
     * API 33+, `READ_EXTERNAL_STORAGE` for write checks on API 30-32, untouched on API 29).
     */
    fun rewriteRationalePermissionArg(invocation: InvocationContext): Boolean {
        if (!binderContext.isLegacyStorageGuest) return false
        val replacement = when (bridgeMode) {
            BridgeMode.NATIVE_LEGACY -> return false
            BridgeMode.SCOPED_LEGACY -> PERM_READ_EXTERNAL_STORAGE
            BridgeMode.MEDIA -> PERM_READ_MEDIA_IMAGES
        }
        var changed = false
        for (index in invocation.args.indices) {
            val arg = invocation.args[index]
            val shouldRewrite = when (bridgeMode) {
                BridgeMode.SCOPED_LEGACY -> arg == PERM_WRITE_EXTERNAL_STORAGE
                else -> arg is String && arg in LEGACY_STORAGE_PERMISSIONS
            }
            if (shouldRewrite) {
                invocation.args[index] = replacement
                changed = true
            }
        }
        return changed
    }

    /**
     * Rewrites outgoing `ACTION_REQUEST_PERMISSIONS` Intents inside `IActivityTaskManager.startActivity*`
     * arguments when a legacy guest requests `READ/WRITE_EXTERNAL_STORAGE`.
     */
    fun rewriteRequestPermissionsStartArgs(args: Array<Any?>): Boolean {
        val intentIndex = if (binderContext.isLegacyStorageGuest && bridgeMode != BridgeMode.NATIVE_LEGACY) {
            args.indexOfFirst { arg ->
                arg is Intent && intentAdapter.readAction(arg) == ACTION_REQUEST_PERMISSIONS
            }
        } else {
            -1
        }
        val intent = args.getOrNull(intentIndex) as? Intent ?: return false
        val originalNames = intentAdapter.readStringArrayExtra(intent, EXTRA_REQUEST_PERMISSIONS_NAMES)
        val shouldRewrite = !originalNames.isNullOrEmpty() && when (bridgeMode) {
            // READ_EXTERNAL_STORAGE is native on API 30-32; only WRITE needs a dialog substitute.
            BridgeMode.SCOPED_LEGACY -> PERM_WRITE_EXTERNAL_STORAGE in originalNames
            else -> originalNames.any { it in LEGACY_STORAGE_PERMISSIONS }
        }
        if (!shouldRewrite) return false

        val rewrittenNames = expandLegacyPermissions(originalNames)
        recordPending(
            PendingPermissionRequest(
                requestCode = extractRequestCode(args, intentIndex),
                originalPermissions = originalNames.toList(),
                rewrittenPermissions = rewrittenNames,
            ),
        )
        args[intentIndex] = intentAdapter.cloneWithPermissions(
            intent = intent,
            key = EXTRA_REQUEST_PERMISSIONS_NAMES,
            permissions = rewrittenNames.toTypedArray(),
        )
        return true
    }

    /**
     * Restores the original legacy permission names and synthesized grant results onto an incoming
     * `ActivityResultItem` permission result [Intent].
     */
    fun restorePermissionResult(requestCode: Int, resultWho: String?, data: Intent?): Boolean {
        if (!hasPendingRequests()) return false
        if (data == null) {
            if (resultWho == RESULT_WHO_REQUEST_PERMISSIONS) {
                consumePendingByRequestCode(requestCode)
            }
            return false
        }
        val returnedNames = intentAdapter.readStringArrayExtra(data, EXTRA_REQUEST_PERMISSIONS_NAMES)
        val returnedResults = intentAdapter.readIntArrayExtra(data, EXTRA_REQUEST_PERMISSIONS_RESULTS)
        val pending = if (returnedNames != null && returnedResults != null) {
            consumeMatchingPending(requestCode, returnedNames)
        } else {
            null
        }
        return if (pending != null && returnedNames != null && returnedResults != null) {
            applyRestoredPermissionResults(data, pending, returnedNames, returnedResults)
            true
        } else {
            false
        }
    }

    private fun applyRestoredPermissionResults(
        data: Intent,
        pending: PendingPermissionRequest,
        returnedNames: Array<String>,
        returnedResults: IntArray,
    ) {
        val resultMap = returnedNames.indices.associate { idx ->
            returnedNames[idx] to returnedResults.getOrElse(idx) { PackageManager.PERMISSION_DENIED }
        }
        val legacyGranted = when (bridgeMode) {
            BridgeMode.SCOPED_LEGACY ->
                resultMap[PERM_READ_EXTERNAL_STORAGE] == PackageManager.PERMISSION_GRANTED ||
                    isExternalStorageManager()
            else ->
                MODERN_STORAGE_CHECK_PERMISSIONS.any { resultMap[it] == PackageManager.PERMISSION_GRANTED } ||
                    isExternalStorageManager() ||
                    isVisualUserSelectedGranted()
        }

        val restoredNames = pending.originalPermissions.toTypedArray()
        val restoredResults = IntArray(pending.originalPermissions.size) { idx ->
            val perm = pending.originalPermissions[idx]
            if (perm in LEGACY_STORAGE_PERMISSIONS) {
                if (legacyGranted) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED
            } else {
                resultMap[perm] ?: PackageManager.PERMISSION_DENIED
            }
        }
        intentAdapter.writePermissionResults(
            intent = data,
            namesKey = EXTRA_REQUEST_PERMISSIONS_NAMES,
            names = restoredNames,
            resultsKey = EXTRA_REQUEST_PERMISSIONS_RESULTS,
            results = restoredResults,
        )
    }

    private fun isSelfPermissionCheck(invocation: InvocationContext, permIndex: Int): Boolean {
        val packageArg = invocation.args.withIndex().firstOrNull { (idx, arg) ->
            idx != permIndex && arg is String && looksLikePackageName(arg)
        }?.value as? String
        if (packageArg != null) {
            return packageArg == binderContext.guestPackageName || packageArg == binderContext.hostPackageName
        }
        val hostUid = binderContext.hostUid
        if (hostUid <= 0) return true
        val intArgs = invocation.args.filterIsInstance<Int>()
        return when {
            invocation.method.name == "checkUidPermission" -> intArgs.firstOrNull()?.let { it == hostUid } ?: true
            intArgs.size >= 2 -> intArgs[1] == hostUid
            else -> true
        }
    }

    private fun looksLikePackageName(value: String): Boolean =
        '.' in value && ':' !in value && !value.startsWith("android.permission.")

    private fun expandLegacyPermissions(original: Array<String>): List<String> {
        val expanded = LinkedHashSet<String>()
        for (perm in original) {
            when {
                bridgeMode == BridgeMode.SCOPED_LEGACY && perm == PERM_WRITE_EXTERNAL_STORAGE ->
                    expanded.add(PERM_READ_EXTERNAL_STORAGE)
                bridgeMode == BridgeMode.MEDIA && perm in LEGACY_STORAGE_PERMISSIONS ->
                    expanded.addAll(MODERN_MEDIA_REQUEST_PERMISSIONS)
                else -> expanded.add(perm)
            }
        }
        return expanded.toList()
    }

    private fun extractRequestCode(args: Array<Any?>, intentIndex: Int): Int? {
        for (index in (intentIndex + 1) until args.size) {
            if (args[index] is IBinder) {
                return args.getOrNull(index + 2) as? Int
            }
        }
        return null
    }

    private fun recordPending(entry: PendingPermissionRequest) {
        synchronized(pendingLock) {
            while (pendingRequests.size >= MAX_PENDING_REQUESTS) {
                pendingRequests.removeFirst()
            }
            pendingRequests.addLast(entry)
        }
    }

    private fun consumePendingByRequestCode(requestCode: Int) {
        synchronized(pendingLock) {
            val idx = pendingRequests.indexOfLast { it.requestCode == requestCode }
            if (idx >= 0) pendingRequests.removeAt(idx)
        }
    }

    private fun consumeMatchingPending(requestCode: Int, returnedNames: Array<String>): PendingPermissionRequest? =
        synchronized(pendingLock) {
            val byCodeIdx = pendingRequests.indexOfLast { it.requestCode == requestCode }
            val matchedIdx = if (byCodeIdx >= 0) {
                byCodeIdx
            } else {
                val returnedList = returnedNames.toList()
                pendingRequests.indexOfLast { it.requestCode == null && it.rewrittenPermissions == returnedList }
            }
            if (matchedIdx >= 0) pendingRequests.removeAt(matchedIdx) else null
        }

    companion object {
        const val ACTION_REQUEST_PERMISSIONS = "android.content.pm.action.REQUEST_PERMISSIONS"
        const val EXTRA_REQUEST_PERMISSIONS_NAMES = "android.content.pm.extra.REQUEST_PERMISSIONS_NAMES"
        const val EXTRA_REQUEST_PERMISSIONS_RESULTS = "android.content.pm.extra.REQUEST_PERMISSIONS_RESULTS"
        const val RESULT_WHO_REQUEST_PERMISSIONS = "@android:requestPermissions:"

        const val PERM_READ_EXTERNAL_STORAGE = "android.permission.READ_EXTERNAL_STORAGE"
        const val PERM_WRITE_EXTERNAL_STORAGE = "android.permission.WRITE_EXTERNAL_STORAGE"
        const val PERM_READ_MEDIA_IMAGES = "android.permission.READ_MEDIA_IMAGES"
        const val PERM_READ_MEDIA_VIDEO = "android.permission.READ_MEDIA_VIDEO"
        const val PERM_READ_MEDIA_AUDIO = "android.permission.READ_MEDIA_AUDIO"
        const val PERM_READ_MEDIA_VISUAL_USER_SELECTED = "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"

        val LEGACY_STORAGE_PERMISSIONS: Set<String> = setOf(
            PERM_READ_EXTERNAL_STORAGE,
            PERM_WRITE_EXTERNAL_STORAGE,
        )
        val MODERN_MEDIA_REQUEST_PERMISSIONS: List<String> = listOf(
            PERM_READ_MEDIA_IMAGES,
            PERM_READ_MEDIA_VIDEO,
            PERM_READ_MEDIA_AUDIO,
        )
        val MODERN_STORAGE_CHECK_PERMISSIONS: List<String> = listOf(
            PERM_READ_MEDIA_IMAGES,
            PERM_READ_MEDIA_VIDEO,
            PERM_READ_MEDIA_AUDIO,
            PERM_READ_MEDIA_VISUAL_USER_SELECTED,
        )
        private const val MAX_PENDING_REQUESTS = 16

        private fun defaultIsExternalStorageManager(): Boolean =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)
    }
}
