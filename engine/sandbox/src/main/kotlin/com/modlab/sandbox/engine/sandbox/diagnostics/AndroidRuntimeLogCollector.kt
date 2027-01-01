package com.modlab.sandbox.engine.sandbox.diagnostics

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

data class DeviceEnvironmentInfo(
    val manufacturer: String,
    val brand: String,
    val model: String,
    val device: String,
    val fingerprint: String,
    val androidRelease: String,
    val sdkInt: Int,
    val supportedAbis: String,
)

data class ProcessExitSummary(
    val timestampMs: Long,
    val processName: String,
    val pid: Int,
    val reasonCode: Int,
    val reasonLabel: String,
    val statusCode: Int,
    val description: String,
    val traceSnippet: String? = null,
)

data class RuntimeLogSnapshot(
    val device: DeviceEnvironmentInfo,
    val processExits: List<ProcessExitSummary>,
    val crashLogcatLines: List<String> = emptyList(),
    val logcatLines: List<String>,
)

fun interface RuntimeLogCollector {
    fun collect(): RuntimeLogSnapshot
}

/**
 * Rootless, ADB-free runtime log collector using public Android APIs:
 * - [Build] device & ROM metadata
 * - [ActivityManager.getHistoricalProcessExitReasons] for native crashes (SIGSEGV/SIGBUS/SIGSYS),
 *   Java crashes, ANRs, and LMK kills across host and `:p0`..`:p15` sandbox processes
 * - Self-UID `logcat -d -v threadtime -t 1200` (scoped strictly to ModLab's own UID by Android)
 */
class AndroidRuntimeLogCollector(
    private val context: Context,
    private val maxExitRecords: Int = DEFAULT_MAX_EXIT_RECORDS,
    private val maxLogcatLines: Int = DEFAULT_MAX_LOGCAT_LINES,
) : RuntimeLogCollector {
    override fun collect(): RuntimeLogSnapshot = RuntimeLogSnapshot(
        device = collectDeviceInfo(),
        processExits = collectProcessExits(),
        crashLogcatLines = collectLogcatBuffer(bufferSpec = "crash", limit = DEFAULT_MAX_CRASH_LOGCAT_LINES),
        logcatLines = collectLogcatBuffer(bufferSpec = "main,system", limit = maxLogcatLines),
    )

    private fun collectDeviceInfo(): DeviceEnvironmentInfo = DeviceEnvironmentInfo(
        manufacturer = Build.MANUFACTURER.orEmpty(),
        brand = Build.BRAND.orEmpty(),
        model = Build.MODEL.orEmpty(),
        device = Build.DEVICE.orEmpty(),
        fingerprint = Build.FINGERPRINT.orEmpty(),
        androidRelease = Build.VERSION.RELEASE.orEmpty(),
        sdkInt = Build.VERSION.SDK_INT,
        supportedAbis = Build.SUPPORTED_ABIS.joinToString(","),
    )

    private fun collectProcessExits(): List<ProcessExitSummary> =
        // ApplicationExitInfo exists only on API 30+; API 29 has no exit-reason history.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) collectProcessExitsApi30() else emptyList()

    @android.annotation.TargetApi(Build.VERSION_CODES.R)
    private fun collectProcessExitsApi30(): List<ProcessExitSummary> = runCatching {
        val am = context.getSystemService(ActivityManager::class.java) ?: return emptyList()
        am.getHistoricalProcessExitReasons(context.packageName, 0, maxExitRecords).map { info ->
            ProcessExitSummary(
                timestampMs = info.timestamp,
                processName = info.processName.orEmpty(),
                pid = info.pid,
                reasonCode = info.reason,
                reasonLabel = reasonLabel(info.reason),
                statusCode = info.status,
                description = info.description.orEmpty(),
                traceSnippet = readBoundedTrace(info),
            )
        }
    }.getOrDefault(emptyList())

    @android.annotation.TargetApi(Build.VERSION_CODES.R)
    private fun readBoundedTrace(info: ApplicationExitInfo): String? = runCatching {
        val stream = info.traceInputStream ?: return null
        stream.use { input ->
            val buf = ByteArray(MAX_TRACE_BYTES)
            val read = input.read(buf)
            if (read <= 0) null else String(buf, 0, read, Charsets.UTF_8).trimEnd()
        }
    }.getOrNull()

    private fun collectLogcatBuffer(bufferSpec: String, limit: Int): List<String> = runCatching {
        val process = ProcessBuilder(
            "logcat",
            "-b",
            bufferSpec,
            "-d",
            "-v",
            "threadtime",
            "-t",
            limit.toString(),
        )
            .redirectErrorStream(true)
            .start()
        val lines = mutableListOf<String>()
        val readerThread = Thread(
            {
                runCatching {
                    BufferedReader(InputStreamReader(process.inputStream, Charsets.UTF_8)).use { reader ->
                        var line = reader.readLine()
                        while (line != null && lines.size < limit) {
                            lines.add(line)
                            line = reader.readLine()
                        }
                    }
                }
            },
            "ModLab-LogcatReader-$bufferSpec",
        )
        readerThread.start()
        val finished = process.waitFor(LOGCAT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        if (!finished) {
            process.destroyForcibly()
        }
        readerThread.join(LOGCAT_READER_JOIN_MS)
        lines
    }.getOrDefault(emptyList())

    companion object {
        const val DEFAULT_MAX_EXIT_RECORDS = 16
        const val DEFAULT_MAX_CRASH_LOGCAT_LINES = 400
        const val DEFAULT_MAX_LOGCAT_LINES = 1000
        private const val MAX_TRACE_BYTES = 8 * 1024
        private const val LOGCAT_TIMEOUT_MS = 3_000L
        private const val LOGCAT_READER_JOIN_MS = 500L

        fun reasonCodeName(reason: Int): String = REASON_CODE_NAMES[reason] ?: "REASON_$reason"

        fun reasonLabel(reason: Int): String = REASON_LABELS[reason] ?: "REASON_$reason"

        // Keys are ApplicationExitInfo REASON_* values (API 30+ class) written as literals
        // so this map is safe to initialize on API 29, where the class does not exist.
        private val REASON_CODE_NAMES: Map<Int, String> = mapOf(
            4 to "CRASH",
            5 to "CRASH_NATIVE",
            6 to "ANR",
            2 to "SIGNALED",
            3 to "LOW_MEMORY",
            14 to "FREEZER",
            9 to "EXCESSIVE_RESOURCE_USAGE",
            10 to "USER_REQUESTED",
            11 to "USER_STOPPED",
            1 to "EXIT_SELF",
            7 to "INITIALIZATION_FAILURE",
            8 to "PERMISSION_CHANGE",
            12 to "DEPENDENCY_DIED",
            13 to "OTHER",
            0 to "UNKNOWN",
        )

        private val REASON_LABELS: Map<Int, String> = mapOf(
            4 to "CRASH (Java/Kotlin)",
            5 to "CRASH_NATIVE (Native Signal)",
            6 to "ANR",
            2 to "SIGNALED",
            3 to "LOW_MEMORY (LMK)",
            14 to "FREEZER",
            9 to "EXCESSIVE_RESOURCE_USAGE",
            10 to "USER_REQUESTED",
            11 to "USER_STOPPED",
            1 to "EXIT_SELF",
            7 to "INITIALIZATION_FAILURE",
            8 to "PERMISSION_CHANGE",
            12 to "DEPENDENCY_DIED",
            13 to "OTHER",
            0 to "UNKNOWN",
        )
    }
}
