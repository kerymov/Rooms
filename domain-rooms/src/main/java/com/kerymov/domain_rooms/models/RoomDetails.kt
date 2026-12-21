package com.kerymov.domain_rooms.models

import com.kerymov.domain_common_speedcubing.models.Solve

data class RoomDetails(
    val id: String,
    val name: String,
    val administratorUid: String,
    val administratorName: String,
    val cachedScrambles: List<String> = emptyList(),
    val connectedUserNames: List<String> = emptyList(),
    val wasOnceConnectedUserNames: List<String> = emptyList(),
    val solves: List<Solve> = emptyList(),
    val settings: RoomSettings,
)