package com.modlab.sandbox.engine.binder.proxies

import android.app.Service
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.Message
import com.modlab.sandbox.core.error.AppResult
import com.modlab.sandbox.engine.binder.BinderReflection

/**
 * Identifies `ActivityThread$H` service lifecycle messages belonging to sandbox host stub services
 * (`StubService$P0..P15`) so [ActivityThreadHandlerProxy] can let Android's native `ActivityThread$H`
 * execute them directly without passing them to guest-installed `mH.mCallback` interceptors.
 *
 * Several third-party ANR-protection / lifecycle-acceleration SDKs install a custom `Handler.Callback`
 * on `ActivityThread.mH` that intercepts `SERVICE_ARGS (115)` and tries to call
 * `IActivityManager.serviceDoneExecuting` reflectively; when that runs on a host `StubService`, it
 * can fail and re-queue `what=115` in a tight loop, starving the main thread and causing 200s ANRs.
 */
internal object ActivityThreadServiceMessageGuard {
    private const val ACTIVITY_THREAD_CLASS = "android.app.ActivityThread"
    private const val ACTIVITY_THREAD_H_CLASS = "android.app.ActivityThread\$H"
    private const val STUB_SERVICE_CLASS_SEGMENT = ".engine.sandbox.stub.StubService"

    private const val DEFAULT_CREATE_SERVICE = 114
    private const val DEFAULT_SERVICE_ARGS = 115
    private const val DEFAULT_STOP_SERVICE = 116
    private const val DEFAULT_BIND_SERVICE = 121
    private const val DEFAULT_UNBIND_SERVICE = 122

    private val createServiceWhat: Int by lazy { resolveHConstant("CREATE_SERVICE", DEFAULT_CREATE_SERVICE) }
    private val serviceArgsWhat: Int by lazy { resolveHConstant("SERVICE_ARGS", DEFAULT_SERVICE_ARGS) }
    private val stopServiceWhat: Int by lazy { resolveHConstant("STOP_SERVICE", DEFAULT_STOP_SERVICE) }
    private val bindServiceWhat: Int by lazy { resolveHConstant("BIND_SERVICE", DEFAULT_BIND_SERVICE) }
    private val unbindServiceWhat: Int by lazy { resolveHConstant("UNBIND_SERVICE", DEFAULT_UNBIND_SERVICE) }

    fun isHostStubServiceMessage(msg: Message, hostPackageName: String): Boolean {
        if (hostPackageName.isBlank()) return false
        val payload = msg.obj ?: return false
        return when (msg.what) {
            createServiceWhat -> isHostCreateServiceData(payload, hostPackageName)
            serviceArgsWhat -> isHostServiceArgsData(payload, hostPackageName)
            bindServiceWhat, unbindServiceWhat -> isHostBindServiceData(payload, hostPackageName)
            stopServiceWhat -> isHostServiceToken(payload as? IBinder, hostPackageName)
            else -> false
        }
    }

    internal fun isHostStubServiceClassName(hostPackageName: String, className: String?): Boolean {
        if (className.isNullOrBlank() || hostPackageName.isBlank()) return false
        return className.startsWith("$hostPackageName$STUB_SERVICE_CLASS_SEGMENT") ||
            className.contains(STUB_SERVICE_CLASS_SEGMENT)
    }

    private fun isHostCreateServiceData(data: Any, hostPackageName: String): Boolean {
        val info = readFieldOrNull(data, "info") as? ServiceInfo ?: return false
        return info.packageName == hostPackageName && isHostStubServiceClassName(hostPackageName, info.name)
    }

    private fun isHostServiceArgsData(data: Any, hostPackageName: String): Boolean {
        val argsIntent = readFieldOrNull(data, "args") as? Intent
        if (isHostStubComponent(argsIntent?.component, hostPackageName)) return true
        val token = readFieldOrNull(data, "token") as? IBinder
        return isHostServiceToken(token, hostPackageName)
    }

    private fun isHostBindServiceData(data: Any, hostPackageName: String): Boolean {
        val intent = readFieldOrNull(data, "intent") as? Intent
        if (isHostStubComponent(intent?.component, hostPackageName)) return true
        val token = readFieldOrNull(data, "token") as? IBinder
        return isHostServiceToken(token, hostPackageName)
    }

    private fun isHostStubComponent(component: ComponentName?, hostPackageName: String): Boolean = component != null &&
        component.packageName == hostPackageName &&
        isHostStubServiceClassName(hostPackageName, component.className)

    private fun isHostServiceToken(token: IBinder?, hostPackageName: String): Boolean {
        val service = token?.let { resolveActiveServicesMap()?.get(it) as? Service }
        return service != null && isHostStubServiceClassName(hostPackageName, service.javaClass.name)
    }

    private fun resolveActiveServicesMap(): Map<*, *>? {
        val atClass = (
            BinderReflection.findClass(ACTIVITY_THREAD_CLASS, ActivityThreadHandlerProxy.SERVICE_NAME)
                as? AppResult.Success
            )?.data ?: return null
        val thread = (
            BinderReflection.invokeMethod(
                target = null,
                clazz = atClass,
                methodName = "currentActivityThread",
                paramTypes = emptyArray(),
                args = emptyArray(),
                serviceName = ActivityThreadHandlerProxy.SERVICE_NAME,
            ) as? AppResult.Success
            )?.data ?: return null
        return (
            BinderReflection.getFieldValue(
                target = thread,
                clazz = atClass,
                fieldName = "mServices",
                serviceName = ActivityThreadHandlerProxy.SERVICE_NAME,
            ) as? AppResult.Success
            )?.data as? Map<*, *>
    }

    private fun resolveHConstant(fieldName: String, fallback: Int): Int {
        val hClass = (
            BinderReflection.findClass(ACTIVITY_THREAD_H_CLASS, ActivityThreadHandlerProxy.SERVICE_NAME)
                as? AppResult.Success
            )?.data ?: return fallback
        return (
            BinderReflection.getFieldValue(
                target = null,
                clazz = hClass,
                fieldName = fieldName,
                serviceName = ActivityThreadHandlerProxy.SERVICE_NAME,
            ) as? AppResult.Success
            )?.data as? Int ?: fallback
    }

    private fun readFieldOrNull(target: Any, fieldName: String): Any? = (
        BinderReflection.getFieldValue(
            target = target,
            clazz = target.javaClass,
            fieldName = fieldName,
            serviceName = ActivityThreadHandlerProxy.SERVICE_NAME,
        ) as? AppResult.Success
        )?.data
}
