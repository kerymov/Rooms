package com.kerymov.data_rooms.models.mappers

import com.google.firebase.Timestamp
import com.kerymov.data_rooms.models.RoomFirestoreDto
import com.kerymov.data_rooms.models.RoomSettingsFirestoreDto
import com.kerymov.domain_common_speedcubing.models.Event
import com.kerymov.domain_rooms.models.RoomSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class MappersTest {

    @Test
    fun `RoomFirestoreDto maps to domain Room accurately`() {
        val createdDate = Date(1_700_000_000_000L)
        val dto = RoomFirestoreDto(
            id = "room-123",
            name = "Speed Room",
            normalizedNameHash = "abc",
            administratorUid = "uid-1",
            administratorName = "illia",
            isOpen = false,
            passwordHash = "salt:hash",
            connectedUserNames = listOf("illia", "alex"),
            connectedUsersCount = 2,
            settings = RoomSettingsFirestoreDto(
                event = Event.FOUR_BY_FOUR.name,
                isOpen = false,
                enableSolveTimeLimit = true,
                usersLimit = 10
            ),
            createdAt = Timestamp(createdDate)
        )

        val room = dto.toDomainRoom()

        assertEquals("room-123", room.id)
        assertEquals("Speed Room", room.name)
        assertEquals(Event.FOUR_BY_FOUR, room.event)
        assertEquals("uid-1", room.administratorUid)
        assertEquals("illia", room.administratorName)
        assertEquals(2, room.connectedUsersCount)
        assertEquals(10, room.maxUsersCount)
        assertFalse(room.isOpen)
        assertEquals(1_700_000_000_000L, room.createdAt)
    }

    @Test
    fun `RoomFirestoreDto with unknown event falls back to THREE_BY_THREE`() {
        val dto = RoomFirestoreDto(
            id = "room-1",
            name = "Legacy",
            settings = RoomSettingsFirestoreDto(event = "UNKNOWN_EVENT")
        )

        assertEquals(Event.THREE_BY_THREE, dto.toDomainRoom().event)
        assertEquals(Event.THREE_BY_THREE, dto.toDomainRoomDetails().settings.event)
    }

    @Test
    fun `RoomSettings round-trips through RoomSettingsFirestoreDto`() {
        val settings = RoomSettings(
            event = Event.TWO_BY_TWO,
            isOpen = true,
            enableSolveTimeLimit = true,
            usersLimit = 25
        )

        val mapped = settings.toFirestoreDto().toDomainModel()

        assertEquals(settings.event, mapped.event)
        assertTrue(mapped.isOpen)
        assertTrue(mapped.enableSolveTimeLimit)
        assertEquals(25, mapped.usersLimit)
    }
}
