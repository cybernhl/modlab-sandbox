package com.modlab.sandbox.engine.sandbox.pkg

import com.modlab.sandbox.core.error.AppResult
import com.modlab.sandbox.core.error.EngineError
import com.modlab.sandbox.engine.sandbox.path.SandboxPathLayout
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipFile

data class NativeLibExtractionResult(
    val extractedFiles: List<File>,
    val all16KbAligned: Boolean,
    val unalignedLibraries: List<String>,
    val skippedConflictingLibraries: List<String> = emptyList(),
)

data class PageAlignmentReport(
    val checkedLibraryCount: Int,
    val all16KbAligned: Boolean,
    val unalignedLibraries: List<String>,
)

/**
 * Extracts `arm64-v8a` native libraries from base/split APKs and verifies ELF 16KB (`0x4000`) alignment.
 */
class NativeLibExtractor(private val shimDeployer: GuestHookLibShimDeployer = GuestHookLibShimDeployer()) {
    fun extractArm64Libraries(
        apkFiles: List<File>,
        outputDir: File,
        packageName: String,
        externalDependencyRoots: List<File> = emptyList(),
    ): AppResult<NativeLibExtractionResult> {
        if (apkFiles.isEmpty()) {
            return AppResult.Failure(
                EngineError.Package(
                    packageName = packageName,
                    code = CODE_NO_APK_INPUT,
                    message = "No APK files supplied for native library extraction",
                ),
            )
        }
        return try {
            performExtraction(apkFiles, outputDir, packageName, externalDependencyRoots)
        } catch (ex: IOException) {
            AppResult.Failure(
                EngineError.Package(
                    packageName = packageName,
                    code = CODE_EXTRACT_IO_FAILED,
                    message = "Failed to extract arm64-v8a native libraries: ${ex.message}",
                    cause = ex,
                ),
            )
        }
    }

    fun inspectDirectoryAlignment(libDirs: List<File>): PageAlignmentReport {
        val soFiles = libDirs
            .filter { it.isDirectory }
            .flatMap { dir -> dir.listFiles { f -> f.isFile && f.name.endsWith(".so") }?.toList().orEmpty() }
        val unaligned = soFiles.filterNot { isElf16KbAligned(it) }.map { it.name }.sorted()
        return PageAlignmentReport(
            checkedLibraryCount = soFiles.size,
            all16KbAligned = unaligned.isEmpty(),
            unalignedLibraries = unaligned,
        )
    }

    /**
     * Streams ELF64 `PT_LOAD` headers from arm64-v8a `.so` entries inside APK ZIPs without extraction.
     */
    fun inspectApkArchiveAlignment(apkFiles: List<File>): PageAlignmentReport {
        val checkedNames = LinkedHashSet<String>()
        val unaligned = LinkedHashSet<String>()
        apkFiles.filter { it.isFile && it.canRead() }.forEach { apk ->
            Elf16KbAlignmentChecker.inspectSingleApkArchive(apk, ARM64_LIB_PREFIX, checkedNames, unaligned)
        }
        return PageAlignmentReport(
            checkedLibraryCount = checkedNames.size,
            all16KbAligned = unaligned.isEmpty(),
            unalignedLibraries = unaligned.sorted(),
        )
    }

    fun isElf16KbAligned(file: File): Boolean = Elf16KbAlignmentChecker.isElf16KbAligned(file)

    internal fun isElf16KbAligned(stream: InputStream): Boolean = Elf16KbAlignmentChecker.isElf16KbAligned(stream)

