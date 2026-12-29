package com.kerymov.data_core.firestore

import com.kerymov.domain_core.exceptions.AppException
import com.kerymov.domain_core.exceptions.CommonException
import com.kerymov.domain_core.sync.NetworkMonitor
import com.kerymov.domain_core.sync.SnapshotSignal
import com.kerymov.domain_core.sync.SyncStateCombiner
import com.kerymov.domain_core.sync.SyncStatus
import com.kerymov.domain_core.sync.SyncedData
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Shared signal-level sync orchestrator bridging a streaming [SnapshotSignal] source with
 * [NetworkMonitor] and [SyncStateCombiner]:
 * - Resubscribes automatically after transient connection failures with capped exponential backoff
 *   while online, or waits until connectivity returns while offline.
 * - Triggers an automatic server verification probe when returning online from a settled offline
 *   state, retrying transient probe failures with capped exponential backoff until the server is
 *   reachable, connectivity drops, or a fresh non-cache snapshot / manual refresh succeeds.
 */
@OptIn(ExperimentalCoroutinesApi::class)
fun <R> observeSignalsWithSyncStatus(
    observeSignals: () -> Flow<SnapshotSignal<R>>,
    networkMonitor: NetworkMonitor,
    syncStateCombiner: SyncStateCombiner,
    mapError: (Throwable) -> AppException,
    probeServerOnReconnect: (suspend () -> Unit)? = null,
    manualRefreshSuccess: Flow<Unit> = emptyFlow(),
    shouldContinue: (SyncedData<R>) -> Boolean = { true },
    onlineRetryInitialDelayMs: Long = DEFAULT_ONLINE_RETRY_INITIAL_DELAY_MS,
    onlineRetryMaxDelayMs: Long = DEFAULT_ONLINE_RETRY_MAX_DELAY_MS,
    probeRetryInitialDelayMs: Long = DEFAULT_PROBE_RETRY_INITIAL_DELAY_MS,
    probeRetryMaxDelayMs: Long = DEFAULT_PROBE_RETRY_MAX_DELAY_MS,
): Flow<SyncedData<R>> = channelFlow {
    val isReconnecting = MutableStateFlow(false)
    val unreachableWhileOnline = MutableStateFlow(false)
    val hadSettledOffline = AtomicBoolean(false)
    val onlineRetryAttempt = AtomicInteger(0)

    val signals: Flow<SnapshotSignal<R>> = flow { emitAll(observeSignals()) }
        .onEach { signal ->
            if (signal is SnapshotSignal.Value && !signal.isFromCache) {
                onlineRetryAttempt.set(0)
                unreachableWhileOnline.value = false
                isReconnecting.value = false
            }
        }
        .retryWhen { cause, _ ->
            if (cause is CancellationException) return@retryWhen false
            val mapped = mapError(cause)
            if (mapped is CommonException.ConnectionException) {
                val currentlyOnline = networkMonitor.isOnline.first()
                if (currentlyOnline) {
                    unreachableWhileOnline.value = true
                    isReconnecting.value = false
                    val attempt = onlineRetryAttempt.getAndIncrement()
                    val backoffMs = computeExponentialBackoffMs(
                        attempt = attempt,
                        initialDelayMs = onlineRetryInitialDelayMs,
                        maxDelayMs = onlineRetryMaxDelayMs
                    )
                    val wentOffline = withTimeoutOrNull(backoffMs) {
                        networkMonitor.isOnline.first { !it }
                        true
                    } == true
                    if (wentOffline) {
                        networkMonitor.isOnline.first { it }
                        onlineRetryAttempt.set(0)
                        unreachableWhileOnline.value = false
                        isReconnecting.value = true
                    }
                    // When retrying while already unreachable online, keep unreachableWhileOnline = true
                    // until a server snapshot arrives so repeated failures do not flicker the TopBar.
                } else {
                    unreachableWhileOnline.value = true
                    isReconnecting.value = false
                    networkMonitor.isOnline.first { it }
                    onlineRetryAttempt.set(0)
                    unreachableWhileOnline.value = false
                    isReconnecting.value = true
                }
                true
            } else {
                false
            }
        }
        .catch { throwable ->
            if (throwable is CancellationException) throw throwable
            emit(SnapshotSignal.Failure(mapError(throwable)))
        }

    val manualRefreshJob = launch {
        manualRefreshSuccess.collect {
            onlineRetryAttempt.set(0)
            unreachableWhileOnline.value = false
            isReconnecting.value = false
        }
    }

    val reconnectWatcherJob = if (probeServerOnReconnect != null) {
        launch {
            var wasOnline: Boolean? = null
            networkMonitor.isOnline
                .distinctUntilChanged()
                .collectLatest { online ->
                    val transitionedOnline = wasOnline == false && online
                    wasOnline = online

                    if (!online) {
                        isReconnecting.value = false
                        unreachableWhileOnline.value = false
                    } else if (transitionedOnline && hadSettledOffline.get()) {
                        isReconnecting.value = true
                        unreachableWhileOnline.value = false
                        var probeAttempt = 0
                        while (currentCoroutineContext().isActive) {
                            if (probeAttempt > 0 && !unreachableWhileOnline.value) {
                                break
                            }
                            try {
                                probeServerOnReconnect()
                                unreachableWhileOnline.value = false
                                isReconnecting.value = false
                                break
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                unreachableWhileOnline.value = true
                                isReconnecting.value = false
                                val backoffMs = computeExponentialBackoffMs(
                                    attempt = probeAttempt,
                                    initialDelayMs = probeRetryInitialDelayMs,
                                    maxDelayMs = probeRetryMaxDelayMs
                                )
                                probeAttempt++
                                val clearedWhileWaiting = withTimeoutOrNull(backoffMs) {
                                    unreachableWhileOnline.first { !it }
                                    true
                                } == true
                                if (clearedWhileWaiting) break
                            }
                        }
                    }
                }
        }
    } else {
        null
    }

    val effectiveOnline = combine(
        networkMonitor.isOnline.distinctUntilChanged(),
        unreachableWhileOnline
    ) { online, unreachable ->
        online && !unreachable
    }.distinctUntilChanged()

    try {
        syncStateCombiner.combine(
            snapshots = signals,
            isOnline = effectiveOnline,
            isRefreshing = isReconnecting
        )
            .transformWhile { synced ->
                when (synced.syncState.status) {
                    is SyncStatus.Offline -> hadSettledOffline.set(true)
                    SyncStatus.Synced -> {
                        hadSettledOffline.set(false)
                        isReconnecting.value = false
                    }
                    else -> Unit
                }
                emit(synced)
                shouldContinue(synced)
            }
            .collect { send(it) }
    } finally {
        reconnectWatcherJob?.cancel()
        manualRefreshJob.cancel()
    }
}

