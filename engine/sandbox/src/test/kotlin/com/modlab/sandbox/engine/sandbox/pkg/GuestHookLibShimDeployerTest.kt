package com.modlab.sandbox.engine.sandbox.pkg

import com.modlab.sandbox.core.error.AppResult
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class GuestHookLibShimDeployerTest {
    private val shimBytes = buildArm64Elf(pageAlign = 16_384L, marker = 0x53)
    private val realShadowHookBytes = buildArm64Elf(pageAlign = 16_384L, marker = 0x7A)
    private val deployer = GuestHookLibShimDeployer { shimBytes }
    private val extractor = NativeLibExtractor(deployer)

    @Test
    fun `deploys read-only 16KB shim on demand when libbytehook needs libshadowhook`(@TempDir tempDir: File) {
        val apk = File(tempDir, "guest.apk")
        createZip(
            apk,
            mapOf(
                "lib/arm64-v8a/libcollect_hook.so" to buildElfNeeding("libbytehook.so"),
                "lib/arm64-v8a/libbytehook.so" to buildElfNeeding("libshadowhook.so"),
                "lib/arm64-v8a/libshadowhook.so" to realShadowHookBytes,
            ),
        )
        val outDir = File(tempDir, "lib/arm64-v8a")

        val result = extractor.extractArm64Libraries(listOf(apk), outDir, "com.example.guest")
        val extraction = assertInstanceOf(AppResult.Success::class.java, result).data as NativeLibExtractionResult

        val deployedShim = File(outDir, "libshadowhook.so")
        assertTrue(deployedShim.isFile)
        assertFalse(deployedShim.canWrite())
        assertArrayEquals(shimBytes, deployedShim.readBytes())
        assertTrue(deployer.isVerifiedShim(deployedShim))
        assertTrue(extraction.all16KbAligned)
        assertTrue(extractor.isElf16KbAligned(deployedShim))
        assertTrue(File(outDir, "libbytehook.so").isFile)
        assertEquals(
            listOf("libbytehook.so", "libcollect_hook.so", "libshadowhook.so"),
            extraction.extractedFiles.map { it.name }.sorted(),
        )
    }

    @Test
    fun `does not deploy shim when app has no DT_NEEDED dependency on libshadowhook`(@TempDir tempDir: File) {
        val apk = File(tempDir, "plain.apk")
        createZip(
            apk,
            mapOf(
                "lib/arm64-v8a/libplain.so" to buildArm64Elf(pageAlign = 16_384L, marker = 0x11),
                "lib/arm64-v8a/libshadowhook.so" to realShadowHookBytes,
            ),
        )
        val outDir = File(tempDir, "lib/arm64-v8a")

        val result = extractor.extractArm64Libraries(listOf(apk), outDir, "com.example.plain")
        assertInstanceOf(AppResult.Success::class.java, result)
        assertFalse(File(outDir, "libshadowhook.so").exists())
        assertTrue(File(outDir, "libplain.so").isFile)
    }

    @Test
    fun `hydrate replaces real libshadowhook with shim and preserves valid shim on repeat purge`(
        @TempDir tempDir: File,
    ) {
        val libDir = File(tempDir, "lib/arm64-v8a").apply { mkdirs() }
        File(libDir, "libcollect_hook.so").writeBytes(buildElfNeeding("libbytehook.so"))
        File(libDir, "libbytehook.so").writeBytes(buildElfNeeding("libshadowhook.so"))
        val shadowFile = File(libDir, "libshadowhook.so").apply { writeBytes(realShadowHookBytes) }

        val purgedFirst = extractor.purgeConflictingLibraries(libDir)
        assertEquals(listOf("libshadowhook.so"), purgedFirst)
        assertFalse(shadowFile.exists())

        val restored = extractor.ensureRequiredConflictingLibraries(emptyList(), libDir)
        assertEquals(listOf("libshadowhook.so"), restored)
        assertTrue(shadowFile.isFile)
        assertArrayEquals(shimBytes, shadowFile.readBytes())
        assertFalse(shadowFile.canWrite())

        // Repeat purge and startup forbidden-lib sweep keep the SHA-256-verified shim.
        assertTrue(extractor.purgeConflictingLibraries(libDir).isEmpty())
        assertTrue(NativeLibExtractor.purgeAlwaysForbiddenHookLibraries(libDir, deployer).isEmpty())
        assertTrue(shadowFile.isFile)

        // Tampered or real guest libshadowhook.so is purged immediately on startup sweep.
        shadowFile.setWritable(true)
        shadowFile.writeBytes(realShadowHookBytes)
        assertEquals(
            listOf("libshadowhook.so"),
            NativeLibExtractor.purgeAlwaysForbiddenHookLibraries(libDir, deployer),
        )
        assertFalse(shadowFile.exists())
    }

    @Test
    fun `purges unreferenced libbytehook without false-positive shim deployment`(@TempDir tempDir: File) {
        val libDir = File(tempDir, "lib/arm64-v8a").apply { mkdirs() }
        File(libDir, "libbusiness.so").writeBytes(buildArm64Elf(pageAlign = 16_384L, marker = 0x22))
        File(libDir, "libbytehook.so").writeBytes(buildElfNeeding("libshadowhook.so"))
        File(libDir, "libshadowhook.so").writeBytes(shimBytes)

        val purged = extractor.purgeConflictingLibraries(libDir)
        assertEquals(listOf("libbytehook.so", "libshadowhook.so"), purged)
        assertFalse(File(libDir, "libbytehook.so").exists())
        assertFalse(File(libDir, "libshadowhook.so").exists())
    }

    @Test
    fun `isSafeRealNativeLibDir rejects host dir containing real libshadowhook`(@TempDir tempDir: File) {
        File(tempDir, "libbusiness.so").writeBytes(buildArm64Elf(pageAlign = 16_384L, marker = 0x33))
        assertTrue(NativeLibExtractor.isSafeRealNativeLibDir(tempDir.absolutePath))

        File(tempDir, "libshadowhook.so").writeBytes(realShadowHookBytes)
        assertFalse(NativeLibExtractor.isSafeRealNativeLibDir(tempDir.absolutePath))
    }

    private fun createZip(dest: File, entries: Map<String, ByteArray>) {
        ZipOutputStream(dest.outputStream()).use { zos ->
            entries.forEach { (name, bytes) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
    }

    private fun buildArm64Elf(pageAlign: Long, marker: Byte): ByteArray {
        val totalSize = 64 + 56 + 16
        val buf = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.put(0, 0x7F)
        buf.put(1, 'E'.code.toByte())
        buf.put(2, 'L'.code.toByte())
        buf.put(3, 'F'.code.toByte())
        buf.put(4, 2)
        buf.put(5, 1)
        buf.putShort(18, 183)
        buf.putLong(32, 64L)
        buf.putShort(54, 56)
        buf.putShort(56, 1)
        val ph = 64
        buf.putInt(ph, 1)
        buf.putLong(ph + 48, pageAlign)
        buf.put(120, marker)
        return buf.array()
    }

    private fun buildElfNeeding(libraryName: String): ByteArray {
        val strTab = ("\u0000$libraryName\u0000").toByteArray(Charsets.US_ASCII)
        val phOff = 64
        val dynOff = 64 + 56 * 2
        val strOff = dynOff + 16 * 3
        val buf = ByteBuffer.allocate(strOff + strTab.size).order(ByteOrder.LITTLE_ENDIAN)
        buf.put(0, 0x7F)
        buf.put(1, 'E'.code.toByte())
        buf.put(2, 'L'.code.toByte())
        buf.put(3, 'F'.code.toByte())
        buf.put(4, 2)
        buf.put(5, 1)
        buf.putShort(18, 183)
        buf.putLong(32, phOff.toLong())
        buf.putShort(54, 56)
        buf.putShort(56, 2)

        buf.putInt(phOff, 1)
        buf.putLong(phOff + 8, strOff.toLong())
        buf.putLong(phOff + 16, 0x4000L)
        buf.putLong(phOff + 32, strTab.size.toLong())
        buf.putLong(phOff + 48, 16_384L)

        val ph2 = phOff + 56
        buf.putInt(ph2, 2)
        buf.putLong(ph2 + 8, dynOff.toLong())
        buf.putLong(ph2 + 32, (16 * 3).toLong())

        buf.putLong(dynOff, 5L)
        buf.putLong(dynOff + 8, 0x4000L)
        buf.putLong(dynOff + 16, 1L)
        buf.putLong(dynOff + 24, 1L)
        buf.putLong(dynOff + 32, 0L)
        buf.position(strOff)
        buf.put(strTab)
        return buf.array()
    }
}
