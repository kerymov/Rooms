package com.kerymov.data_rooms.models.mappers

import com.kerymov.data_rooms.models.ConnectedUserPresenceDto
import com.kerymov.data_rooms.models.RoomFirestoreDto
import com.kerymov.data_rooms.models.RoomSettingsFirestoreDto
import com.kerymov.domain_common_speedcubing.models.Event
import com.kerymov.domain_rooms.models.Room
import com.kerymov.domain_rooms.models.RoomDetails
import com.kerymov.domain_rooms.models.RoomSettings

private const val STALE_USER_THRESHOLD_MS = 150_000L

fun RoomFirestoreDto.toDomainRoom(nowMillis: Long = System.currentTimeMillis()): Room {
    val activeCount = if (this.connectedUsers.isNotEmpty()) {
        this.connectedUsers.entries.count { (uid, user) -> uid.isNotBlank() && user.isActive(nowMillis) }
    } else {
        this.connectedUsersCount
    }

    return Room(
        id = this.id,
        name = this.name,
        event = parseEvent(this.settings.event),
        administratorUid = this.administratorUid,
        administratorName = this.administratorName,
        connectedUsersCount = activeCount,
        maxUsersCount = this.settings.usersLimit,
        isOpen = this.isOpen,
        createdAt = this.createdAt?.toDate()?.time
    )
}

fun RoomFirestoreDto.toDomainRoomDetails(nowMillis: Long = System.currentTimeMillis()): RoomDetails {
    val activeUserNames = if (this.connectedUsers.isNotEmpty()) {
        this.connectedUsers.entries
            .filter { (uid, user) -> uid.isNotBlank() && user.isActive(nowMillis) }
            .sortedBy { it.value.joinedAt?.toDate()?.time ?: Long.MAX_VALUE }
            .map { it.value.username.trim() }
    } else {
        this.connectedUserNames.filter { it.isNotBlank() }
    }

    return RoomDetails(
        id = this.id,
        name = this.name,
        administratorUid = this.administratorUid,
        administratorName = this.administratorName.orEmpty(),
        cachedScrambles = emptyList(),
        connectedUserNames = activeUserNames,
        wasOnceConnectedUserNames = this.participantNames.values.filter { it.isNotBlank() },
        solves = emptyList(),
        settings = this.settings.toDomainModel()
    )
}

private fun ConnectedUserPresenceDto.isActive(nowMillis: Long): Boolean {
    if (this.username.isBlank()) return false
    val lastHeartbeatMillis = this.lastHeartbeatAt?.toDate()?.time ?: return true
    return (nowMillis - lastHeartbeatMillis) <= STALE_USER_THRESHOLD_MS
}

fun RoomSettings.toFirestoreDto(): RoomSettingsFirestoreDto {
    return RoomSettingsFirestoreDto(
        event = this.event.name,
        isOpen = this.isOpen,
        enableSolveTimeLimit = this.enableSolveTimeLimit,
        usersLimit = this.usersLimit
    )
}

fun RoomSettingsFirestoreDto.toDomainModel(): RoomSettings {
    return RoomSettings(
        event = parseEvent(this.event),
        isOpen = this.isOpen,
        enableSolveTimeLimit = this.enableSolveTimeLimit,
        usersLimit = this.usersLimit
    )
}

private fun parseEvent(rawEvent: String): Event {
    return Event.entries.find { it.name == rawEvent } ?: Event.THREE_BY_THREE
}
