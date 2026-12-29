package com.kerymov.domain_core.sync

import app.cash.turbine.test
import com.kerymov.domain_core.exceptions.CommonException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SyncStateCombinerTest {

    private val combiner = SyncStateCombiner(
        offlineDebounceMs = 1_500L,
        cacheSyncTimeoutMs = 6_000L
    )

    @Test
    fun `cold start online with cached data shows Syncing then transitions to Synced immediately`() = runTest {
        val snapshots = MutableSharedFlow<SnapshotSignal<List<String>>>(extraBufferCapacity = 4)
        val isOnline = MutableStateFlow(true)

        combiner.combine(snapshots, isOnline).test {
            val initial = awaitItem()
            assertNull(initial.data)
            assertEquals(SyncStatus.InitialLoading, initial.syncState.status)
            assertFalse(initial.isConfirmedFromServer)

            snapshots.tryEmit(
                SnapshotSignal.Value(
                    data = listOf("Room A"),
                    hasData = true,
                    isFromCache = true,
                    hasPendingWrites = false
                )
            )
            val cached = awaitItem()
            assertEquals(listOf("Room A"), cached.data)
            assertEquals(SyncStatus.Syncing, cached.syncState.status)
            assertTrue(cached.isFromCache)
            assertFalse(cached.isConfirmedFromServer)

            snapshots.tryEmit(
                SnapshotSignal.Value(
                    data = listOf("Room A", "Room B"),
                    hasData = true,
                    isFromCache = false,
                    hasPendingWrites = false
                )
            )
            // Immediate transition with 0 ms delay
            val synced = awaitItem()
            assertEquals(listOf("Room A", "Room B"), synced.data)
            assertEquals(SyncStatus.Synced, synced.syncState.status)
            assertFalse(synced.isFromCache)
            assertTrue(synced.isConfirmedFromServer)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `cold start online distinguishes empty cache from confirmed empty server data`() = runTest {
        val snapshots = MutableSharedFlow<SnapshotSignal<List<String>>>(extraBufferCapacity = 4)
        val isOnline = MutableStateFlow(true)

        combiner.combine(snapshots, isOnline).test {
            assertEquals(SyncStatus.InitialLoading, awaitItem().syncState.status)

            snapshots.tryEmit(
                SnapshotSignal.Value(
                    data = emptyList(),
                    hasData = false,
                    isFromCache = true,
                    hasPendingWrites = false
                )
            )
            val cachedEmpty = awaitItem()
            assertEquals(emptyList<String>(), cachedEmpty.data)
            assertEquals(SyncStatus.Syncing, cachedEmpty.syncState.status)
            assertTrue(cachedEmpty.isFromCache)
            assertFalse(cachedEmpty.isConfirmedFromServer)

            snapshots.tryEmit(
                SnapshotSignal.Value(
                    data = emptyList(),
                    hasData = false,
                    isFromCache = false,
                    hasPendingWrites = false
                )
            )
            val confirmedEmpty = awaitItem()
            assertEquals(emptyList<String>(), confirmedEmpty.data)
            assertEquals(SyncStatus.Synced, confirmedEmpty.syncState.status)
            assertFalse(confirmedEmpty.isFromCache)
            assertTrue(confirmedEmpty.isConfirmedFromServer)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `cold start offline with empty cache debounces to Offline with hasCachedData false`() = runTest {
        val snapshots = MutableSharedFlow<SnapshotSignal<List<String>>>(extraBufferCapacity = 4)
        val isOnline = MutableStateFlow(false)

        combiner.combine(snapshots, isOnline).test {
            val initial = awaitItem()
            assertEquals(SyncStatus.InitialLoading, initial.syncState.status)

            snapshots.tryEmit(
                SnapshotSignal.Value(
                    data = emptyList(),
                    hasData = false,
                    isFromCache = true,
                    hasPendingWrites = false
                )
            )
            val interim = awaitItem()
            assertEquals(emptyList<String>(), interim.data)
            assertEquals(SyncStatus.InitialLoading, interim.syncState.status)

            advanceTimeBy(1_499L)
            runCurrent()
            expectNoEvents()

            advanceTimeBy(1L)
            runCurrent()
            val offline = awaitItem()
            assertEquals(SyncStatus.Offline(hasCachedData = false), offline.syncState.status)
            assertFalse(offline.isConfirmedFromServer)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `cold start offline with cached data renders cached items immediately then debounces Offline status`() = runTest {
        val snapshots = MutableSharedFlow<SnapshotSignal<List<String>>>(extraBufferCapacity = 4)
        val isOnline = MutableStateFlow(false)

        combiner.combine(snapshots, isOnline).test {
            assertEquals(SyncStatus.InitialLoading, awaitItem().syncState.status)

            snapshots.tryEmit(
                SnapshotSignal.Value(
                    data = listOf("Cached Room"),
                    hasData = true,
                    isFromCache = true,
                    hasPendingWrites = false
                )
            )
            // Cached data must appear immediately (not delayed by offline debounce)
            val immediateCached = awaitItem()
            assertEquals(listOf("Cached Room"), immediateCached.data)
            assertEquals(SyncStatus.Syncing, immediateCached.syncState.status)

            advanceTimeBy(1_500L)
            runCurrent()

            val offline = awaitItem()
            assertEquals(listOf("Cached Room"), offline.data)
            assertEquals(SyncStatus.Offline(hasCachedData = true), offline.syncState.status)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `asymmetric debounce suppresses brief offline blip and recovers immediately from sustained offline`() = runTest {
        val snapshots = MutableSharedFlow<SnapshotSignal<List<String>>>(extraBufferCapacity = 4)
        val isOnline = MutableStateFlow(true)

        combiner.combine(snapshots, isOnline).test {
            awaitItem() // InitialLoading
            snapshots.tryEmit(
                SnapshotSignal.Value(
                    data = listOf("Room 1"),
                    hasData = true,
                    isFromCache = false,
                    hasPendingWrites = false
                )
            )
            assertEquals(SyncStatus.Synced, awaitItem().syncState.status)

            // Brief network drop (800ms < 1500ms) -> zero Offline emission
            isOnline.value = false
            advanceTimeBy(800L)
            runCurrent()
            isOnline.value = true
            advanceTimeBy(1_000L)
            runCurrent()
            expectNoEvents()

            // Sustained network drop (>= 1500ms) -> emits Offline
            isOnline.value = false
            advanceTimeBy(1_499L)
            runCurrent()
            expectNoEvents()

            advanceTimeBy(1L)
            runCurrent()
            assertEquals(SyncStatus.Offline(hasCachedData = true), awaitItem().syncState.status)

            // Recovery to online -> immediate Synced (0ms delay)
            isOnline.value = true
            val recovered = awaitItem()
            assertEquals(SyncStatus.Synced, recovered.syncState.status)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `captive portal stuck on cache while online degrades to Offline after timeout and recovers immediately`() = runTest {
        val snapshots = MutableSharedFlow<SnapshotSignal<List<String>>>(extraBufferCapacity = 4)
        val isOnline = MutableStateFlow(true)

        combiner.combine(snapshots, isOnline).test {
            awaitItem() // InitialLoading

            snapshots.tryEmit(
                SnapshotSignal.Value(
                    data = listOf("Stale Room"),
                    hasData = true,
                    isFromCache = true,
                    hasPendingWrites = false
                )
            )
            assertEquals(SyncStatus.Syncing, awaitItem().syncState.status)

            advanceTimeBy(5_999L)
            runCurrent()
            expectNoEvents()

            advanceTimeBy(1L)
            runCurrent()
            assertEquals(SyncStatus.Offline(hasCachedData = true), awaitItem().syncState.status)

            // Server finally responds -> immediate Synced
            snapshots.tryEmit(
                SnapshotSignal.Value(
                    data = listOf("Fresh Room"),
                    hasData = true,
                    isFromCache = false,
                    hasPendingWrites = false
                )
            )
            val synced = awaitItem()
            assertEquals(listOf("Fresh Room"), synced.data)
            assertEquals(SyncStatus.Synced, synced.syncState.status)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `pending local writes update immediately both online and while already offline`() = runTest {
        val snapshots = MutableSharedFlow<SnapshotSignal<String>>(extraBufferCapacity = 4)
        val isOnline = MutableStateFlow(true)

        combiner.combine(snapshots, isOnline).test {
            awaitItem() // InitialLoading

            snapshots.tryEmit(
                SnapshotSignal.Value(
                    data = "solve-1",
                    hasData = true,
                    isFromCache = false,
                    hasPendingWrites = true
                )
            )
            val syncingPending = awaitItem()
            assertEquals(SyncStatus.Syncing, syncingPending.syncState.status)
            assertTrue(syncingPending.syncState.hasPendingWrites)

            snapshots.tryEmit(
                SnapshotSignal.Value(
                    data = "solve-1",
                    hasData = true,
                    isFromCache = false,
                    hasPendingWrites = false
                )
            )
            val synced = awaitItem()
            assertEquals(SyncStatus.Synced, synced.syncState.status)
            assertFalse(synced.syncState.hasPendingWrites)

            // Go offline and settle
            isOnline.value = false
            advanceTimeBy(1_500L)
            runCurrent()
            val offlineClean = awaitItem()
            assertEquals(SyncStatus.Offline(hasCachedData = true), offlineClean.syncState.status)
            assertFalse(offlineClean.syncState.hasPendingWrites)

            // Local write while already offline updates immediately without another 1500ms delay
            snapshots.tryEmit(
                SnapshotSignal.Value(
                    data = "solve-1-ack",
                    hasData = true,
                    isFromCache = true,
                    hasPendingWrites = true
                )
            )
            val offlinePending = awaitItem()
            assertEquals(SyncStatus.Offline(hasCachedData = true), offlinePending.syncState.status)
            assertTrue(offlinePending.syncState.hasPendingWrites)

            // Reconnect while still pending -> immediately Syncing with hasPendingWrites=true
            isOnline.value = true
            val reconnectingPending = awaitItem()
            assertEquals(SyncStatus.Syncing, reconnectingPending.syncState.status)
            assertTrue(reconnectingPending.syncState.hasPendingWrites)

            // Flush completes
            snapshots.tryEmit(
                SnapshotSignal.Value(
                    data = "solve-1-ack",
                    hasData = true,
                    isFromCache = false,
                    hasPendingWrites = false
                )
            )
            val finalSynced = awaitItem()
            assertEquals(SyncStatus.Synced, finalSynced.syncState.status)
            assertFalse(finalSynced.syncState.hasPendingWrites)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `listener error preserves last cached data and clears on recovery snapshot`() = runTest {
        val snapshots = MutableSharedFlow<SnapshotSignal<List<String>>>(extraBufferCapacity = 4)
        val isOnline = MutableStateFlow(true)
        val exception = CommonException.ConnectionException(RuntimeException("unavailable"))

        combiner.combine(snapshots, isOnline).test {
            awaitItem() // InitialLoading

            snapshots.tryEmit(
                SnapshotSignal.Value(
                    data = listOf("Room A"),
                    hasData = true,
                    isFromCache = false,
                    hasPendingWrites = false
                )
            )
            assertEquals(SyncStatus.Synced, awaitItem().syncState.status)

            snapshots.tryEmit(SnapshotSignal.Failure(exception))
            val errorState = awaitItem()
            assertEquals(listOf("Room A"), errorState.data)
            assertEquals(
                SyncStatus.Error(exception = exception, hasCachedData = true),
                errorState.syncState.status
            )

            snapshots.tryEmit(
                SnapshotSignal.Value(
                    data = listOf("Room A", "Room B"),
                    hasData = true,
                    isFromCache = false,
                    hasPendingWrites = false
                )
            )
            val recovered = awaitItem()
            assertEquals(listOf("Room A", "Room B"), recovered.data)
            assertEquals(SyncStatus.Synced, recovered.syncState.status)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `cached snapshot and pending write arriving mid-debounce do not extend 1500ms offline deadline`() = runTest {
        val snapshots = MutableSharedFlow<SnapshotSignal<List<String>>>(extraBufferCapacity = 4)
        val isOnline = MutableStateFlow(true)

        combiner.combine(snapshots, isOnline).test {
            awaitItem() // InitialLoading

            snapshots.tryEmit(
                SnapshotSignal.Value(
                    data = listOf("Room A"),
                    hasData = true,
                    isFromCache = false,
                    hasPendingWrites = false
                )
            )
            assertEquals(SyncStatus.Synced, awaitItem().syncState.status)

            // Drop offline -> 1_500ms debounce starts at t=0
            isOnline.value = false
            advanceTimeBy(1_000L)
            runCurrent()
            expectNoEvents()

            // At t=1_000ms, a cached snapshot with pending write arrives
            snapshots.tryEmit(
                SnapshotSignal.Value(
                    data = listOf("Room A", "Local Draft"),
                    hasData = true,
                    isFromCache = true,
                    hasPendingWrites = true
                )
            )
            val interimUpdate = awaitItem()
            assertEquals(listOf("Room A", "Local Draft"), interimUpdate.data)
            assertEquals(SyncStatus.Synced, interimUpdate.syncState.status)
            assertTrue(interimUpdate.syncState.hasPendingWrites)

            // Deadline must remain at t=1_500ms (500ms remaining), NOT reset to t=2_500ms
            advanceTimeBy(499L)
            runCurrent()
            expectNoEvents()

            advanceTimeBy(1L)
            runCurrent()
            val offline = awaitItem()
            assertEquals(listOf("Room A", "Local Draft"), offline.data)
            assertEquals(SyncStatus.Offline(hasCachedData = true), offline.syncState.status)
            assertTrue(offline.syncState.hasPendingWrites)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `stuck InitialLoading while online degrades to Offline after cacheSyncTimeoutMs`() = runTest {
        val snapshots = MutableSharedFlow<SnapshotSignal<List<String>>>(extraBufferCapacity = 4)
        val isOnline = MutableStateFlow(true)

        combiner.combine(snapshots, isOnline).test {
            assertEquals(SyncStatus.InitialLoading, awaitItem().syncState.status)

            advanceTimeBy(5_999L)
            runCurrent()
            expectNoEvents()

            advanceTimeBy(1L)
            runCurrent()
            val timedOut = awaitItem()
            assertEquals(SyncStatus.Offline(hasCachedData = false), timedOut.syncState.status)

            // Server snapshot finally arrives -> immediate Synced
            snapshots.tryEmit(
                SnapshotSignal.Value(
                    data = listOf("Room 1"),
                    hasData = true,
                    isFromCache = false,
                    hasPendingWrites = false
                )
            )
            assertEquals(SyncStatus.Synced, awaitItem().syncState.status)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `stuck pending write while online degrades to Offline after cacheSyncTimeoutMs`() = runTest {
        val snapshots = MutableSharedFlow<SnapshotSignal<String>>(extraBufferCapacity = 4)
        val isOnline = MutableStateFlow(true)

        combiner.combine(snapshots, isOnline).test {
            awaitItem() // InitialLoading

            snapshots.tryEmit(
                SnapshotSignal.Value(
                    data = "solve-1",
                    hasData = true,
                    isFromCache = false,
                    hasPendingWrites = true
                )
            )
            assertEquals(SyncStatus.Syncing, awaitItem().syncState.status)

            advanceTimeBy(5_999L)
            runCurrent()
            expectNoEvents()

            advanceTimeBy(1L)
            runCurrent()
            val timedOut = awaitItem()
            assertEquals(SyncStatus.Offline(hasCachedData = true), timedOut.syncState.status)
            assertTrue(timedOut.syncState.hasPendingWrites)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `new cached snapshot arriving after cache-sync timeout does not bounce back to Syncing`() = runTest {
        val snapshots = MutableSharedFlow<SnapshotSignal<List<String>>>(extraBufferCapacity = 4)
        val isOnline = MutableStateFlow(true)
        val isRefreshing = MutableStateFlow(false)

        combiner.combine(snapshots, isOnline, isRefreshing).test {
            awaitItem() // InitialLoading

            snapshots.tryEmit(
                SnapshotSignal.Value(
                    data = listOf("Cached 1"),
                    hasData = true,
                    isFromCache = true,
                    hasPendingWrites = false
                )
            )
            assertEquals(SyncStatus.Syncing, awaitItem().syncState.status)

            advanceTimeBy(6_000L)
            runCurrent()
            assertEquals(SyncStatus.Offline(hasCachedData = true), awaitItem().syncState.status)

            // Another cached snapshot arrives while still unconfirmed by server -> must stay Offline
            snapshots.tryEmit(
                SnapshotSignal.Value(
                    data = listOf("Cached 1", "Cached 2"),
                    hasData = true,
                    isFromCache = true,
                    hasPendingWrites = false
                )
            )
            val updatedOffline = awaitItem()
            assertEquals(listOf("Cached 1", "Cached 2"), updatedOffline.data)
            assertEquals(SyncStatus.Offline(hasCachedData = true), updatedOffline.syncState.status)

            // Explicit refresh transition allows Syncing again
            isRefreshing.value = true
            assertEquals(SyncStatus.Syncing, awaitItem().syncState.status)

            cancelAndIgnoreRemainingEvents()
        }
    }
}
