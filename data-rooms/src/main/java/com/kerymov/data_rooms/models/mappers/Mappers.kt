package com.kerymov.data_rooms.models.mappers

import com.kerymov.data_rooms.models.RoomFirestoreDto
import com.kerymov.data_rooms.models.RoomSettingsFirestoreDto
import com.kerymov.domain_common_speedcubing.models.Event
import com.kerymov.domain_rooms.models.Room
import com.kerymov.domain_rooms.models.RoomDetails
import com.kerymov.domain_rooms.models.RoomSettings

fun RoomFirestoreDto.toDomainRoom(): Room {
    return Room(
        id = this.id,
        name = this.name,
        event = parseEvent(this.settings.event),
        administratorUid = this.administratorUid,
        administratorName = this.administratorName,
        connectedUsersCount = this.connectedUsersCount,
        maxUsersCount = this.settings.usersLimit,
        isOpen = this.isOpen,
        createdAt = this.createdAt?.toDate()?.time
    )
}

fun RoomFirestoreDto.toDomainRoomDetails(): RoomDetails {
    return RoomDetails(
        id = this.id,
        name = this.name,
        administratorUid = this.administratorUid,
        administratorName = this.administratorName.orEmpty(),
        cachedScrambles = emptyList(),
        connectedUserNames = this.connectedUserNames,
        wasOnceConnectedUserNames = emptyList(),
        solves = emptyList(),
        settings = this.settings.toDomainModel()
    )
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
