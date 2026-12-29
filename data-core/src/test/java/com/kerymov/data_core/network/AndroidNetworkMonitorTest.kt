package com.kerymov.data_core.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import app.cash.turbine.test
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AndroidNetworkMonitorTest {

    private fun validatedCapabilities(): NetworkCapabilities = mockk {
        every { hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) } returns true
        every { hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) } returns true
    }

    private fun unvalidatedCapabilities(): NetworkCapabilities = mockk {
        every { hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) } returns true
        every { hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) } returns false
    }

    private fun mockContext(cm: ConnectivityManager?): Context {
        val appContext = mockk<Context> {
            every { getSystemService(ConnectivityManager::class.java) } returns cm
        }
        return mockk {
            every { applicationContext } returns appContext
        }
    }

    @Test
    fun `emits initial status and reacts to onCapabilitiesChanged`() = runTest {
        val network = mockk<Network>()
        val callbackSlot = slot<ConnectivityManager.NetworkCallback>()
        val cm = mockk<ConnectivityManager>(relaxed = true) {
            every { activeNetwork } returns network
            every { getNetworkCapabilities(network) } returns validatedCapabilities()
            every { registerDefaultNetworkCallback(capture(callbackSlot)) } just runs
        }

        val monitor = AndroidNetworkMonitor(mockContext(cm), backgroundScope)

        monitor.isOnline.test {
            assertTrue(awaitItem())

            callbackSlot.captured.onCapabilitiesChanged(network, unvalidatedCapabilities())
            assertFalse(awaitItem())

            callbackSlot.captured.onCapabilitiesChanged(network, validatedCapabilities())
            assertTrue(awaitItem())

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `onLost emits false even when activeNetwork still briefly returns the lost network`() = runTest {
        val lostNetwork = mockk<Network>()
        val callbackSlot = slot<ConnectivityManager.NetworkCallback>()
        val cm = mockk<ConnectivityManager>(relaxed = true) {
            every { activeNetwork } returns lostNetwork
            every { getNetworkCapabilities(lostNetwork) } returns validatedCapabilities()
            every { registerDefaultNetworkCallback(capture(callbackSlot)) } just runs
        }

        val monitor = AndroidNetworkMonitor(mockContext(cm), backgroundScope)

        monitor.isOnline.test {
            assertTrue(awaitItem())

            // Simulate API 26-30+ race where activeNetwork still points to lostNetwork during onLost
            callbackSlot.captured.onLost(lostNetwork)
            assertFalse(awaitItem())

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `onLost stays online when activeNetwork already switched to a different validated network`() = runTest {
        val oldNetwork = mockk<Network>()
        val newNetwork = mockk<Network>()
        var currentActive: Network? = oldNetwork
        val callbackSlot = slot<ConnectivityManager.NetworkCallback>()
        val cm = mockk<ConnectivityManager>(relaxed = true) {
            every { activeNetwork } answers { currentActive }
            every { getNetworkCapabilities(oldNetwork) } returns validatedCapabilities()
            every { getNetworkCapabilities(newNetwork) } returns validatedCapabilities()
            every { registerDefaultNetworkCallback(capture(callbackSlot)) } just runs
        }

        val monitor = AndroidNetworkMonitor(mockContext(cm), backgroundScope)

        monitor.isOnline.test {
            assertTrue(awaitItem())

            currentActive = newNetwork
            callbackSlot.captured.onLost(oldNetwork)
            expectNoEvents()

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `expires replay cache immediately after stop timeout so re-subscribing reads fresh status`() = runTest {
        val network = mockk<Network>()
        var currentActive: Network? = network
        val callbackSlot = slot<ConnectivityManager.NetworkCallback>()
        val cm = mockk<ConnectivityManager>(relaxed = true) {
            every { activeNetwork } answers { currentActive }
            every { getNetworkCapabilities(network) } returns validatedCapabilities()
            every { registerDefaultNetworkCallback(capture(callbackSlot)) } just runs
        }

        val monitor = AndroidNetworkMonitor(mockContext(cm), backgroundScope)

        // First subscriber observes online == true and disconnects (e.g. app backgrounded)
        assertTrue(monitor.isOnline.first())

        // Wait past STOP_TIMEOUT_MS so upstream unregisters and replay cache expires (replayExpirationMillis = 0L)
        advanceTimeBy(AndroidNetworkMonitor.STOP_TIMEOUT_MS + 1L)
        runCurrent()
        verify(exactly = 1) { cm.unregisterNetworkCallback(any<ConnectivityManager.NetworkCallback>()) }

        // Network went offline while backgrounded
        currentActive = null

        // New subscriber must receive fresh false, NOT stale cached true
        assertFalse(monitor.isOnline.first())
    }

    @Test
    fun `fails open when ConnectivityManager is null and preserves initial status if registration throws`() = runTest {
        val nullCmMonitor = AndroidNetworkMonitor(mockContext(null), backgroundScope)
        assertTrue(nullCmMonitor.isOnline.first())

        val network = mockk<Network>()
        val throwingCm = mockk<ConnectivityManager>(relaxed = true) {
            every { activeNetwork } returns network
            every { getNetworkCapabilities(network) } returns validatedCapabilities()
            every { registerDefaultNetworkCallback(any()) } throws SecurityException("OEM restriction")
        }
        val throwingMonitor = AndroidNetworkMonitor(mockContext(throwingCm), backgroundScope)

        throwingMonitor.isOnline.test {
            assertTrue(awaitItem())
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
        advanceTimeBy(AndroidNetworkMonitor.STOP_TIMEOUT_MS + 1L)
        runCurrent()
        verify(exactly = 0) { throwingCm.unregisterNetworkCallback(any<ConnectivityManager.NetworkCallback>()) }
    }
}
