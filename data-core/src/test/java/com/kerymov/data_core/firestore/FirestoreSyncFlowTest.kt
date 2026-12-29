package com.kerymov.data_core.firestore

import app.cash.turbine.test
import com.google.firebase.firestore.FirebaseFirestoreException
import com.kerymov.domain_core.exceptions.CommonException
import com.kerymov.domain_core.sync.NetworkMonitor
import com.kerymov.domain_core.sync.SyncStateCombiner
import com.kerymov.domain_core.sync.SyncStatus
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FirestoreSyncFlowTest {

    private val exceptionMapper = FirestoreExceptionMapper()

    @Test
    fun `transient reconnect probe failure retries with backoff and recovers without getting stuck offline`() = runTest {
        val isOnlineFlow = MutableStateFlow(true)
        val networkMonitor = object : NetworkMonitor {
            override val isOnline = isOnlineFlow
        }
        val snapshots = MutableSharedFlow<FirestoreSnapshot<String>>(replay = 1)
        snapshots.tryEmit(
            FirestoreSnapshot(data = "initial", isFromCache = false, hasPendingWrites = false)
        )

        var probeAttempts = 0
        val flow = observeFirestoreWithSyncStatus(
            observeSnapshots = { snapshots },
            networkMonitor = networkMonitor,
            syncStateCombiner = SyncStateCombiner(offlineDebounceMs = 1_500L, cacheSyncTimeoutMs = 6_000L),
            hasData = { it.isNotEmpty() },
            mapData = { it },
            mapError = { exceptionMapper.map(it) },
            probeServerOnReconnect = {
                probeAttempts++
                if (probeAttempts < 3) {
                    throw FirebaseFirestoreException("transient", FirebaseFirestoreException.Code.UNAVAILABLE)
                }
            },
            probeRetryInitialDelayMs = 2_000L,
            probeRetryMaxDelayMs = 15_000L
        )

        flow.test {
            runCurrent()
            assertEquals(SyncStatus.Synced, expectMostRecentItem().syncState.status)

            // Go offline and settle
            isOnlineFlow.value = false
            advanceTimeBy(1_500L)
            runCurrent()
            assertEquals(SyncStatus.Offline(hasCachedData = true), expectMostRecentItem().syncState.status)

            // Return online -> attempt 1 fails -> enters unreachableWhileOnline -> settles Offline
            isOnlineFlow.value = true
            runCurrent()
            assertEquals(1, probeAttempts)

            // After 1_999ms, attempt 2 has not fired yet
            advanceTimeBy(1_999L)
            runCurrent()
            assertEquals(1, probeAttempts)

            // At 2_000ms, attempt 2 fails -> next delay is 4_000ms
            advanceTimeBy(1L)
            runCurrent()
            assertEquals(2, probeAttempts)

            advanceTimeBy(3_999L)
            runCurrent()
            assertEquals(2, probeAttempts)

            // At +4_000ms, attempt 3 succeeds -> clears unreachableWhileOnline and recovers to Synced
            advanceTimeBy(1L)
            runCurrent()
            assertEquals(3, probeAttempts)
            assertEquals(SyncStatus.Synced, expectMostRecentItem().syncState.status)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `manual refresh success immediately clears unreachableWhileOnline and stops probe retries`() = runTest {
        val isOnlineFlow = MutableStateFlow(true)
        val networkMonitor = object : NetworkMonitor {
            override val isOnline = isOnlineFlow
        }
        val snapshots = MutableSharedFlow<FirestoreSnapshot<String>>(replay = 1)
        snapshots.tryEmit(
            FirestoreSnapshot(data = "initial", isFromCache = false, hasPendingWrites = false)
        )
        val manualRefreshEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

        var probeAttempts = 0
        val flow = observeFirestoreWithSyncStatus(
            observeSnapshots = { snapshots },
            networkMonitor = networkMonitor,
            syncStateCombiner = SyncStateCombiner(offlineDebounceMs = 1_500L, cacheSyncTimeoutMs = 6_000L),
            hasData = { it.isNotEmpty() },
            mapData = { it },
            mapError = { exceptionMapper.map(it) },
            probeServerOnReconnect = {
                probeAttempts++
                throw FirebaseFirestoreException("still failing", FirebaseFirestoreException.Code.UNAVAILABLE)
            },
            manualRefreshSuccess = manualRefreshEvents,
            probeRetryInitialDelayMs = 2_000L,
            probeRetryMaxDelayMs = 15_000L
        )

        flow.test {
            runCurrent()
            assertEquals(SyncStatus.Synced, expectMostRecentItem().syncState.status)

            isOnlineFlow.value = false
            advanceTimeBy(1_500L)
            runCurrent()
            assertEquals(SyncStatus.Offline(hasCachedData = true), expectMostRecentItem().syncState.status)

            // Reconnect probe fails immediately -> stays Offline (unreachableWhileOnline = true) without flickering
            isOnlineFlow.value = true
            advanceTimeBy(1_500L)
            runCurrent()
            assertEquals(1, probeAttempts)
            expectNoEvents()

            // Manual pull-to-refresh succeeds -> immediately recovers to Synced and cancels further probes
            manualRefreshEvents.tryEmit(Unit)
            runCurrent()
            assertEquals(SyncStatus.Synced, expectMostRecentItem().syncState.status)

            advanceTimeBy(10_000L)
            runCurrent()
            assertEquals(1, probeAttempts)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `non-connection exceptions do not retry and immediately emit Error`() = runTest {
        val isOnlineFlow = MutableStateFlow(true)
        val networkMonitor = object : NetworkMonitor {
            override val isOnline = isOnlineFlow
        }

        var attempts = 0
        val flow = observeFirestoreWithSyncStatus<String, String>(
            observeSnapshots = {
                flow {
                    attempts++
                    throw IllegalStateException("corrupt mapping")
                }
            },
            networkMonitor = networkMonitor,
            syncStateCombiner = SyncStateCombiner(),
            hasData = { it.isNotEmpty() },
            mapData = { it },
            mapError = { exceptionMapper.map(it) }
        )

        flow.test {
            runCurrent()
            val item = expectMostRecentItem()
            assertTrue(item.syncState.status is SyncStatus.Error)
            assertEquals(CommonException.UnknownException, (item.syncState.status as SyncStatus.Error).exception)
            assertEquals(1, attempts)

            advanceTimeBy(30_000L)
            runCurrent()
            assertEquals(1, attempts)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `repeated online connection errors use capped exponential backoff without flickering Syncing`() = runTest {
        val isOnlineFlow = MutableStateFlow(true)
        val networkMonitor = object : NetworkMonitor {
            override val isOnline = isOnlineFlow
        }

        var attempts = 0
        val observedStatuses = mutableListOf<SyncStatus>()
        val flow = observeFirestoreWithSyncStatus<String, String>(
            observeSnapshots = {
                flow {
                    attempts++
                    if (attempts <= 3) {
                        throw FirebaseFirestoreException("unavailable", FirebaseFirestoreException.Code.UNAVAILABLE)
                    }
                    emit(FirestoreSnapshot(data = "ok", isFromCache = false, hasPendingWrites = false))
                }
            },
            networkMonitor = networkMonitor,
            syncStateCombiner = SyncStateCombiner(offlineDebounceMs = 1_500L, cacheSyncTimeoutMs = 6_000L),
            hasData = { it.isNotEmpty() },
            mapData = { it },
            mapError = { exceptionMapper.map(it) },
            onlineRetryInitialDelayMs = 2_000L,
            onlineRetryMaxDelayMs = 30_000L
        )

        flow.test {
            runCurrent()
            assertEquals(1, attempts)

            // Wait 1_500ms -> settles Offline(hasCachedData = false)
            advanceTimeBy(1_500L)
            runCurrent()
            observedStatuses.add(expectMostRecentItem().syncState.status)
            assertEquals(SyncStatus.Offline(hasCachedData = false), observedStatuses.last())

            // At 2_000ms total -> attempt 2 fails; must NOT flicker to Syncing
            advanceTimeBy(500L)
            runCurrent()
            assertEquals(2, attempts)
            expectNoEvents()

            // Attempt 2 -> 3 backoff is 4_000ms
            advanceTimeBy(3_999L)
            runCurrent()
            assertEquals(2, attempts)
            expectNoEvents()

            advanceTimeBy(1L)
            runCurrent()
            assertEquals(3, attempts)
            expectNoEvents()

            // Attempt 3 -> 4 backoff is 8_000ms
            advanceTimeBy(7_999L)
            runCurrent()
            assertEquals(3, attempts)
            expectNoEvents()

            // At +8_000ms -> attempt 4 succeeds and emits Synced
            advanceTimeBy(1L)
            runCurrent()
            assertEquals(4, attempts)
            val synced = expectMostRecentItem()
            assertEquals("ok", synced.data)
            assertEquals(SyncStatus.Synced, synced.syncState.status)

            cancelAndIgnoreRemainingEvents()
        }
    }
}
