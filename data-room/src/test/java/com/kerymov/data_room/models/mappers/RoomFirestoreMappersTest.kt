package com.kerymov.data_room.models.mappers

import com.google.firebase.Timestamp
import com.kerymov.data_room.models.ConnectedUserFirestoreDto
import com.kerymov.data_room.models.LiveRoomFirestoreDto
import com.kerymov.data_room.models.LiveRoomSettingsFirestoreDto
import com.kerymov.data_room.models.SolveFirestoreDto
import com.kerymov.data_room.models.SolveResultFirestoreDto
import com.kerymov.domain_common_speedcubing.models.Event
import com.kerymov.domain_common_speedcubing.models.Penalty
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class RoomFirestoreMappersTest {

    private val nowMillis = 1_700_000_100_000L

    @Test
    fun `filters out users with heartbeat older than 150s and flags hasStaleUsers`() {
        val activeUser = ConnectedUserFirestoreDto(
            uid = "u1",
            username = "Alice",
            joinedAt = Timestamp(Date(nowMillis - 60_000L)),
            lastHeartbeatAt = Timestamp(Date(nowMillis - 10_000L))
        )
        val stillActiveUser = ConnectedUserFirestoreDto(
            uid = "u3",
            username = "Charlie",
            joinedAt = Timestamp(Date(nowMillis - 130_000L)),
            lastHeartbeatAt = Timestamp(Date(nowMillis - 120_000L))
        )
        val staleUser = ConnectedUserFirestoreDto(
            uid = "u2",
            username = "GhostBob",
            joinedAt = Timestamp(Date(nowMillis - 200_000L)),
            lastHeartbeatAt = Timestamp(Date(nowMillis - 155_000L))
        )
        val room = LiveRoomFirestoreDto(
            id = "room-1",
            name = "Test Room",
            administratorUid = "u1",
            administratorName = "Alice",
            connectedUsers = mapOf("u1" to activeUser, "u2" to staleUser, "u3" to stillActiveUser),
            currentSolveNumber = 1,
            settings = LiveRoomSettingsFirestoreDto(event = Event.THREE_BY_THREE.name, usersLimit = 10)
        )

        val session = room.toDomainRoomSession(
            currentSolveDto = null,
            currentSolveSvg = null,
            currentUserUid = "u1",
            nowMillis = nowMillis
        )

        assertEquals(listOf("u3", "u1"), session.connectedUsers.map { it.uid })
        assertTrue(session.hasStaleUsers)
        assertFalse(session.isAdminStaleOrAbsent)
    }

    @Test
    fun `detects isAdminStaleOrAbsent when admin heartbeat exceeds threshold`() {
        val staleAdmin = ConnectedUserFirestoreDto(
            uid = "admin",
            username = "Admin",
            lastHeartbeatAt = Timestamp(Date(nowMillis - 160_000L))
        )
        val activeUser = ConnectedUserFirestoreDto(
            uid = "u2",
            username = "Bob",
            lastHeartbeatAt = Timestamp(Date(nowMillis - 5_000L))
        )
        val room = LiveRoomFirestoreDto(
            id = "room-1",
            administratorUid = "admin",
            connectedUsers = mapOf("admin" to staleAdmin, "u2" to activeUser)
        )

        val session = room.toDomainRoomSession(
            currentSolveDto = null,
            currentSolveSvg = null,
            currentUserUid = "u2",
            nowMillis = nowMillis
        )

        assertTrue(session.isAdminStaleOrAbsent)
        assertTrue(session.hasStaleUsers)
        assertEquals(listOf("u2"), session.connectedUsers.map { it.uid })
    }

    @Test
    fun `round readiness waits for required acks, unlocks on disconnect, and does not relock on mid-round join`() {
        val u1 = ConnectedUserFirestoreDto("u1", "Alice", lastHeartbeatAt = Timestamp(Date(nowMillis - 5_000L)))
        val u2 = ConnectedUserFirestoreDto("u2", "Bob", lastHeartbeatAt = Timestamp(Date(nowMillis - 5_000L)))
        val u3 = ConnectedUserFirestoreDto("u3", "Charlie", lastHeartbeatAt = Timestamp(Date(nowMillis - 1_000L)))

        val roomWithTwo = LiveRoomFirestoreDto(
            id = "room-1",
            administratorUid = "u1",
            connectedUsers = mapOf("u1" to u1, "u2" to u2),
            currentSolveNumber = 1
        )
        val solveWaitingForU2 = SolveFirestoreDto(
            solveNumber = 1,
            scramble = "R U R' U'",
            requiredAckUids = listOf("u1", "u2"),
            acknowledgedBy = mapOf("u1" to true)
        )

        // Waiting for u2 to acknowledge
        val waitingSession = roomWithTwo.toDomainRoomSession(solveWaitingForU2, "<svg/>", "u1", nowMillis)
        assertFalse(waitingSession.isCurrentRoundReady)
        assertEquals(1, waitingSession.acknowledgedUsersCount)
        assertEquals(2, waitingSession.requiredAckUsersCount)

        // u2 disconnects before acking -> immediately unlocks for u1
        val roomAfterU2Left = roomWithTwo.copy(connectedUsers = mapOf("u1" to u1))
        val unlockedOnLeave = roomAfterU2Left.toDomainRoomSession(solveWaitingForU2, "<svg/>", "u1", nowMillis)
        assertTrue(unlockedOnLeave.isCurrentRoundReady)

        // Both u1 & u2 acked, then u3 joins mid-round -> does NOT relock and u3 is not required to ack
        val solveBothAcked = solveWaitingForU2.copy(acknowledgedBy = mapOf("u1" to true, "u2" to true))
        val roomWithU3Joined = roomWithTwo.copy(connectedUsers = mapOf("u1" to u1, "u2" to u2, "u3" to u3))
        val midRoundJoinSession = roomWithU3Joined.toDomainRoomSession(solveBothAcked, "<svg/>", "u1", nowMillis)
        assertTrue(midRoundJoinSession.isCurrentRoundReady)
        assertTrue(midRoundJoinSession.isCurrentUserRequiredToAck)

        val u3MidRoundSession = roomWithU3Joined.toDomainRoomSession(solveBothAcked, "<svg/>", "u3", nowMillis)
        assertTrue(u3MidRoundSession.isCurrentRoundReady)
        assertFalse(u3MidRoundSession.isCurrentUserRequiredToAck)
    }

    @Test
    fun `areAllConnectedUsersFinishedCurrentSolve is true only when every active user submitted`() {
        val u1 = ConnectedUserFirestoreDto("u1", "Alice", lastHeartbeatAt = Timestamp(Date(nowMillis - 5_000L)))
        val u2 = ConnectedUserFirestoreDto("u2", "Bob", lastHeartbeatAt = Timestamp(Date(nowMillis - 5_000L)))
        val room = LiveRoomFirestoreDto(
            id = "room-1",
            administratorUid = "u1",
            connectedUsers = mapOf("u1" to u1, "u2" to u2),
            currentSolveNumber = 1
        )
        val partialSolve = SolveFirestoreDto(
            solveNumber = 1,
            scramble = "R U",
            results = mapOf("u1" to SolveResultFirestoreDto("u1", "Alice", 9500L, Penalty.NO_PENALTY.name))
        )
        val fullSolve = partialSolve.copy(
            results = partialSolve.results + ("u2" to SolveResultFirestoreDto("u2", "Bob", 12300L, Penalty.PLUS_TWO.name))
        )

        assertFalse(room.toDomainRoomSession(partialSolve, "<svg/>", "u1", nowMillis).areAllConnectedUsersFinishedCurrentSolve)
        assertTrue(room.toDomainRoomSession(fullSolve, "<svg/>", "u1", nowMillis).areAllConnectedUsersFinishedCurrentSolve)
    }

    @Test
    fun `filters out partial nameless ghost entries created by malformed heartbeats`() {
        val validUser = ConnectedUserFirestoreDto(
            uid = "u1",
            username = "Alice",
            joinedAt = Timestamp(Date(nowMillis - 30_000L)),
            lastHeartbeatAt = Timestamp(Date(nowMillis - 5_000L))
        )
        // Partial map entry with only lastHeartbeatAt (empty uid & empty username)
        val ghostEntry = ConnectedUserFirestoreDto(
            uid = "",
            username = "",
            joinedAt = null,
            lastHeartbeatAt = Timestamp(Date(nowMillis - 2_000L))
        )
        val room = LiveRoomFirestoreDto(
            id = "room-1",
            name = "Test Room",
            administratorUid = "u-ghost",
            connectedUsers = mapOf("u1" to validUser, "u-ghost" to ghostEntry),
            participantNames = mapOf("u1" to "Alice", "u-ghost" to ""),
            currentSolveNumber = 1
        )

        val session = room.toDomainRoomSession(
            currentSolveDto = null,
            currentSolveSvg = null,
            currentUserUid = "u1",
            nowMillis = nowMillis
        )

        assertEquals(listOf("u1"), session.connectedUsers.map { it.uid })
        assertEquals(mapOf("u1" to "Alice"), session.allParticipantNames)
        assertTrue(session.hasStaleUsers)
        assertTrue(session.isAdminStaleOrAbsent)
    }
}
