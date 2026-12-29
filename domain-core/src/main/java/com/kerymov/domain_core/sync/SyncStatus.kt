package com.kerymov.domain_core.sync

import com.kerymov.domain_core.exceptions.AppException

sealed interface SyncStatus {
    /** Cold start before any snapshot (cache or server) has arrived. */
    data object InitialLoading : SyncStatus

    /**
     * Online and awaiting server confirmation (cold-start cache snapshot,
     * reconnecting after offline, pending local writes flushing, or manual refresh).
     */
    data object Syncing : SyncStatus

    /** Fresh server-confirmed snapshot (isFromCache == false, no active error). */
    data object Synced : SyncStatus

    /**
     * Debounced offline or timed-out cache-only state.
     * [hasCachedData] distinguishes an empty offline cache from cached content.
     */
    data class Offline(val hasCachedData: Boolean) : SyncStatus

    /**
     * Listener or server error while preserving whether cached content can still be rendered.
     */
    data class Error(
        val exception: AppException,
        val hasCachedData: Boolean
    ) : SyncStatus
}

data class SyncState(
    val status: SyncStatus = SyncStatus.InitialLoading,
    val hasPendingWrites: Boolean = false
)

data class SyncedData<out T>(
    val data: T?,
    val syncState: SyncState,
    val isFromCache: Boolean
) {
    /**
     * True only when the current data has been confirmed by the server
     * (never true for an empty offline cache).
     */
    val isConfirmedFromServer: Boolean
        get() = !isFromCache && syncState.status is SyncStatus.Synced
}

/**
 * Low-level snapshot input fed into [SyncStateCombiner] by a data-layer streaming source.
 */
sealed interface SnapshotSignal<out T> {
    data class Value<out T>(
        val data: T,
        val hasData: Boolean,
        val isFromCache: Boolean,
        val hasPendingWrites: Boolean,
    ) : SnapshotSignal<T>

    data class Failure(val exception: AppException) : SnapshotSignal<Nothing>
}
