package com.kerymov.data_room.models

import com.google.firebase.Timestamp
import com.google.firebase.firestore.Exclude
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.PropertyName
import com.google.firebase.firestore.ServerTimestamp
import com.kerymov.domain_common_speedcubing.models.Event
import com.kerymov.domain_common_speedcubing.models.Penalty

@IgnoreExtraProperties
data class ConnectedUserFirestoreDto(
    val uid: String = "",
    val username: String = "",
    val joinedAt: Timestamp? = null,
    val lastHeartbeatAt: Timestamp? = null
)

@IgnoreExtraProperties
data class LiveRoomSettingsFirestoreDto(
    val event: String = Event.THREE_BY_THREE.name,
    @get:PropertyName("isOpen")
    @set:PropertyName("isOpen")
    var isOpen: Boolean = true,
    val enableSolveTimeLimit: Boolean = false,
    val usersLimit: Int = 100
)

@IgnoreExtraProperties
data class LiveRoomFirestoreDto(
    @get:Exclude val id: String = "",
    val name: String = "",
    val administratorUid: String = "",
    val administratorName: String? = null,
    val connectedUsers: Map<String, ConnectedUserFirestoreDto> = emptyMap(),
    val connectedUserNames: List<String> = emptyList(),
    val connectedUsersCount: Int = 0,
    val participantNames: Map<String, String> = emptyMap(),
    val kickedAt: Map<String, Timestamp> = emptyMap(),
    val currentSolveNumber: Int = 0,
    val settings: LiveRoomSettingsFirestoreDto = LiveRoomSettingsFirestoreDto(),
    val normalizedNameHash: String = ""
)

@IgnoreExtraProperties
data class SolveResultFirestoreDto(
    val userUid: String = "",
    val userName: String = "",
    val timeInMilliseconds: Long = 0L,
    val penalty: String = Penalty.NO_PENALTY.name,
    @ServerTimestamp val submittedAt: Timestamp? = null
)

@IgnoreExtraProperties
data class SolveFirestoreDto(
    val solveNumber: Int = 0,
    val scramble: String = "",
    val requiredAckUids: List<String> = emptyList(),
    val acknowledgedBy: Map<String, Boolean> = emptyMap(),
    val results: Map<String, SolveResultFirestoreDto> = emptyMap(),
    @ServerTimestamp val createdAt: Timestamp? = null
)

@IgnoreExtraProperties
data class UserSessionFirestoreDto(
    val uid: String = "",
    val activeRoomId: String? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