/**
 * Bridges a Firestore snapshot source with [NetworkMonitor] and [SyncStateCombiner] via
 * [observeSignalsWithSyncStatus].
 */
fun <T, R> observeFirestoreWithSyncStatus(
    observeSnapshots: () -> Flow<FirestoreSnapshot<T>>,
    networkMonitor: NetworkMonitor,
    syncStateCombiner: SyncStateCombiner,
    hasData: (R) -> Boolean,
    mapData: (T) -> R,
    mapError: (Throwable) -> AppException,
    probeServerOnReconnect: (suspend () -> Unit)? = null,
    manualRefreshSuccess: Flow<Unit> = emptyFlow(),
    onlineRetryInitialDelayMs: Long = DEFAULT_ONLINE_RETRY_INITIAL_DELAY_MS,
    onlineRetryMaxDelayMs: Long = DEFAULT_ONLINE_RETRY_MAX_DELAY_MS,
    probeRetryInitialDelayMs: Long = DEFAULT_PROBE_RETRY_INITIAL_DELAY_MS,
    probeRetryMaxDelayMs: Long = DEFAULT_PROBE_RETRY_MAX_DELAY_MS,
): Flow<SyncedData<R>> = observeSignalsWithSyncStatus(
    observeSignals = {
        observeSnapshots().map { snapshot ->
            val domainData = mapData(snapshot.data)
            SnapshotSignal.Value(
                data = domainData,
                hasData = hasData(domainData),
                isFromCache = snapshot.isFromCache,
                hasPendingWrites = snapshot.hasPendingWrites
            )
        }
    },
    networkMonitor = networkMonitor,
    syncStateCombiner = syncStateCombiner,
    mapError = mapError,
    probeServerOnReconnect = probeServerOnReconnect,
    manualRefreshSuccess = manualRefreshSuccess,
    onlineRetryInitialDelayMs = onlineRetryInitialDelayMs,
    onlineRetryMaxDelayMs = onlineRetryMaxDelayMs,
    probeRetryInitialDelayMs = probeRetryInitialDelayMs,
    probeRetryMaxDelayMs = probeRetryMaxDelayMs
)

internal fun computeExponentialBackoffMs(
    attempt: Int,
    initialDelayMs: Long,
    maxDelayMs: Long
): Long {
    if (initialDelayMs <= 0L) return 0L
    var delay = initialDelayMs
    repeat(attempt.coerceAtLeast(0)) {
        if (delay >= maxDelayMs) return maxDelayMs
        delay = if (delay > maxDelayMs / 2) maxDelayMs else delay * 2
    }
    return delay.coerceAtMost(maxDelayMs)
}

private const val DEFAULT_ONLINE_RETRY_INITIAL_DELAY_MS = 2_000L
private const val DEFAULT_ONLINE_RETRY_MAX_DELAY_MS = 30_000L
private const val DEFAULT_PROBE_RETRY_INITIAL_DELAY_MS = 2_000L
private const val DEFAULT_PROBE_RETRY_MAX_DELAY_MS = 15_000L
