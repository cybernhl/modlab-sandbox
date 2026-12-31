package com.modlab.sandbox.engine.binder.proxies

import android.os.storage.StorageVolume
import com.modlab.sandbox.engine.binder.AbstractBinderProxy
import com.modlab.sandbox.engine.binder.BinderContext
import com.modlab.sandbox.engine.binder.BinderErrorCodes
import com.modlab.sandbox.engine.binder.InvocationContext
import com.modlab.sandbox.engine.binder.MethodInterceptor
import com.modlab.sandbox.engine.binder.RewriteArgsInterceptor
import com.modlab.sandbox.engine.binder.RewriteOptions
import com.modlab.sandbox.engine.binder.ServiceManagerHook
import java.io.File

/**
 * Optional delegate mounted by `engine:sandbox` to supply isolated virtual [StorageVolume] entries.
 */
fun interface StorageVolumeDelegate {
    fun getVolumeList(packageName: String?): Array<StorageVolume>?
}

/**
 * System service proxy for `mount` (`android.os.storage.IStorageManager`) targeting Android 15-17+.
 */
class StorageManagerProxy(
    binderContext: BinderContext,
    serviceManagerHook: ServiceManagerHook = ServiceManagerHook.Default,
    private val volumeDelegate: StorageVolumeDelegate? = null,
) : AbstractBinderProxy(
    serviceName = SERVICE_NAME,
    binderContext = binderContext,
    serviceManagerHook = serviceManagerHook,
) {
    override val stubClassName: String = STUB_CLASS

    @Volatile
    private var lastKnownVolumes: Array<StorageVolume>? = null
    override val defaultRewriteOptions: RewriteOptions = RewriteOptions.PACKAGE_AND_ATTRIBUTION_ONLY

    init {
        registerInterceptor("getVolumeList", MethodInterceptor { interceptGetVolumeList(it) })
        registerInterceptor("mkdirs", MethodInterceptor { interceptMkdirs(it) })
        registerInterceptors(
            "fixupAppDir",
            "getMountedObbPath",
            "mountObb",
            "unmountObb",
            "isObbMounted",
            interceptor = RewriteArgsInterceptor(RewriteOptions.PACKAGE_AND_ATTRIBUTION_ONLY),
        )
    }

    private fun interceptGetVolumeList(invocation: InvocationContext): Any? {
        val delegate = volumeDelegate
        if (delegate != null) {
            val queriedPkg = invocation.firstArgOfType(String::class.java)
            val virtualVolumes = delegate.getVolumeList(queriedPkg)
            if (virtualVolumes != null) return virtualVolumes
        }
        invocation.rewriteArgs(RewriteOptions.PACKAGE_AND_ATTRIBUTION_ONLY)
        forceHostPackageArg(invocation)
        val result = try {
            invocation.proceed()
        } catch (ex: SecurityException) {
            // `mount` validates the calling package against the kernel UID. Guest slots run under
            // the host app UID, so a virtual package name that survives argument rewriting makes
            // the service reject the call.
            recordInvocationError(
                methodName = invocation.method.name,
                code = BinderErrorCodes.SECURITY_DEGRADED,
                message = "StorageManager.getVolumeList rejected guest identity; returning fallback volumes",
                cause = ex,
            )
            null
        }
        // Never hand back an empty volume list: Environment.getExternalStorageDirectory()
        // indexes getExternalDirs()[0], so an empty array crashes guests with
        // ArrayIndexOutOfBoundsException (observed on Android 11 / API 30, Redmi K20 Pro).
        val volumes = (result as? Array<*>)?.filterIsInstance<StorageVolume>()?.toTypedArray()
        return when {
            !volumes.isNullOrEmpty() -> volumes.also { lastKnownVolumes = it }
            lastKnownVolumes != null -> lastKnownVolumes
            else -> PrimaryStorageVolumeFactory.create(invocation)
        }
    }

    private fun forceHostPackageArg(invocation: InvocationContext) {
        val guestPkg = binderContext.guestPackageName
        val hostPkg = binderContext.hostPackageName
        if (guestPkg.isBlank() || guestPkg == hostPkg) return
        for (index in invocation.args.indices) {
            if (invocation.args[index] == guestPkg) {
                invocation.args[index] = hostPkg
            }
        }
    }

    private fun interceptMkdirs(invocation: InvocationContext): Any? {
        invocation.rewriteArgs(RewriteOptions.PACKAGE_AND_ATTRIBUTION_ONLY)
        rewriteExternalStoragePaths(invocation.args)
        return try {
            invocation.proceed()
        } catch (ex: SecurityException) {
            recordInvocationError(
                methodName = invocation.method.name,
                code = BinderErrorCodes.SECURITY_DEGRADED,
                message = "StorageManager.mkdirs rejected guest identity; returning 0 fallback",
                cause = ex,
            )
            invocation.defaultReturnValue()
        }
    }

    private fun rewriteExternalStoragePaths(args: Array<Any?>) {
        val guestPkg = binderContext.guestPackageName
        val hostPkg = binderContext.hostPackageName
        if (guestPkg.isBlank() || guestPkg == hostPkg) return
        for (index in args.indices) {
            val raw = args[index] as? String ?: continue
            val rewritten = rewriteExternalPath(raw, guestPkg, hostPkg)
            if (rewritten != raw) {
                args[index] = rewritten
            }
        }
    }

    private fun rewriteExternalPath(path: String, guestPkg: String, hostPkg: String): String {
        for (segment in EXTERNAL_APP_SEGMENTS) {
            val guestMarker = "$segment$guestPkg"
            if (path.contains(guestMarker)) {
                return path.replace(guestMarker, "$segment$hostPkg")
            }
        }
        return path
    }

    companion object {
        const val SERVICE_NAME = "mount"
        private const val STUB_CLASS = "android.os.storage.IStorageManager\$Stub"
        private val EXTERNAL_APP_SEGMENTS = listOf("/Android/data/", "/Android/obb/", "/Android/media/")
    }
}

