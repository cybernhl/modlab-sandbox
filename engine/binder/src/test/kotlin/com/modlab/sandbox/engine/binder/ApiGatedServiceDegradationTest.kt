package com.modlab.sandbox.engine.binder

import android.os.Build
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ApiGatedServiceDegradationTest {
    @Test
    fun `locale service (API 33+) is degraded on Android 10-12 but installed on 13+`() {
        val localeMinApi = Build.VERSION_CODES.TIRAMISU
        assertTrue(isBelowMinApiLevel(Build.VERSION_CODES.Q, localeMinApi))
        assertTrue(isBelowMinApiLevel(Build.VERSION_CODES.R, localeMinApi))
        assertTrue(isBelowMinApiLevel(Build.VERSION_CODES.S_V2, localeMinApi))
        assertFalse(isBelowMinApiLevel(Build.VERSION_CODES.TIRAMISU, localeMinApi))
        assertFalse(isBelowMinApiLevel(Build.VERSION_CODES.VANILLA_ICE_CREAM, localeMinApi))
    }

    @Test
    fun `activity_client service (API 30+) is degraded on Android 10 but installed on 11+`() {
        val activityClientMinApi = Build.VERSION_CODES.R
        assertTrue(isBelowMinApiLevel(Build.VERSION_CODES.Q, activityClientMinApi))
        assertFalse(isBelowMinApiLevel(Build.VERSION_CODES.R, activityClientMinApi))
        assertFalse(isBelowMinApiLevel(Build.VERSION_CODES.S, activityClientMinApi))
    }

    @Test
    fun `services available since API 29 are never degraded on supported devices`() {
        val minApi = Build.VERSION_CODES.Q
        assertTrue(isBelowMinApiLevel(Build.VERSION_CODES.P, minApi))
        assertFalse(isBelowMinApiLevel(Build.VERSION_CODES.Q, minApi))
        assertFalse(isBelowMinApiLevel(Build.VERSION_CODES.UPSIDE_DOWN_CAKE, minApi))
    }

    @Test
    fun `JVM unit test SDK_INT 0 is not treated as an old device`() {
        assertFalse(isBelowMinApiLevel(0, Build.VERSION_CODES.TIRAMISU))
        assertFalse(isBelowMinApiLevel(0, Build.VERSION_CODES.Q))
    }
}
