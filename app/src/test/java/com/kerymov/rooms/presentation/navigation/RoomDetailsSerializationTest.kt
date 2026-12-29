package com.kerymov.rooms.presentation.navigation

import com.kerymov.ui_common_speedcubing.models.EventUi
import com.kerymov.ui_common_speedcubing.models.PenaltyUi
import com.kerymov.ui_common_speedcubing.models.ResultUi
import com.kerymov.ui_common_speedcubing.models.ScrambleUi
import com.kerymov.ui_common_speedcubing.models.SolveUi
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test
import com.kerymov.ui_room.models.RoomDetailsUi as RoomScreenDetailsUi
import com.kerymov.ui_rooms.models.RoomDetailsUi as RoomsLobbyDetailsUi
import com.kerymov.ui_rooms.models.SettingsUi as RoomsLobbySettingsUi

class RoomDetailsSerializationTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `ui_rooms RoomDetailsUi encodes and decodes cleanly into ui_room RoomDetailsUi`() {
        val lobbyDetails = RoomsLobbyDetailsUi(
            id = "room-42",
            name = "Speedcubing Finals",
            administratorUid = "uid-admin",
            administratorName = "Alice",
            cachedScrambles = listOf("R U R' U'"),
            connectedUserNames = listOf("Alice", "Bob"),
            wasOnceConnectedUserNames = listOf("Alice", "Bob", "Charlie"),
            solves = listOf(
                SolveUi(
                    solveNumber = 1,
                    scramble = ScrambleUi(scramble = "R U R' U'", imageSvg = "<svg/>"),
                    results = listOf(
                        ResultUi(
                            userUid = "uid-admin",
                            userName = "Alice",
                            time = 9_450L,
                            penalty = PenaltyUi.PLUS_TWO
                        )
                    )
                )
            ),
            settings = RoomsLobbySettingsUi(
                event = EventUi.FOUR_BY_FOUR,
                isOpen = false,
                enableSolveTimeLimit = true,
                usersLimit = 12
            )
        )

        val encoded = Json.encodeToString(RoomsLobbyDetailsUi.serializer(), lobbyDetails)
        val decoded = json.decodeFromString<RoomScreenDetailsUi>(encoded)

        assertEquals(lobbyDetails.id, decoded.id)
        assertEquals(lobbyDetails.name, decoded.name)
        assertEquals(lobbyDetails.administratorUid, decoded.administratorUid)
        assertEquals(lobbyDetails.administratorName, decoded.administratorName)
        assertEquals(lobbyDetails.cachedScrambles, decoded.cachedScrambles)
        assertEquals(lobbyDetails.connectedUserNames, decoded.connectedUserNames)
        assertEquals(lobbyDetails.wasOnceConnectedUserNames, decoded.wasOnceConnectedUserNames)
        assertEquals(lobbyDetails.solves, decoded.solves)
        assertEquals(lobbyDetails.settings.event, decoded.settings.event)
        assertEquals(lobbyDetails.settings.isOpen, decoded.settings.isOpen)
        assertEquals(lobbyDetails.settings.enableSolveTimeLimit, decoded.settings.enableSolveTimeLimit)
        assertEquals(lobbyDetails.settings.usersLimit, decoded.settings.usersLimit)
    }
}
