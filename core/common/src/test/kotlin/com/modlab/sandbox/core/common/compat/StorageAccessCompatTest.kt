package com.modlab.sandbox.core.common.compat

import android.os.Build
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class StorageAccessCompatTest {

    @Test
    fun `all-files access exists only from API 30`() {
        assertFalse(StorageAccessCompat.supportsAllFilesAccess(Build.VERSION_CODES.Q))
        assertTrue(StorageAccessCompat.supportsAllFilesAccess(Build.VERSION_CODES.R))
        assertTrue(StorageAccessCompat.supportsAllFilesAccess(Build.VERSION_CODES.TIRAMISU))
    }

    @Test
    fun `legacy storage permissions are required below API 30`() {
        assertTrue(StorageAccessCompat.requiresLegacyStoragePermissions(Build.VERSION_CODES.Q))
        assertFalse(StorageAccessCompat.requiresLegacyStoragePermissions(Build.VERSION_CODES.R))
        assertFalse(StorageAccessCompat.requiresLegacyStoragePermissions(0))
    }

    @Test
    fun `legacy permission set covers read and write`() {
        assertArrayEquals(
            arrayOf(
                "android.permission.READ_EXTERNAL_STORAGE",
                "android.permission.WRITE_EXTERNAL_STORAGE",
            ),
            StorageAccessCompat.legacyStoragePermissions,
        )
    }
}
