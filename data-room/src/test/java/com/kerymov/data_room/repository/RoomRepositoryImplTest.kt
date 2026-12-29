package com.kerymov.data_room.repository

import app.cash.turbine.test
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestoreException
import com.kerymov.data_room.dataSources.NotRoomAdminDataException
import com.kerymov.data_room.dataSources.RemoteRoomDataSource
import com.kerymov.data_room.dataSources.UserNotInRoomDataException
import com.kerymov.data_room.models.ConnectedUserFirestoreDto
import com.kerymov.data_room.models.LiveRoomFirestoreDto
import com.kerymov.data_room.models.LiveRoomSettingsFirestoreDto
import com.kerymov.data_room.models.SolveFirestoreDto
import com.kerymov.data_room.models.UserSessionFirestoreDto
import com.kerymov.domain_common_speedcubing.models.Event
import com.kerymov.domain_common_speedcubing.utils.ScrambleGenerator
import com.kerymov.domain_core.user.UserProvider
import com.kerymov.domain_core.utils.BaseResult
import com.kerymov.domain_room.exceptions.RoomException
import com.kerymov.domain_room.models.RoomDisconnectReason
import com.kerymov.domain_room.models.RoomSessionEvent
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Date

@OptIn(ExperimentalCoroutinesApi::class)
class RoomRepositoryImplTest {

    private lateinit var remoteDataSource: RemoteRoomDataSource
    private lateinit var scrambleGenerator: ScrambleGenerator
    private lateinit var userProvider: UserProvider
    private lateinit var repository: RoomRepositoryImpl

    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        remoteDataSource = mockk(relaxed = true)
        scrambleGenerator = mockk(relaxed = true)
        userProvider = mockk()

        every { userProvider.userUid } returns flowOf("uid-1")
        every { userProvider.username } returns flowOf("Alice")

