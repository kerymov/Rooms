package com.kerymov.domain_rooms.models

import com.kerymov.domain_common_speedcubing.models.Event

data class Room(
    val id: String,
    val name: String,
    val event: Event,
    val administratorUid: String,
    val administratorName: String?,
    val connectedUsersCount: Int,
    val maxUsersCount: Int,
    val isOpen: Boolean,
    val createdAt: Long? = null
)