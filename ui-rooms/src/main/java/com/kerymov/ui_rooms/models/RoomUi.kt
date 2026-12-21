package com.kerymov.ui_rooms.models

import com.kerymov.ui_common_speedcubing.models.EventUi

data class RoomUi(
    val id: String,
    val name: String,
    val event: EventUi,
    val administratorUid: String,
    val administratorName: String?,
    val connectedUsersCount: Int,
    val maxUsersCount: Int,
    val isOpen: Boolean
)