/**
 * Synthesizes a primary emulated [StorageVolume] when `mount` returns no volumes, so
 * `Environment.getExternalDirs()` is never empty inside a guest slot.
 *
 * [StorageVolume] has no public constructor; allocate without a constructor and populate the
 * fields framework code reads (`mPath`/`mInternalPath`/`mPrimary`/`mEmulated`/`mState`),
 * tolerating field-set differences across API levels.
 */
internal object PrimaryStorageVolumeFactory {

    fun create(invocation: InvocationContext): Array<StorageVolume> {
        val userId = invocation.args.firstOrNull { it is Int } as? Int ?: 0
        val volume = runCatching { buildPrimaryVolume(userId) }.getOrNull()
        return if (volume != null) arrayOf(volume) else emptyArray()
    }

    internal fun primaryPath(userId: Int): String = "/storage/emulated/$userId"

    private fun buildPrimaryVolume(userId: Int): StorageVolume {
        val unsafeClass = Class.forName("sun.misc.Unsafe")
        val theUnsafe = unsafeClass.getDeclaredField("theUnsafe").apply { isAccessible = true }
        val unsafe = theUnsafe.get(null)
        val allocate = unsafeClass.getMethod("allocateInstance", Class::class.java)
        val volume = allocate.invoke(unsafe, StorageVolume::class.java) as StorageVolume
        val path = File(primaryPath(userId))
        setField(volume, "mId", "emulated")
        setField(volume, "mPath", path)
        setField(volume, "mInternalPath", path)
        setField(volume, "mPrimary", true)
        setField(volume, "mEmulated", true)
        setField(volume, "mRemovable", false)
        setField(volume, "mState", "mounted")
        return volume
    }

    private fun setField(target: Any, name: String, value: Any) {
        runCatching {
            val field = target.javaClass.getDeclaredField(name)
            field.isAccessible = true
            field.set(target, value)
        }
    }
}