    private fun performExtraction(
        apkFiles: List<File>,
        outputDir: File,
        packageName: String,
        externalDependencyRoots: List<File>,
    ): AppResult<NativeLibExtractionResult> {
        val state = ExtractionAccumulator()
        for (apk in apkFiles) {
            val error = extractFromSingleApk(apk, outputDir, packageName, state)
            if (error != null) return AppResult.Failure(error)
        }
        return if (!state.foundArm64 && state.foundUnsupportedAbi) {
            AppResult.Failure(
                EngineError.Package(
                    packageName = packageName,
                    code = CODE_ABI_UNSUPPORTED,
                    message = "APK contains native libraries without ${SandboxPathLayout.PRIMARY_ABI} support",
                    context = mapOf("requiredAbi" to SandboxPathLayout.PRIMARY_ABI),
                ),
            )
        } else {
            val purged = purgeConflictingLibraries(outputDir, externalDependencyRoots)
            state.skippedConflicting.addAll(purged)
            deployShimsForSurvivingLibs(outputDir, externalDependencyRoots, state)
            val surviving = state.extracted.filter { it.isFile }
            val survivingNames = surviving.mapTo(HashSet()) { it.name }
            val unaligned = state.unaligned.filter { it in survivingNames }.sorted()
            AppResult.Success(
                NativeLibExtractionResult(
                    extractedFiles = surviving,
                    all16KbAligned = unaligned.isEmpty(),
                    unalignedLibraries = unaligned,
                    skippedConflictingLibraries = state.skippedConflicting.sorted(),
                ),
            )
        }
    }

    private fun deployShimsForSurvivingLibs(
        outputDir: File,
        externalDependencyRoots: List<File>,
        state: ExtractionAccumulator,
    ) {
        val external = GuestHookLibShimDeployer.scanExternalDependencyLibraries(externalDependencyRoots)
        val survivingRequired = shimDeployer.readRequiredLibraries(outputDir, external, ALWAYS_FORBIDDEN_HOOK_LIBS)
        shimDeployer.deployIfNeeded(outputDir, survivingRequired).forEach { soName ->
            val shimFile = File(outputDir, soName)
            state.extracted.add(shimFile)
            if (!isElf16KbAligned(shimFile)) state.unaligned.add(soName)
        }
    }

    /**
     * Purges host-conflicting native hook libraries from [libDir].
     *
     * Unreferenced `REPAIRABLE_HOOK_LIBS` (e.g. `libbytehook.so`) are purged first based strictly
     * on non-conflicting `DT_NEEDED` entries. `ALWAYS_FORBIDDEN_HOOK_LIBS` (`libshadowhook*.so`)
     * are purged unless the file matches ModLab's harmless shim SHA-256 AND is still required by
     * a surviving library or external plugin.
     */
    fun purgeConflictingLibraries(libDir: File, externalDependencyRoots: List<File> = emptyList()): List<String> {
        if (!libDir.isDirectory) return emptyList()
        val external = GuestHookLibShimDeployer.scanExternalDependencyLibraries(externalDependencyRoots)
        val nonHookRequired = shimDeployer.readRequiredLibraries(libDir, external, CONFLICTING_HOST_HOOK_LIBS)
        val purgedRepairable = REPAIRABLE_HOOK_LIBS.mapNotNull { soName ->
            val file = File(libDir, soName)
            if (file.isFile && soName !in nonHookRequired) {
                file.setWritable(true)
                if (file.delete()) soName else null
            } else {
                null
            }
        }
        val survivingRequired = shimDeployer.readRequiredLibraries(libDir, external, ALWAYS_FORBIDDEN_HOOK_LIBS)
        return (purgedRepairable + shimDeployer.purgeForbiddenLibraries(libDir, survivingRequired)).sorted()
    }

    fun ensureRequiredConflictingLibraries(
        apkFiles: List<File>,
        libDir: File,
        externalDependencyRoots: List<File> = emptyList(),
    ): List<String> {
        if (!libDir.isDirectory) return emptyList()
        val external = GuestHookLibShimDeployer.scanExternalDependencyLibraries(externalDependencyRoots)
        val readableApks = apkFiles.filter { it.isFile && it.canRead() }
        val restored = LinkedHashSet<String>()
        if (readableApks.isNotEmpty() || external.libraryFiles.isNotEmpty()) {
            adoptExternalConflictingLibraries(libDir, external, restored)
            if (readableApks.isNotEmpty()) {
                restoreConflictingLibrariesFromApks(readableApks, libDir, external, restored)
            }
        }
        val survivingRequired = shimDeployer.readRequiredLibraries(libDir, external, ALWAYS_FORBIDDEN_HOOK_LIBS)
        shimDeployer.purgeForbiddenLibraries(libDir, survivingRequired)
        restored.addAll(shimDeployer.deployIfNeeded(libDir, survivingRequired))
        return restored.sorted()
    }