        repository = RoomRepositoryImpl(
            remoteDataSource = remoteDataSource,
            scrambleGenerator = scrambleGenerator,
            userProvider = userProvider,
            ioDispatcher = testDispatcher
        )
    }

    @Test
    fun `joinRoom delegates atomically to remoteDataSource without separate leave calls`() = runTest {
        coEvery { remoteDataSource.joinRoom("room-new", "uid-1", "Alice", any()) } returns Unit

        val result = repository.joinRoom("room-new")

        assertTrue(result is BaseResult.Success)
        coVerify(exactly = 0) { remoteDataSource.getActiveRoomId(any()) }
        coVerify(exactly = 0) { remoteDataSource.leaveRoom(any(), any(), any()) }
        coVerify(exactly = 1) { remoteDataSource.joinRoom("room-new", "uid-1", "Alice", any()) }
    }

    @Test
    fun `publishNextRound consumes prewarmed scramble without regenerating`() = runTest {
        coEvery { scrambleGenerator.generateScrambleText(Event.FOUR_BY_FOUR) } returns "Rw U2 Fw'"
        coEvery {
            remoteDataSource.publishNextRound("room-1", "uid-1", 0, "Rw U2 Fw'", any())
        } returns Unit

        repository.prewarmNextScramble(Event.FOUR_BY_FOUR)
        val result = repository.publishNextRound("room-1", 0, Event.FOUR_BY_FOUR)

        assertTrue(result is BaseResult.Success)
        coVerify(exactly = 1) { scrambleGenerator.generateScrambleText(Event.FOUR_BY_FOUR) }
        coVerify(exactly = 1) {
            remoteDataSource.publishNextRound("room-1", "uid-1", 0, "Rw U2 Fw'", any())
        }
    }

    @Test
    fun `removeUser maps NotRoomAdminDataException to NotRoomAdminException`() = runTest {
        coEvery {
            remoteDataSource.removeUser("room-1", "uid-1", "uid-2")
        } throws NotRoomAdminDataException()

        val result = repository.removeUser("room-1", "uid-2")

        assertTrue(result is BaseResult.Error)
        assertEquals(RoomException.NotRoomAdminException, (result as BaseResult.Error).exception)
    }

    @Test
    fun `removeUser maps UserNotInRoomDataException to UserNotInRoomException`() = runTest {
        coEvery {
            remoteDataSource.removeUser("room-1", "uid-1", "uid-2")
        } throws UserNotInRoomDataException()

        val result = repository.removeUser("room-1", "uid-2")

        assertTrue(result is BaseResult.Error)
        assertEquals(RoomException.UserNotInRoomException, (result as BaseResult.Error).exception)
    }

    @Test
    fun `observeRoomSession emits Active with rendered SVG and Disconnected when kicked`() = runTest {
        val now = Timestamp(Date())
        val roomFlow = MutableStateFlow<LiveRoomFirestoreDto?>(
            LiveRoomFirestoreDto(
                id = "room-1",
                name = "Test",
                administratorUid = "uid-admin",
                connectedUsers = mapOf(
                    "uid-admin" to ConnectedUserFirestoreDto("uid-admin", "Admin", now, now),
                    "uid-1" to ConnectedUserFirestoreDto("uid-1", "Alice", now, now)
                ),
                currentSolveNumber = 1,
                settings = LiveRoomSettingsFirestoreDto(event = Event.THREE_BY_THREE.name)
            )
        )
        val solveFlow = MutableStateFlow<SolveFirestoreDto?>(
            SolveFirestoreDto(
                solveNumber = 1,
                scramble = "R U R' U'",
                requiredAckUids = listOf("uid-admin", "uid-1"),
                acknowledgedBy = mapOf("uid-admin" to true, "uid-1" to true)
            )
        )
        val sessionFlow = MutableStateFlow<UserSessionFirestoreDto?>(
            UserSessionFirestoreDto(uid = "uid-1", activeRoomId = "room-1")
        )

        every { remoteDataSource.observeRoom("room-1") } returns roomFlow
        every { remoteDataSource.observeCurrentSolve("room-1", 1) } returns solveFlow
        every { remoteDataSource.observeUserSession("uid-1") } returns sessionFlow
        coEvery { scrambleGenerator.renderScrambleSvg(Event.THREE_BY_THREE, "R U R' U'") } returns "<svg>3x3</svg>"

        repository.observeRoomSession("room-1").test {
            val first = awaitItem() as BaseResult.Success
            val active = first.data as RoomSessionEvent.Active
            assertEquals("<svg>3x3</svg>", active.session.currentSolve?.scramble?.imageSvg)
            assertTrue(active.session.isCurrentRoundReady)

            // Admin kicks uid-1
            roomFlow.value = roomFlow.value!!.copy(
                connectedUsers = mapOf("uid-admin" to ConnectedUserFirestoreDto("uid-admin", "Admin", now, now)),
                kickedAt = mapOf("uid-1" to now)
            )

            val second = awaitItem() as BaseResult.Success
            val disconnected = second.data as RoomSessionEvent.Disconnected
            assertEquals(RoomDisconnectReason.KICKED_BY_ADMIN, disconnected.reason)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `observeRoomSession emits CONNECTED_ELSEWHERE when user joins another room`() = runTest {
        val now = Timestamp(Date())
        every { remoteDataSource.observeRoom("room-1") } returns flowOf(
            LiveRoomFirestoreDto(
                id = "room-1",
                administratorUid = "uid-1",
                connectedUsers = mapOf("uid-1" to ConnectedUserFirestoreDto("uid-1", "Alice", now, now)),
                currentSolveNumber = 0
            )
        )
        every { remoteDataSource.observeUserSession("uid-1") } returns flowOf(
            UserSessionFirestoreDto(uid = "uid-1", activeRoomId = "room-2")
        )

        repository.observeRoomSession("room-1").test {
            val event = (awaitItem() as BaseResult.Success).data
            assertEquals(RoomSessionEvent.Disconnected(RoomDisconnectReason.CONNECTED_ELSEWHERE), event)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `fetchSolvesHistory passes pagination cursor and limit`() = runTest {
        coEvery { remoteDataSource.fetchSolvesHistory("room-1", 50, 25) } returns listOf(
            SolveFirestoreDto(solveNumber = 48, scramble = "R U"),
            SolveFirestoreDto(solveNumber = 49, scramble = "F D")
        )

        val result = repository.fetchSolvesHistory("room-1", beforeSolveNumber = 50, limit = 25)

        assertTrue(result is BaseResult.Success)
        assertEquals(listOf(48, 49), (result as BaseResult.Success).data.map { it.solveNumber })
    }

    @Test
    fun `observeRoomSession emits CONNECTED_ELSEWHERE when room removal snapshot arrives before userSession snapshot`() = runTest {
        val now = Timestamp(Date())
        val roomFlow = MutableStateFlow<LiveRoomFirestoreDto?>(
            LiveRoomFirestoreDto(
                id = "room-1",
                name = "Room 1",
                administratorUid = "uid-admin",
                connectedUsers = mapOf(
                    "uid-admin" to ConnectedUserFirestoreDto("uid-admin", "Admin", now, now),
                    "uid-1" to ConnectedUserFirestoreDto("uid-1", "Alice", now, now)
                ),
                currentSolveNumber = 0
            )
        )
        val sessionFlow = MutableStateFlow<UserSessionFirestoreDto?>(
            UserSessionFirestoreDto(uid = "uid-1", activeRoomId = "room-1")
        )

        every { remoteDataSource.observeRoom("room-1") } returns roomFlow
        every { remoteDataSource.observeUserSession("uid-1") } returns sessionFlow
        coEvery { remoteDataSource.getActiveRoomId("uid-1") } returns "room-2"

        repository.observeRoomSession("room-1").test {
            val first = (awaitItem() as BaseResult.Success).data
            assertTrue(first is RoomSessionEvent.Active)

            // Atomic joinRoom("room-2") removed uid-1 from room-1, and room-1 listener fired
            // before userSessions/uid-1 listener updated from "room-1" to "room-2".
            roomFlow.value = roomFlow.value!!.copy(
                connectedUsers = mapOf("uid-admin" to ConnectedUserFirestoreDto("uid-admin", "Admin", now, now))
            )

            val second = (awaitItem() as BaseResult.Success).data
            assertEquals(RoomSessionEvent.Disconnected(RoomDisconnectReason.CONNECTED_ELSEWHERE), second)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `observeRoomSession emits SESSION_EXPIRED when connected user is pruned without being kicked`() = runTest {
        val now = Timestamp(Date())
        val roomFlow = MutableStateFlow<LiveRoomFirestoreDto?>(
            LiveRoomFirestoreDto(
                id = "room-1",
                name = "Test",
                administratorUid = "uid-admin",
                connectedUsers = mapOf(
                    "uid-admin" to ConnectedUserFirestoreDto("uid-admin", "Admin", now, now),
                    "uid-1" to ConnectedUserFirestoreDto("uid-1", "Alice", now, now)
                ),
                currentSolveNumber = 0
            )
        )
        val sessionFlow = MutableStateFlow<UserSessionFirestoreDto?>(
            UserSessionFirestoreDto(uid = "uid-1", activeRoomId = "room-1")
        )

        every { remoteDataSource.observeRoom("room-1") } returns roomFlow
        every { remoteDataSource.observeUserSession("uid-1") } returns sessionFlow
        coEvery { remoteDataSource.getActiveRoomId("uid-1") } returns "room-1"

        repository.observeRoomSession("room-1").test {
            val first = (awaitItem() as BaseResult.Success).data
            assertTrue(first is RoomSessionEvent.Active)

            // User pruned (removed from connectedUsers, NOT present in kickedAt)
            roomFlow.value = roomFlow.value!!.copy(
                connectedUsers = mapOf("uid-admin" to ConnectedUserFirestoreDto("uid-admin", "Admin", now, now))
            )

            val second = (awaitItem() as BaseResult.Success).data
            assertEquals(RoomSessionEvent.Disconnected(RoomDisconnectReason.SESSION_EXPIRED), second)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `sendHeartbeat maps UserNotInRoomDataException to UserNotInRoomException`() = runTest {
        coEvery { remoteDataSource.sendHeartbeat("room-1", "uid-1") } throws UserNotInRoomDataException()

        val result = repository.sendHeartbeat("room-1")

        assertTrue(result is BaseResult.Error)
        assertEquals(RoomException.UserNotInRoomException, (result as BaseResult.Error).exception)
    }

    @Test
    fun `disconnectActiveRoomIfAny is a no-op with zero remote calls when no room was joined in this process`() = runTest {
        val result = repository.disconnectActiveRoomIfAny()

        assertTrue(result is BaseResult.Success)
        coVerify(exactly = 0) { remoteDataSource.getActiveRoomId(any()) }
        coVerify(exactly = 0) { remoteDataSource.leaveRoom(any(), any(), any()) }
    }

    @Test
    fun `mapException maps Firestore PERMISSION_DENIED to PermissionDeniedException while keeping NotRoomAdminDataException separate`() = runTest {
        val permissionDeniedException = mockk<FirebaseFirestoreException>()
        every { permissionDeniedException.code } returns FirebaseFirestoreException.Code.PERMISSION_DENIED
        coEvery { remoteDataSource.joinRoom("room-1", "uid-1", "Alice", any()) } throws permissionDeniedException
        coEvery { remoteDataSource.removeUser("room-1", "uid-1", "uid-2") } throws NotRoomAdminDataException()

        val joinResult = repository.joinRoom("room-1")
        val removeResult = repository.removeUser("room-1", "uid-2")

        assertTrue(joinResult is BaseResult.Error)
        assertEquals(RoomException.PermissionDeniedException, (joinResult as BaseResult.Error).exception)
        assertTrue(removeResult is BaseResult.Error)
        assertEquals(RoomException.NotRoomAdminException, (removeResult as BaseResult.Error).exception)
    }

    @Test
    fun `observeRoomSession completes flow cleanly immediately after emitting Disconnected`() = runTest {
        val now = Timestamp(Date())
        val roomFlow = MutableStateFlow<LiveRoomFirestoreDto?>(
            LiveRoomFirestoreDto(
                id = "room-1",
                name = "Test",
                administratorUid = "uid-1",
                connectedUsers = mapOf("uid-1" to ConnectedUserFirestoreDto("uid-1", "Alice", now, now)),
                currentSolveNumber = 0
            )
        )
        val sessionFlow = MutableStateFlow<UserSessionFirestoreDto?>(
            UserSessionFirestoreDto(uid = "uid-1", activeRoomId = "room-1")
        )

        every { remoteDataSource.observeRoom("room-1") } returns roomFlow
        every { remoteDataSource.observeUserSession("uid-1") } returns sessionFlow

        repository.observeRoomSession("room-1").test {
            val active = (awaitItem() as BaseResult.Success).data
            assertTrue(active is RoomSessionEvent.Active)

            // Room deleted -> emits Disconnected and closes/completes channelFlow cleanly
            roomFlow.value = null

            val disconnected = (awaitItem() as BaseResult.Success).data
            assertEquals(RoomSessionEvent.Disconnected(RoomDisconnectReason.ROOM_DELETED), disconnected)
            awaitComplete()
        }
    }

    @Test
    fun `observeRoomSession skips transient mismatched solve emission on round advance`() = runTest {
        val now = Timestamp(Date())
        val roomFlow = MutableStateFlow<LiveRoomFirestoreDto?>(
            LiveRoomFirestoreDto(
                id = "room-1",
                name = "Test",
                administratorUid = "uid-1",
                connectedUsers = mapOf("uid-1" to ConnectedUserFirestoreDto("uid-1", "Alice", now, now)),
                currentSolveNumber = 1,
                settings = LiveRoomSettingsFirestoreDto(event = Event.THREE_BY_THREE.name)
            )
        )
        val solve1Flow = MutableStateFlow<SolveFirestoreDto?>(
            SolveFirestoreDto(solveNumber = 1, scramble = "R U")
        )
        val solve2Flow = MutableStateFlow<SolveFirestoreDto?>(null)
        val sessionFlow = MutableStateFlow<UserSessionFirestoreDto?>(
            UserSessionFirestoreDto(uid = "uid-1", activeRoomId = "room-1")
        )

        every { remoteDataSource.observeRoom("room-1") } returns roomFlow
        every { remoteDataSource.observeCurrentSolve("room-1", 1) } returns solve1Flow
        every { remoteDataSource.observeCurrentSolve("room-1", 2) } returns solve2Flow
        every { remoteDataSource.observeUserSession("uid-1") } returns sessionFlow
        coEvery { scrambleGenerator.renderScrambleSvg(any(), any()) } returns "<svg/>"

        repository.observeRoomSession("room-1").test {
            val first = ((awaitItem() as BaseResult.Success).data as RoomSessionEvent.Active).session
            assertEquals(1, first.currentSolve?.solveNumber)

            // Emit solve 2 right before advancing room so combine sees stale solve1 transiently if not skipped
            solve2Flow.value = SolveFirestoreDto(solveNumber = 2, scramble = "F D")
            roomFlow.value = roomFlow.value!!.copy(currentSolveNumber = 2)

            val next = ((awaitItem() as BaseResult.Success).data as RoomSessionEvent.Active).session
            assertEquals(2, next.currentSolve?.solveNumber)
            cancelAndIgnoreRemainingEvents()
        }
    }
}
