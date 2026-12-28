package com.modlab.sandbox.engine.sandbox.pkg

import android.content.res.AssetManager
import java.io.File
import java.security.MessageDigest

/**
 * Deploys and SHA-256-verifies ModLab's harmless, 16KB-aligned `libshadowhook.so` shim strictly on
 * demand when a surviving guest or plugin `.so` declares `DT_NEEDED` on `libshadowhook.so` (or
 * `libshadowhook_nothing.so`). Real guest ShadowHook libraries never match the shim digest and are
 * always purged so two real ShadowHook instances can never patch `linker64` in the same process.
 */
class GuestHookLibShimDeployer(private val shimBytesProvider: () -> ByteArray? = { null }) {
    private class ShimPayload(val bytes: ByteArray, val sha256Hex: String)

    private val payloadLock = Any()

    @Volatile
    private var loaded = false

    @Volatile
    private var cachedPayload: ShimPayload? = null

    fun expectedSha256(): String? = resolvePayload()?.sha256Hex

    fun isVerifiedShim(file: File): Boolean {
        val expected = expectedSha256() ?: return false
        return file.isFile && fileSha256Hex(file) == expected
    }

    fun deployIfNeeded(libDir: File, requiredLibraries: Set<String>): List<String> {
        val payload = resolvePayload() ?: return emptyList()
        val needed = NativeLibExtractor.ALWAYS_FORBIDDEN_HOOK_LIBS.filter { it in requiredLibraries }
        if (needed.isEmpty()) return emptyList()
        libDir.mkdirs()
        return needed.mapNotNull { soName -> writeShimIfNeeded(libDir, soName, payload) }
    }

    fun readRequiredLibraries(
        libDir: File,
        external: ExternalDependencyScan = ExternalDependencyScan.EMPTY,
        excludedFileNames: Set<String> = emptySet(),
    ): Set<String> {
        val required = libDir.listFiles { file ->
            file.isFile && file.name.endsWith(".so") && file.name !in excludedFileNames
        }
            ?.toList()
            ?.flatMapTo(HashSet()) { soFile -> ElfDynamicDependencyReader.readNeededLibraries(soFile) }
            .orEmpty()
        return required + external.requiredLibraries
    }

    fun purgeForbiddenLibraries(libDir: File, requiredLibraries: Set<String>? = null): List<String> {
        if (!libDir.isDirectory) return emptyList()
        return NativeLibExtractor.ALWAYS_FORBIDDEN_HOOK_LIBS.mapNotNull { soName ->
            val target = File(libDir, soName)
            val keepVerifiedShim = target.isFile &&
                isVerifiedShim(target) &&
                (requiredLibraries == null || soName in requiredLibraries)
            if (target.isFile && !keepVerifiedShim) {
                deleteForcefully(target, soName)
            } else {
                null
            }
        }.sorted()
    }

    private fun writeShimIfNeeded(libDir: File, soName: String, payload: ShimPayload): String? {
        val target = File(libDir, soName)
        if (target.isFile && fileSha256Hex(target) == payload.sha256Hex) {
            NativeLibExtractor.hardenReadOnlyLibraryFile(target)
            return null
        }
        return runCatching {
            if (target.exists()) {
                target.setWritable(true)
                target.delete()
            }
            target.writeBytes(payload.bytes)
            NativeLibExtractor.hardenReadOnlyLibraryFile(target)
            soName
        }.getOrNull()
    }

    private fun deleteForcefully(target: File, soName: String): String? {
        target.setWritable(true)
        return if (target.delete()) soName else null
    }

    private fun resolvePayload(): ShimPayload? {
        if (!loaded) {
            synchronized(payloadLock) {
                if (!loaded) {
                    cachedPayload = runCatching { shimBytesProvider() }.getOrNull()
                        ?.takeIf { it.isNotEmpty() }
                        ?.let { bytes -> ShimPayload(bytes = bytes, sha256Hex = sha256Hex(bytes)) }
                    loaded = true
                }
            }
        }
        return cachedPayload
    }

    data class ExternalDependencyScan(
        val requiredLibraries: Set<String> = emptySet(),
        val libraryFiles: Map<String, File> = emptyMap(),
    ) {
        companion object {
            val EMPTY = ExternalDependencyScan()
        }
    }

    companion object {
        const val SHIM_ASSET_NAME = "modlab_guest_shadowhook_shim.arm64.so"
        private const val MAX_EXTERNAL_SO_SCAN = 4096

        /**
         * Scans guest-writable directories for downloaded SDK plugin libraries. Their `DT_NEEDED`
         * entries are not visible from the APK-extracted lib dir, but the guest linker namespace
         * still resolves them against that dir.
         */
        fun scanExternalDependencyLibraries(roots: List<File>): ExternalDependencyScan {
            if (roots.isEmpty()) return ExternalDependencyScan.EMPTY
            val required = HashSet<String>()
            val files = HashMap<String, File>()
            var scanned = 0
            roots.forEach { root ->
                if (!root.isDirectory) return@forEach
                for (soFile in root.walkTopDown().onEnter { dir -> !shouldSkipDirectory(dir) }) {
                    if (scanned >= MAX_EXTERNAL_SO_SCAN) return@forEach
                    if (!soFile.isFile || !soFile.name.endsWith(".so")) continue
                    scanned++
                    files.putIfAbsent(soFile.name, soFile)
                    required.addAll(ElfDynamicDependencyReader.readNeededLibraries(soFile))
                }
            }
            return ExternalDependencyScan(requiredLibraries = required, libraryFiles = files)
        }

        private fun shouldSkipDirectory(dir: File): Boolean =
            dir.name.startsWith(".") || dir.name.equals("oat", ignoreCase = true)

        fun fromAssets(assetManager: AssetManager): GuestHookLibShimDeployer = GuestHookLibShimDeployer {
            runCatching {
                assetManager.open(SHIM_ASSET_NAME).use { input -> input.readBytes() }
            }.getOrNull()
        }

        fun sha256Hex(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            return buildString(digest.size * 2) {
                for (byte in digest) {
                    val value = byte.toInt() and 0xFF
                    append(HEX_CHARS[value ushr 4])
                    append(HEX_CHARS[value and 0x0F])
                }
            }
        }

        fun fileSha256Hex(file: File): String? = runCatching {
            if (!file.isFile) return null
            val md = MessageDigest.getInstance("SHA-256")
            file.inputStream().buffered().use { input ->
                val buffer = ByteArray(HASH_BUFFER_SIZE)
                var read = input.read(buffer)
                while (read >= 0) {
                    if (read > 0) md.update(buffer, 0, read)
                    read = input.read(buffer)
                }
            }
            val digest = md.digest()
            buildString(digest.size * 2) {
                for (byte in digest) {
                    val value = byte.toInt() and 0xFF
                    append(HEX_CHARS[value ushr 4])
                    append(HEX_CHARS[value and 0x0F])
                }
            }
        }.getOrNull()

        private const val HEX_CHARS = "0123456789abcdef"
        private const val HASH_BUFFER_SIZE = 8192
    }
}