    private fun adoptExternalConflictingLibraries(
        libDir: File,
        external: GuestHookLibShimDeployer.ExternalDependencyScan,
        restored: MutableSet<String>,
    ) {
        shimDeployer.readRequiredLibraries(libDir, external)
            .filter { it in REPAIRABLE_HOOK_LIBS }
            .forEach { soName ->
                val outFile = File(libDir, soName)
                val source = external.libraryFiles[soName]
                if (!outFile.isFile && source != null) {
                    runCatching {
                        source.copyTo(outFile, overwrite = true)
                        hardenReadOnlyLibraryFile(outFile)
                        restored.add(soName)
                    }
                }
            }
    }

    private fun restoreConflictingLibrariesFromApks(
        readableApks: List<File>,
        libDir: File,
        external: GuestHookLibShimDeployer.ExternalDependencyScan,
        restored: MutableSet<String>,
    ) {
        var pass = 0
        var keepSearching = true
        while (keepSearching && pass++ < MAX_REPAIR_PASSES) {
            val missing = shimDeployer.readRequiredLibraries(libDir, external)
                .filter { it in REPAIRABLE_HOOK_LIBS && !File(libDir, it).isFile && it !in restored }
            val restoredThisPass = if (missing.isEmpty()) {
                0
            } else {
                readableApks.sumOf { apk -> extractMissingLibrariesFromApk(apk, libDir, missing, restored) }
            }
            keepSearching = restoredThisPass > 0
        }
    }

    private fun extractMissingLibrariesFromApk(
        apk: File,
        libDir: File,
        missing: List<String>,
        restored: MutableSet<String>,
    ): Int {
        var count = 0
        ZipFile(apk).use { zip ->
            missing.forEach { soName ->
                if (extractLibraryFromZipIfPresent(zip, libDir, soName, restored)) {
                    count++
                }
            }
        }
        return count
    }

    private fun extractLibraryFromZipIfPresent(
        zip: ZipFile,
        libDir: File,
        soName: String,
        restored: MutableSet<String>,
    ): Boolean {
        if (soName in restored) return false
        val entry = zip.getEntry("$ARM64_LIB_PREFIX$soName") ?: return false
        val outFile = File(libDir, soName)
        outFile.setWritable(true)
        zip.getInputStream(entry).use { input ->
            outFile.outputStream().use { output -> input.copyTo(output) }
        }
        hardenReadOnlyLibraryFile(outFile)
        restored.add(soName)
        return true
    }

    /**
     * Hardens previously extracted `.so` files in [libDir] to read-only (`r-x`, non-writable) for
     * Android 17+ (`SDK >= 37`) `dlopen` compliance.
     */
    fun hardenExtractedLibrariesReadOnly(libDir: File): Int {
        if (!libDir.isDirectory) return 0
        var hardenedCount = 0
        libDir.listFiles { f -> f.isFile && f.name.endsWith(".so") }?.forEach { soFile ->
            if (soFile.canWrite()) {
                hardenReadOnlyLibraryFile(soFile)
                hardenedCount++
            }
        }
        return hardenedCount
    }

