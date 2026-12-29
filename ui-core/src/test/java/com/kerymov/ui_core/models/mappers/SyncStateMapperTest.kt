package com.kerymov.ui_core.models.mappers

import com.kerymov.domain_core.exceptions.CommonException
import com.kerymov.domain_core.sync.SyncState
import com.kerymov.domain_core.sync.SyncStatus
import com.kerymov.ui_core.models.SyncStatusUi
import org.junit.Assert.assertEquals
import org.junit.Test

class SyncStateMapperTest {

    @Test
    fun `InitialLoading maps to Hidden regardless of hasPendingWrites`() {
        assertEquals(
            SyncStatusUi.Hidden,
            SyncState(status = SyncStatus.InitialLoading, hasPendingWrites = false).toUiModel()
        )
        assertEquals(
            SyncStatusUi.Hidden,
            SyncState(status = SyncStatus.InitialLoading, hasPendingWrites = true).toUiModel()
        )
    }

    @Test
    fun `Synced maps to Hidden without pending writes and Updating with pending writes`() {
        assertEquals(
            SyncStatusUi.Hidden,
            SyncState(status = SyncStatus.Synced, hasPendingWrites = false).toUiModel()
        )
        assertEquals(
            SyncStatusUi.Updating,
            SyncState(status = SyncStatus.Synced, hasPendingWrites = true).toUiModel()
        )
    }

    @Test
    fun `Syncing maps to Updating regardless of hasPendingWrites`() {
        assertEquals(
            SyncStatusUi.Updating,
            SyncState(status = SyncStatus.Syncing, hasPendingWrites = false).toUiModel()
        )
        assertEquals(
            SyncStatusUi.Updating,
            SyncState(status = SyncStatus.Syncing, hasPendingWrites = true).toUiModel()
        )
    }

    @Test
    fun `Offline maps to WaitingForNetwork regardless of cached data or pending writes`() {
        assertEquals(
            SyncStatusUi.WaitingForNetwork,
            SyncState(status = SyncStatus.Offline(hasCachedData = false), hasPendingWrites = false).toUiModel()
        )
        assertEquals(
            SyncStatusUi.WaitingForNetwork,
            SyncState(status = SyncStatus.Offline(hasCachedData = true), hasPendingWrites = true).toUiModel()
        )
    }

    @Test
    fun `Error maps ConnectionException to WaitingForNetwork and non-connection errors to Hidden`() {
        val connectionError = SyncStatus.Error(
            exception = CommonException.ConnectionException(RuntimeException("offline")),
            hasCachedData = true
        )
        val backendError = SyncStatus.Error(
            exception = CommonException.BackendException(statusCode = 500, message = "Internal"),
            hasCachedData = false
        )
        val unknownError = SyncStatus.Error(
            exception = CommonException.UnknownException,
            hasCachedData = true
        )

        assertEquals(
            SyncStatusUi.WaitingForNetwork,
            SyncState(status = connectionError, hasPendingWrites = false).toUiModel()
        )
        assertEquals(
            SyncStatusUi.WaitingForNetwork,
            SyncState(status = connectionError, hasPendingWrites = true).toUiModel()
        )
        assertEquals(
            SyncStatusUi.Hidden,
            SyncState(status = backendError, hasPendingWrites = false).toUiModel()
        )
        assertEquals(
            SyncStatusUi.Hidden,
            SyncState(status = unknownError, hasPendingWrites = true).toUiModel()
        )
    }
}
