package com.kerymov.data_rooms.models

import com.google.firebase.Timestamp
import com.google.firebase.firestore.Exclude
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.PropertyName
import com.google.firebase.firestore.ServerTimestamp
import com.kerymov.domain_common_speedcubing.models.Event

@IgnoreExtraProperties
data class ConnectedUserPresenceDto(
    val uid: String = "",
    val username: String = "",
    val joinedAt: Timestamp? = null,
    val lastHeartbeatAt: Timestamp? = null
)

@IgnoreExtraProperties
data class RoomFirestoreDto(
    @get:Exclude val id: String = "",
    val name: String = "",
    val normalizedNameHash: String = "",
    val administratorUid: String = "",
    val administratorName: String? = null,
    @get:PropertyName("isOpen")
    @set:PropertyName("isOpen")
    var isOpen: Boolean = true,
    val passwordHash: String? = null,
    val connectedUsers: Map<String, ConnectedUserPresenceDto> = emptyMap(),
    val connectedUserNames: List<String> = emptyList(),
    val connectedUsersCount: Int = 0,
    val participantNames: Map<String, String> = emptyMap(),
    val kickedAt: Map<String, Timestamp> = emptyMap(),
    val currentSolveNumber: Int = 0,
    val settings: RoomSettingsFirestoreDto = RoomSettingsFirestoreDto(),
    @ServerTimestamp val createdAt: Timestamp? = null
)

@IgnoreExtraProperties
data class RoomSettingsFirestoreDto(
    val event: String = Event.THREE_BY_THREE.name,
    @get:PropertyName("isOpen")
    @set:PropertyName("isOpen")
    var isOpen: Boolean = true,
    val enableSolveTimeLimit: Boolean = false,
    val usersLimit: Int = 100
)
