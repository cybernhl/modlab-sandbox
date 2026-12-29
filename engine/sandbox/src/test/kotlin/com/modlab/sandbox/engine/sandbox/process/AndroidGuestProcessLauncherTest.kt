package com.modlab.sandbox.engine.sandbox.process

import android.content.ContentProviderClient
import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.DeadObjectException
import io.mockk.every
import io.mockk.justRun
import io.mockk.mockk
import io.mockk.mockkConstructor
import io.mockk.mockkStatic
import io.mockk.unmockkConstructor
import io.mockk.unmockkStatic
import io.mockk.verify
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class AndroidGuestProcessLauncherTest {
    private val resolver = mockk<ContentResolver>(relaxed = true)
    private val context = mockk<Context> {
        every { packageName } returns HOST_PKG
        every { contentResolver } returns resolver
    }
    private val parsedUri = mockk<Uri>(relaxed = true)
    private val launcher = AndroidGuestProcessLauncher(context)

    @BeforeEach
    fun setUp() {
        mockkStatic(Uri::class)
        every { Uri.parse(any()) } returns parsedUri
        mockkConstructor(Bundle::class)
        justRun { anyConstructed<Bundle>().putString(any(), any()) }
        justRun { anyConstructed<Bundle>().putInt(any(), any()) }
    }

    @AfterEach
    fun tearDown() {
        unmockkConstructor(Bundle::class)
        unmockkStatic(Uri::class)
    }

    @Test
    fun `prewarmSlotProcess uses unstable client and returns PREWARMED on success`() {
        val response = mockk<Bundle> {
            every { getBoolean(GuestPrewarmContract.KEY_OK, false) } returns true
            every { getBoolean(GuestPrewarmContract.KEY_ALREADY_READY, false) } returns false
            every { getLong(GuestPrewarmContract.KEY_ELAPSED_MS, 0L) } returns 123L
        }
        val client = mockk<ContentProviderClient> {
            every { call(GuestPrewarmContract.METHOD_PREWARM_GUEST, null, any()) } returns response
            justRun { close() }
        }
        every { resolver.acquireUnstableContentProviderClient(parsedUri) } returns client

        val outcome = launcher.prewarmSlotProcess(slotIndex = 1, packageName = GUEST_PKG, userId = 0)

        assertEquals(PrewarmOutcomeStatus.PREWARMED, outcome.status)
        assertEquals(123L, outcome.elapsedMs)
        verify(exactly = 1) { resolver.acquireUnstableContentProviderClient(parsedUri) }
        verify(exactly = 0) { resolver.call(any<Uri>(), any(), any(), any()) }
        verify(exactly = 1) { client.close() }
    }

    @Test
    fun `prewarmSlotProcess closes unstable client and returns DEAD_SLOT on DeadObjectException`() {
        val client = mockk<ContentProviderClient> {
            every { call(GuestPrewarmContract.METHOD_PREWARM_GUEST, null, any()) } throws DeadObjectException()
            justRun { close() }
        }
        every { resolver.acquireUnstableContentProviderClient(parsedUri) } returns client

        val outcome = launcher.prewarmSlotProcess(slotIndex = 1, packageName = GUEST_PKG, userId = 0)

        assertEquals(PrewarmOutcomeStatus.DEAD_SLOT, outcome.status)
        verify(exactly = 1) { client.close() }
    }

    @Test
    fun `prewarmSlotProcess returns DEAD_SLOT when unstable client is unavailable`() {
        every { resolver.acquireUnstableContentProviderClient(parsedUri) } returns null

        val outcome = launcher.prewarmSlotProcess(slotIndex = 1, packageName = GUEST_PKG, userId = 0)

        assertEquals(PrewarmOutcomeStatus.DEAD_SLOT, outcome.status)
        verify(exactly = 0) { resolver.call(any<Uri>(), any(), any(), any()) }
    }

    companion object {
        private const val HOST_PKG = "com.modlab.sandbox"
        private const val GUEST_PKG = "com.example.guest"
    }
}
