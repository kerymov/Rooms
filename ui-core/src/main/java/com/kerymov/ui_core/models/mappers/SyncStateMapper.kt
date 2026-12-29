package com.kerymov.ui_core.models.mappers

import com.kerymov.domain_core.exceptions.CommonException
import com.kerymov.domain_core.sync.SyncState
import com.kerymov.domain_core.sync.SyncStatus
import com.kerymov.ui_core.models.SyncStatusUi

fun SyncState.toUiModel(): SyncStatusUi {
    return when (val currentStatus = status) {
        SyncStatus.InitialLoading -> SyncStatusUi.Hidden
        SyncStatus.Synced -> if (hasPendingWrites) SyncStatusUi.Updating else SyncStatusUi.Hidden
        SyncStatus.Syncing -> SyncStatusUi.Updating
        is SyncStatus.Offline -> SyncStatusUi.WaitingForNetwork
        is SyncStatus.Error -> {
            if (currentStatus.exception is CommonException.ConnectionException) {
                SyncStatusUi.WaitingForNetwork
            } else {
                SyncStatusUi.Hidden
            }
        }
    }
}
