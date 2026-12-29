package com.kerymov.domain_core.sync

import com.kerymov.domain_core.exceptions.AppException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class SyncStateCombiner(
    private val offlineDebounceMs: Long = DEFAULT_OFFLINE_DEBOUNCE_MS,
    private val cacheSyncTimeoutMs: Long = DEFAULT_CACHE_SYNC_TIMEOUT_MS,
) {

    fun <T> combine(
        snapshots: Flow<SnapshotSignal<T>>,
        isOnline: Flow<Boolean>,
        isRefreshing: Flow<Boolean> = flowOf(false),
    ): Flow<SyncedData<T>> {
        val accumulatedSnapshots: Flow<SnapshotAccumulator<T>> = snapshots.scan(
            initial = SnapshotAccumulator()
        ) { acc, signal ->
            when (signal) {
                is SnapshotSignal.Value -> acc.copy(
                    hasSnapshot = true,
                    lastData = signal.data,
                    hasCachedData = signal.hasData,
                    isFromCache = signal.isFromCache,
                    hasPendingWrites = signal.hasPendingWrites,
                    error = null
                )

                is SnapshotSignal.Failure -> acc.copy(
                    error = signal.exception
                )
            }
        }

        val rawFlow: Flow<RawSyncEmission<T>> = combine(
            accumulatedSnapshots,
            isOnline.distinctUntilChanged(),
            isRefreshing.distinctUntilChanged()
        ) { acc, online, refreshing ->
            val desiredStatus = resolveStatus(acc = acc, isOnline = online, isRefreshing = refreshing)
            RawSyncEmission(
                data = acc.lastData,
                syncState = SyncState(
                    status = desiredStatus,
                    hasPendingWrites = acc.hasPendingWrites
                ),
                isFromCache = acc.isFromCache,
                hasCachedData = acc.hasCachedData,
                isOnline = online,
                isRefreshing = refreshing
            )
        }.distinctUntilChanged()

        return channelFlow {
            val stateMutex = Mutex()
            var latestRaw: RawSyncEmission<T>? = null
            var lastEmittedStatus: SyncStatus? = null
            var offlineDebounceJob: Job? = null
            var stallTimeoutJob: Job? = null
            var hasStallTimedOut = false
            var prevOnline: Boolean? = null
            var prevRefreshing = false

            suspend fun emitWithStatus(raw: RawSyncEmission<T>, status: SyncStatus) {
                lastEmittedStatus = status
                send(
                    SyncedData(
                        data = raw.data,
                        syncState = raw.syncState.copy(status = status),
                        isFromCache = raw.isFromCache
                    )
                )
            }

            try {
                rawFlow.collect { raw ->
                    stateMutex.withLock {
                        val transitionedOnline = prevOnline == false && raw.isOnline
                        val startedRefreshing = !prevRefreshing && raw.isRefreshing
                        prevOnline = raw.isOnline
                        prevRefreshing = raw.isRefreshing
                        latestRaw = raw

                        val desiredStatus = raw.syncState.status

                        if (desiredStatus is SyncStatus.Synced ||
                            desiredStatus is SyncStatus.Error ||
                            !raw.isOnline ||
                            transitionedOnline ||
                            startedRefreshing
                        ) {
                            hasStallTimedOut = false
                        }

                        when {
                            desiredStatus is SyncStatus.Offline -> {
                                stallTimeoutJob?.cancel()
                                stallTimeoutJob = null

                                if (lastEmittedStatus is SyncStatus.Offline) {
                                    offlineDebounceJob?.cancel()
                                    offlineDebounceJob = null
                                    emitWithStatus(raw, desiredStatus)
                                } else {
                                    val interimStatus = when {
                                        lastEmittedStatus != null && lastEmittedStatus !is SyncStatus.InitialLoading ->
                                            lastEmittedStatus!!
                                        raw.hasCachedData -> SyncStatus.Syncing
                                        else -> SyncStatus.InitialLoading
                                    }
                                    emitWithStatus(raw, interimStatus)

                                    if (offlineDebounceJob?.isActive != true) {
                                        offlineDebounceJob = launch {
                                            delay(offlineDebounceMs)
                                            stateMutex.withLock {
                                                if (!isActive) return@withLock
                                                offlineDebounceJob = null
                                                val current = latestRaw ?: return@withLock
                                                val currentDesired = current.syncState.status
                                                if (currentDesired is SyncStatus.Offline) {
                                                    emitWithStatus(current, currentDesired)
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            (desiredStatus is SyncStatus.Syncing || desiredStatus is SyncStatus.InitialLoading) &&
                                raw.isOnline -> {
                                offlineDebounceJob?.cancel()
                                offlineDebounceJob = null

                                if (hasStallTimedOut) {
                                    stallTimeoutJob?.cancel()
                                    stallTimeoutJob = null
                                    emitWithStatus(raw, SyncStatus.Offline(hasCachedData = raw.hasCachedData))
                                } else {
                                    emitWithStatus(raw, desiredStatus)

                                    if (startedRefreshing || transitionedOnline) {
                                        stallTimeoutJob?.cancel()
                                        stallTimeoutJob = null
                                    }
                                    if (stallTimeoutJob?.isActive != true) {
                                        stallTimeoutJob = launch {
                                            delay(cacheSyncTimeoutMs)
                                            stateMutex.withLock {
                                                if (!isActive) return@withLock
                                                stallTimeoutJob = null
                                                val current = latestRaw ?: return@withLock
                                                val currentDesired = current.syncState.status
                                                if (current.isOnline &&
                                                    (currentDesired is SyncStatus.Syncing ||
                                                        currentDesired is SyncStatus.InitialLoading)
                                                ) {
                                                    hasStallTimedOut = true
                                                    emitWithStatus(
                                                        current,
                                                        SyncStatus.Offline(hasCachedData = current.hasCachedData)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            else -> {
                                offlineDebounceJob?.cancel()
                                offlineDebounceJob = null
                                stallTimeoutJob?.cancel()
                                stallTimeoutJob = null
                                emitWithStatus(raw, desiredStatus)
                            }
                        }
                    }
                }
            } finally {
                offlineDebounceJob?.cancel()
                stallTimeoutJob?.cancel()
            }
        }.distinctUntilChanged()
    }

    private fun <T> resolveStatus(
        acc: SnapshotAccumulator<T>,
        isOnline: Boolean,
        isRefreshing: Boolean,
    ): SyncStatus {
        val error = acc.error
        if (error != null) {
            return if (isRefreshing) {
                SyncStatus.Syncing
            } else {
                SyncStatus.Error(exception = error, hasCachedData = acc.hasCachedData)
            }
        }

        if (!acc.hasSnapshot) {
            return if (isOnline) {
                SyncStatus.InitialLoading
            } else {
                SyncStatus.Offline(hasCachedData = false)
            }
        }

        if (!isOnline) {
            return SyncStatus.Offline(hasCachedData = acc.hasCachedData)
        }

        return if (isRefreshing || acc.isFromCache || acc.hasPendingWrites) {
            SyncStatus.Syncing
        } else {
            SyncStatus.Synced
        }
    }

    private data class SnapshotAccumulator<T>(
        val hasSnapshot: Boolean = false,
        val lastData: T? = null,
        val hasCachedData: Boolean = false,
        val isFromCache: Boolean = true,
        val hasPendingWrites: Boolean = false,
        val error: AppException? = null,
    )

    private data class RawSyncEmission<T>(
        val data: T?,
        val syncState: SyncState,
        val isFromCache: Boolean,
        val hasCachedData: Boolean,
        val isOnline: Boolean,
        val isRefreshing: Boolean,
    )

    companion object {
        const val DEFAULT_OFFLINE_DEBOUNCE_MS = 1_500L
        const val DEFAULT_CACHE_SYNC_TIMEOUT_MS = 6_000L
    }
}
