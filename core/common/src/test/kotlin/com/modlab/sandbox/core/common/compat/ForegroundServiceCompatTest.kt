package com.modlab.sandbox.core.common.compat

import android.os.Build
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ForegroundServiceCompatTest {

    @Test
    fun `special use type is not supported below API 34`() {
        assertFalse(ForegroundServiceCompat.supportsSpecialUseType(30))
        assertFalse(ForegroundServiceCompat.supportsSpecialUseType(31))
        assertFalse(ForegroundServiceCompat.supportsSpecialUseType(32))
        assertFalse(ForegroundServiceCompat.supportsSpecialUseType(33))
    }

    @Test
    fun `special use type is supported from API 34`() {
        assertTrue(ForegroundServiceCompat.supportsSpecialUseType(Build.VERSION_CODES.UPSIDE_DOWN_CAKE))
        assertTrue(ForegroundServiceCompat.supportsSpecialUseType(35))
        assertTrue(ForegroundServiceCompat.supportsSpecialUseType(37))
    }
}
