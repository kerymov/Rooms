package com.kerymov.ui_room.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kerymov.ui_core.components.CustomAlertDialog
import com.kerymov.ui_core.components.CustomAlertDialogDefaults
import com.kerymov.ui_core.components.Divider
import com.kerymov.ui_room.models.RoomParticipantUi

private sealed interface AdminConfirmationAction {
    data class TransferAdmin(val participant: RoomParticipantUi) : AdminConfirmationAction
    data class RemoveUser(val participant: RoomParticipantUi) : AdminConfirmationAction
    data object DeleteRoom : AdminConfirmationAction
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoomManagementBottomSheet(
    sheetState: SheetState,
    roomName: String,
    usersLimit: Int,
    participants: List<RoomParticipantUi>,
    currentUserUid: String,
    isForcingNewRound: Boolean,
    isDeletingRoom: Boolean,
    onForceNewRound: () -> Unit,
    onTransferAdminRights: (targetUid: String) -> Unit,
    onRemoveUser: (targetUid: String) -> Unit,
    onDeleteRoom: () -> Unit,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var pendingAction by remember { mutableStateOf<AdminConfirmationAction?>(null) }

    pendingAction?.let { action ->
        when (action) {
            is AdminConfirmationAction.TransferAdmin -> {
                CustomAlertDialog(
                    title = "Transfer admin rights",
                    message = "Make ${action.participant.username} the administrator of this room?",
                    onDismiss = { pendingAction = null },
                    onConfirm = {
                        pendingAction = null
                        onTransferAdminRights(action.participant.uid)
                    },
                    dismissButtonText = "Cancel",
                    confirmButtonText = "Transfer"
                )
            }

            is AdminConfirmationAction.RemoveUser -> {
                CustomAlertDialog(
                    title = "Remove participant",
                    message = "Remove ${action.participant.username} from the room?",
                    onDismiss = { pendingAction = null },
                    onConfirm = {
                        pendingAction = null
                        onRemoveUser(action.participant.uid)
                    },
                    dismissButtonText = "Cancel",
                    confirmButtonText = "Remove",
                    colors = CustomAlertDialogDefaults.alertColors(
                        confirmButtonColor = MaterialTheme.colorScheme.error
                    )
                )
            }

            AdminConfirmationAction.DeleteRoom -> {
                CustomAlertDialog(
                    title = "Delete room",
                    message = "Delete \"$roomName\"? All connected participants will be disconnected and this action cannot be undone.",
                    onDismiss = { pendingAction = null },
                    onConfirm = {
                        pendingAction = null
                        onDeleteRoom()
                    },
                    dismissButtonText = "Cancel",
                    confirmButtonText = "Delete",
                    colors = CustomAlertDialogDefaults.alertColors(
                        confirmButtonColor = MaterialTheme.colorScheme.error
                    )
                )
            }
        }
    }

    ModalBottomSheet(
        sheetState = sheetState,
        onDismissRequest = { if (!isDeletingRoom) onDismissRequest() },
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = !isDeletingRoom),
        dragHandle = { BottomSheetDefaults.DragHandle(color = MaterialTheme.colorScheme.primary) },
        containerColor = MaterialTheme.colorScheme.background,
        modifier = modifier.statusBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Text(
                text = "Room Management",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground
            )

            Text(
                text = "$roomName • ${participants.size} / $usersLimit connected",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )

            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = onForceNewRound,
                enabled = !isForcingNewRound && !isDeletingRoom,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                if (isForcingNewRound) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = "Generating new scramble...")
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = "Force new round")
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Divider(
                orientation = Orientation.Horizontal,
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                text = "Participants",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(vertical = 12.dp)
            )

            LazyColumn(
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
            ) {
                items(
                    items = participants,
                    key = { it.uid }
                ) { participant ->
                    ParticipantManagementRow(
                        participant = participant,
                        isSelf = participant.uid == currentUserUid,
                        actionsEnabled = !isDeletingRoom,
                        onTransferAdminClick = {
                            pendingAction = AdminConfirmationAction.TransferAdmin(participant)
                        },
                        onRemoveUserClick = {
                            pendingAction = AdminConfirmationAction.RemoveUser(participant)
                        }
                    )
                }
            }

            Divider(
                orientation = Orientation.Horizontal,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = { pendingAction = AdminConfirmationAction.DeleteRoom },
                enabled = !isDeletingRoom,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                    disabledContainerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.6f),
                    disabledContentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                if (isDeletingRoom) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.onError,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = "Deleting room...")
                } else {
                    Icon(
                        imageVector = Icons.Rounded.DeleteForever,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = "Delete room")
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ParticipantManagementRow(
    participant: RoomParticipantUi,
    isSelf: Boolean,
    actionsEnabled: Boolean,
    onTransferAdminClick: () -> Unit,
    onRemoveUserClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = if (isSelf) "${participant.username} (You)" else participant.username,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )

            if (participant.isAdmin) {
                Surface(
                    shape = RoundedCornerShape(100),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = "Admin",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
        }

        if (!isSelf) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(
                    onClick = onTransferAdminClick,
                    enabled = actionsEnabled
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AdminPanelSettings,
                        contentDescription = "Transfer admin rights",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(
                    onClick = onRemoveUserClick,
                    enabled = actionsEnabled
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PersonRemove,
                        contentDescription = "Remove participant",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}
