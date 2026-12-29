package com.kerymov.ui_core.models

import androidx.compose.runtime.Immutable

@Immutable
sealed interface SyncStatusUi {
    data object Hidden : SyncStatusUi
    data object WaitingForNetwork : SyncStatusUi
    data object Updating : SyncStatusUi
}
