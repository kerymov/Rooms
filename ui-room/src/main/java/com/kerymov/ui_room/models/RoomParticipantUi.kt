package com.kerymov.ui_room.models

import androidx.compose.runtime.Immutable

@Immutable
data class RoomParticipantUi(
    val uid: String,
    val username: String,
    val isAdmin: Boolean
)