    private fun extractFromSingleApk(
        apk: File,
        outputDir: File,
        packageName: String,
        state: ExtractionAccumulator,
    ): EngineError.Package? {
        if (!apk.isFile || !apk.canRead()) {
            return EngineError.Package(
                packageName = packageName,
                code = CODE_APK_UNREADABLE,
                message = "APK is missing or unreadable: ${apk.path}",
            )
        }
        ZipFile(apk).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (!entry.isDirectory && entry.name.startsWith("lib/") && entry.name.endsWith(".so")) {
                    handleLibEntry(zip, entry, outputDir, state)
                }
            }
        }
        return null
    }

    private fun handleLibEntry(
        zip: ZipFile,
        entry: java.util.zip.ZipEntry,
        outputDir: File,
        state: ExtractionAccumulator,
    ) {
        if (!entry.name.startsWith(ARM64_LIB_PREFIX)) {
            state.foundUnsupportedAbi = true
            return
        }
        val soName = entry.name.removePrefix(ARM64_LIB_PREFIX)
        if (soName.isEmpty() || soName.contains('/') || soName.contains("..")) return

        state.foundArm64 = true
        if (soName in ALWAYS_FORBIDDEN_HOOK_LIBS) {
            state.skippedConflicting.add(soName)
            val stale = File(outputDir, soName)
            if (stale.isFile) {
                stale.setWritable(true)
                stale.delete()
            }
            return
        }
        outputDir.mkdirs()
        val outFile = File(outputDir, soName)
        if (outFile.exists()) {
            outFile.setWritable(true)
        }
        zip.getInputStream(entry).use { input ->
            outFile.outputStream().use { output -> input.copyTo(output) }
        }
        hardenReadOnlyLibraryFile(outFile)
        state.extracted.add(outFile)
        if (!isElf16KbAligned(outFile)) {
            state.unaligned.add(soName)
        }
    }

    private class ExtractionAccumulator {
        var foundArm64: Boolean = false
        var foundUnsupportedAbi: Boolean = false
        val extracted = mutableListOf<File>()
        val unaligned = mutableListOf<String>()
        val skippedConflicting = LinkedHashSet<String>()
    }

    companion object {
        const val PAGE_SIZE_16KB = Elf16KbAlignmentChecker.PAGE_SIZE_16KB
        private const val MAX_REPAIR_PASSES = 4

        internal fun hardenReadOnlyLibraryFile(file: File) {
            file.setReadable(true, false)
            file.setExecutable(true, false)
            file.setWritable(false, false)
            file.setReadOnly()
        }
        const val CODE_NO_APK_INPUT = "ENG_PKG_NO_APK"
        const val CODE_APK_UNREADABLE = "ENG_PKG_APK_UNREADABLE"
        const val CODE_EXTRACT_IO_FAILED = "ENG_PKG_LIB_EXTRACT"
        const val CODE_ABI_UNSUPPORTED = "ENG_PKG_ABI_UNSUPPORTED"

        /** ShadowHook libs banned from guest extraction/reuse; only verified harmless shim may exist on demand. */
        val ALWAYS_FORBIDDEN_HOOK_LIBS: Set<String> = setOf(
            "libshadowhook.so",
            "libshadowhook_nothing.so",
        )

        /**
         * Non-shadowhook third-party hook libraries (ModLab ships zero `libbytehook.so` under
         * LSPLT) that may be retained/restored strictly when required by a guest/plugin `DT_NEEDED`.
         */
        val REPAIRABLE_HOOK_LIBS: Set<String> = setOf(
            "libbytehook.so",
        )

        val CONFLICTING_HOST_HOOK_LIBS: Set<String> = ALWAYS_FORBIDDEN_HOOK_LIBS + REPAIRABLE_HOOK_LIBS

        fun containsAlwaysForbiddenHookLibrary(libDir: File): Boolean =
            libDir.isDirectory && ALWAYS_FORBIDDEN_HOOK_LIBS.any { File(libDir, it).isFile }

        fun isSafeRealNativeLibDir(dirPath: String): Boolean {
            if (dirPath.isBlank()) return false
            val dir = File(dirPath)
            if (!dir.isDirectory || containsAlwaysForbiddenHookLibrary(dir)) return false
            return runCatching {
                dir.listFiles()?.any { file -> file.isFile && file.name.endsWith(".so") } == true
            }.getOrDefault(false)
        }

        fun purgeAlwaysForbiddenHookLibraries(
            libDir: File,
            shimDeployer: GuestHookLibShimDeployer? = null,
        ): List<String> = if (shimDeployer != null) {
            shimDeployer.purgeForbiddenLibraries(libDir, requiredLibraries = null)
        } else {
            if (!libDir.isDirectory) {
                emptyList()
            } else {
                ALWAYS_FORBIDDEN_HOOK_LIBS.mapNotNull { soName ->
                    val target = File(libDir, soName)
                    if (target.isFile) {
                        target.setWritable(true)
                        if (target.delete()) soName else null
                    } else {
                        null
                    }
                }
            }
        }

        private const val ARM64_LIB_PREFIX = "lib/${SandboxPathLayout.PRIMARY_ABI}/"
    }
}
