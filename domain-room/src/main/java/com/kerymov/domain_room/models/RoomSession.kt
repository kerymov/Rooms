package com.kerymov.domain_room.models

import com.kerymov.domain_common_speedcubing.models.Event
import com.kerymov.domain_common_speedcubing.models.Solve

data class RoomParticipant(
    val uid: String,
    val username: String,
    val isAdmin: Boolean,
    val joinedAtMillis: Long = 0L,
)

enum class RoomDisconnectReason {
    KICKED_BY_ADMIN,
    ROOM_DELETED,
    CONNECTED_ELSEWHERE,
    SESSION_EXPIRED,
}

sealed interface RoomSessionEvent {
    data class Active(val session: RoomSession) : RoomSessionEvent
    data class Disconnected(val reason: RoomDisconnectReason) : RoomSessionEvent
}

data class RoomSession(
    val roomId: String,
    val roomName: String,
    val event: Event,
    val administratorUid: String,
    val administratorName: String,
    val currentSolveNumber: Int,
    val currentSolve: Solve?,
    val isCurrentRoundReady: Boolean,
    val acknowledgedUsersCount: Int,
    val requiredAckUsersCount: Int,
    val hasCurrentUserAcknowledged: Boolean,
    val isCurrentUserRequiredToAck: Boolean = true,
    val areAllConnectedUsersFinishedCurrentSolve: Boolean,
    val hasStaleUsers: Boolean,
    val isAdminStaleOrAbsent: Boolean,
    val connectedUsers: List<RoomParticipant>,
    val allParticipantNames: Map<String, String>,
    val usersLimit: Int,
)
