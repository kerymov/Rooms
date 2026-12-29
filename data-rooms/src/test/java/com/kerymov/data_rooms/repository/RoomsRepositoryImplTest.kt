package com.kerymov.data_rooms.repository

import app.cash.turbine.test
import com.google.firebase.firestore.FirebaseFirestoreException
import com.kerymov.data_core.firestore.FirestoreSnapshot
import com.kerymov.data_rooms.dataSources.RemoteRoomsDataSource
import com.kerymov.data_rooms.dataSources.RoomAlreadyExistsFirestoreException
import com.kerymov.data_rooms.dataSources.RoomNotFoundFirestoreException
import com.kerymov.data_rooms.dataSources.UnauthorizedFirestoreException
import com.kerymov.data_rooms.models.RoomFirestoreDto
import com.kerymov.data_rooms.models.RoomSettingsFirestoreDto
import com.kerymov.data_rooms.utils.PasswordHasher
import com.kerymov.domain_common_speedcubing.models.Event
import com.kerymov.domain_core.exceptions.CommonException
import com.kerymov.domain_core.sync.NetworkMonitor
import com.kerymov.domain_core.sync.SyncStateCombiner
import com.kerymov.domain_core.sync.SyncStatus
import com.kerymov.domain_core.user.UserProvider
import com.kerymov.domain_core.utils.BaseResult
import com.kerymov.domain_rooms.exceptions.RoomsException
import com.kerymov.domain_rooms.models.RoomSettings
import io.mockk.clearAllMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RoomsRepositoryImplTest {

    private lateinit var remoteDataSource: RemoteRoomsDataSource
    private lateinit var userProvider: UserProvider
    private lateinit var passwordHasher: PasswordHasher
    private lateinit var isOnlineFlow: MutableStateFlow<Boolean>
    private lateinit var networkMonitor: NetworkMonitor
    private lateinit var repository: RoomsRepositoryImpl

    @Before
    fun setUp() {
        remoteDataSource = mockk()
        userProvider = mockk()
        passwordHasher = PasswordHasher()
        isOnlineFlow = MutableStateFlow(true)
        networkMonitor = object : NetworkMonitor {
            override val isOnline = isOnlineFlow
        }

        every { remoteDataSource.observeRooms() } returns flowOf(
            FirestoreSnapshot(
                data = emptyList(),
                isFromCache = false,
                hasPendingWrites = false
            )
        )
        every { userProvider.userUid } returns flowOf("uid-admin")
        every { userProvider.username } returns flowOf("adminUser")

        repository = RoomsRepositoryImpl(
            remoteDataSource = remoteDataSource,
            userProvider = userProvider,
            passwordHasher = passwordHasher,
            networkMonitor = networkMonitor,
            syncStateCombiner = SyncStateCombiner(),
            dispatcher = Dispatchers.Unconfined
        )
    }

    @After
    fun tearDown() {
        clearAllMocks()
    }

    @Test
    fun `allRooms emits Synced mapped rooms from server Firestore snapshots`() = runTest {
        val dto = RoomFirestoreDto(
            id = "room-1",
            name = "Main Room",
            administratorUid = "uid-admin",
            administratorName = "adminUser",
            isOpen = true,
            settings = RoomSettingsFirestoreDto(event = Event.FIVE_BY_FIVE.name, usersLimit = 50)
        )
        every { remoteDataSource.observeRooms() } returns flowOf(
            FirestoreSnapshot(
                data = listOf(dto),
                isFromCache = false,
                hasPendingWrites = false
            )
        )

        val repo = RoomsRepositoryImpl(
            remoteDataSource = remoteDataSource,
            userProvider = userProvider,
            passwordHasher = passwordHasher,
            networkMonitor = networkMonitor,
            dispatcher = Dispatchers.Unconfined
        )

        repo.allRooms.test {
            val first = awaitItem()
            val result = if (first.syncState.status == SyncStatus.InitialLoading) awaitItem() else first
            assertEquals(SyncStatus.Synced, result.syncState.status)
            assertTrue(result.isConfirmedFromServer)
            val rooms = result.data.orEmpty()
            assertEquals(1, rooms.size)
            assertEquals("room-1", rooms[0].id)
            assertEquals("Main Room", rooms[0].name)
            assertEquals(Event.FIVE_BY_FIVE, rooms[0].event)
            assertEquals("uid-admin", rooms[0].administratorUid)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `allRooms distinguishes empty offline cache from confirmed empty data`() = runTest {
        isOnlineFlow.value = false
        every { remoteDataSource.observeRooms() } returns flowOf(
            FirestoreSnapshot(
                data = emptyList(),
                isFromCache = true,
                hasPendingWrites = false
            )
        )

        val repo = RoomsRepositoryImpl(
            remoteDataSource = remoteDataSource,
            userProvider = userProvider,
            passwordHasher = passwordHasher,
            networkMonitor = networkMonitor,
            dispatcher = Dispatchers.Unconfined
        )

        repo.allRooms.test {
            var latest = awaitItem()
            assertEquals(SyncStatus.InitialLoading, latest.syncState.status)
            assertFalse(latest.isConfirmedFromServer)

            advanceTimeBy(SyncStateCombiner.DEFAULT_OFFLINE_DEBOUNCE_MS)
            runCurrent()

            latest = expectMostRecentItem()
            assertEquals(SyncStatus.Offline(hasCachedData = false), latest.syncState.status)
            assertFalse(latest.isConfirmedFromServer)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `allRooms automatically retries when Firestore connection fails and network returns`() = runTest {
        isOnlineFlow.value = false
        val dto = RoomFirestoreDto(
            id = "room-recovered",
            name = "Recovered Room",
            administratorUid = "uid-admin",
            administratorName = "adminUser",
            isOpen = true,
            settings = RoomSettingsFirestoreDto(event = Event.THREE_BY_THREE.name, usersLimit = 10)
        )
        var attempts = 0
        every { remoteDataSource.observeRooms() } answers {
            attempts++
            if (attempts == 1) {
                flow {
                    throw FirebaseFirestoreException(
                        "unavailable",
                        FirebaseFirestoreException.Code.UNAVAILABLE
                    )
                }
            } else {
                flowOf(
                    FirestoreSnapshot(
                        data = listOf(dto),
                        isFromCache = false,
                        hasPendingWrites = false
                    )
                )
            }
        }
        coEvery { remoteDataSource.fetchRoomsFromServer() } returns listOf(dto)

        val repo = RoomsRepositoryImpl(
            remoteDataSource = remoteDataSource,
            userProvider = userProvider,
            passwordHasher = passwordHasher,
            networkMonitor = networkMonitor,
            dispatcher = Dispatchers.Unconfined
        )

        repo.allRooms.test {
            runCurrent()
            advanceTimeBy(SyncStateCombiner.DEFAULT_OFFLINE_DEBOUNCE_MS)
            runCurrent()
            assertEquals(SyncStatus.Offline(hasCachedData = false), expectMostRecentItem().syncState.status)

            // Network comes back -> automatically resubscribes and recovers without manual Retry
            isOnlineFlow.value = true
            runCurrent()

            val recovered = expectMostRecentItem()
            assertEquals(SyncStatus.Synced, recovered.syncState.status)
            assertEquals(listOf("room-recovered"), recovered.data?.map { it.id })
            assertEquals(2, attempts)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `allRooms emits Error sync status on non-connection Firestore errors`() = runTest {
        val permissionDenied = FirebaseFirestoreException(
            "denied",
            FirebaseFirestoreException.Code.PERMISSION_DENIED
        )
        every { remoteDataSource.observeRooms() } returns flow { throw permissionDenied }

        val repo = RoomsRepositoryImpl(
            remoteDataSource = remoteDataSource,
            userProvider = userProvider,
            passwordHasher = passwordHasher,
            networkMonitor = networkMonitor,
            dispatcher = Dispatchers.Unconfined
        )

        repo.allRooms.test {
            val first = awaitItem()
            val result = if (first.syncState.status == SyncStatus.InitialLoading) awaitItem() else first
            val status = result.syncState.status
            assertTrue(status is SyncStatus.Error)
            assertEquals(RoomsException.UnauthorizedRoomActionException, (status as SyncStatus.Error).exception)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `refreshRooms queries server and maps connection failure`() = runTest {
        coEvery { remoteDataSource.fetchRoomsFromServer() } returns emptyList()
        assertEquals(BaseResult.Success(Unit), repository.refreshRooms())

        coEvery { remoteDataSource.fetchRoomsFromServer() } throws FirebaseFirestoreException(
            "offline",
            FirebaseFirestoreException.Code.UNAVAILABLE
        )
        val errorResult = repository.refreshRooms()
        assertTrue(errorResult is BaseResult.Error)
        assertTrue((errorResult as BaseResult.Error).exception is CommonException.ConnectionException)
    }

    @Test
    fun `createRoom returns InvalidRoomNameException when name is blank`() = runTest {
        val result = repository.createRoom(
            name = "   ",
            password = null,
            settings = RoomSettings(event = Event.THREE_BY_THREE, isOpen = true)
        )

        assertEquals(BaseResult.Error(RoomsException.InvalidRoomNameException), result)
        coVerify(exactly = 0) { remoteDataSource.createRoom(any()) }
    }

    @Test
    fun `createRoom returns InvalidRoomPasswordException when locked room has blank password`() = runTest {
        val result = repository.createRoom(
            name = "Private Room",
            password = "  ",
            settings = RoomSettings(event = Event.THREE_BY_THREE, isOpen = false)
        )

        assertEquals(BaseResult.Error(RoomsException.InvalidRoomPasswordException), result)
        coVerify(exactly = 0) { remoteDataSource.createRoom(any()) }
    }

    @Test
    fun `createRoom hashes password for locked room and returns RoomDetails`() = runTest {
        val capturedRoom = slot<RoomFirestoreDto>()
        coEvery { remoteDataSource.createRoom(capture(capturedRoom)) } answers {
            capturedRoom.captured.copy(id = "generated-id")
        }

        val result = repository.createRoom(
            name = "  Secret Room  ",
            password = "pass123",
            settings = RoomSettings(event = Event.THREE_BY_THREE, isOpen = false)
        )

        assertTrue(result is BaseResult.Success)
        val details = (result as BaseResult.Success).data
        assertEquals("generated-id", details.id)
        assertEquals("Secret Room", details.name)
        assertEquals("uid-admin", details.administratorUid)
        assertNotNull(capturedRoom.captured.passwordHash)
        assertTrue(passwordHasher.verifyPassword("pass123", capturedRoom.captured.passwordHash!!))
    }

    @Test
    fun `createRoom stores null passwordHash for open room`() = runTest {
        val capturedRoom = slot<RoomFirestoreDto>()
        coEvery { remoteDataSource.createRoom(capture(capturedRoom)) } answers {
            capturedRoom.captured.copy(id = "open-id")
        }

        val result = repository.createRoom(
            name = "Open Room",
            password = "ignored",
            settings = RoomSettings(event = Event.THREE_BY_THREE, isOpen = true)
        )

        assertTrue(result is BaseResult.Success)
        assertNull(capturedRoom.captured.passwordHash)
    }

    @Test
    fun `createRoom maps duplicate name exception to RoomWithSameNameAlreadyExistsException`() = runTest {
        coEvery { remoteDataSource.createRoom(any()) } throws RoomAlreadyExistsFirestoreException()

        val result = repository.createRoom(
            name = "Duplicate",
            password = null,
            settings = RoomSettings(event = Event.THREE_BY_THREE, isOpen = true)
        )

        assertEquals(BaseResult.Error(RoomsException.RoomWithSameNameAlreadyExistsException), result)
    }

    @Test
    fun `loginRoom succeeds for open room without password`() = runTest {
        val room = RoomFirestoreDto(
            id = "room-open",
            name = "Open",
            administratorUid = "other-uid",
            isOpen = true
        )
        coEvery { remoteDataSource.getRoomById("room-open") } returns room

        val result = repository.loginRoom("room-open", null)

        assertTrue(result is BaseResult.Success)
        assertEquals("room-open", (result as BaseResult.Success).data.id)
    }

    @Test
    fun `loginRoom allows admin into locked room without password`() = runTest {
        val room = RoomFirestoreDto(
            id = "room-locked",
            name = "Locked",
            administratorUid = "uid-admin",
            isOpen = false,
            passwordHash = passwordHasher.hashPassword("secret")
        )
        coEvery { remoteDataSource.getRoomById("room-locked") } returns room

        val result = repository.loginRoom("room-locked", null)

        assertTrue(result is BaseResult.Success)
    }

    @Test
    fun `loginRoom verifies password for non-admin on locked room`() = runTest {
        every { userProvider.userUid } returns flowOf("uid-guest")
        val room = RoomFirestoreDto(
            id = "room-locked",
            name = "Locked",
            administratorUid = "uid-admin",
            isOpen = false,
            passwordHash = passwordHasher.hashPassword("secret")
        )
        coEvery { remoteDataSource.getRoomById("room-locked") } returns room

        val successResult = repository.loginRoom("room-locked", "secret")
        val wrongPassResult = repository.loginRoom("room-locked", "wrong")

        assertTrue(successResult is BaseResult.Success)
        assertEquals(BaseResult.Error(RoomsException.RoomPasswordIsWrongException), wrongPassResult)
    }

    @Test
    fun `loginRoom returns RoomNotFoundException when room does not exist`() = runTest {
        coEvery { remoteDataSource.getRoomById("missing") } returns null

        val result = repository.loginRoom("missing", null)

        assertEquals(BaseResult.Error(RoomsException.RoomNotFoundException), result)
    }

    @Test
    fun `deleteRoom succeeds for admin and maps errors properly`() = runTest {
        coEvery { remoteDataSource.deleteRoom("room-1", "uid-admin") } returns true
        coEvery { remoteDataSource.deleteRoom("room-2", "uid-admin") } throws UnauthorizedFirestoreException()
        coEvery { remoteDataSource.deleteRoom("room-3", "uid-admin") } throws RoomNotFoundFirestoreException()

        assertEquals(BaseResult.Success(true), repository.deleteRoom("room-1"))
        assertEquals(BaseResult.Error(RoomsException.UnauthorizedRoomActionException), repository.deleteRoom("room-2"))
        assertEquals(BaseResult.Error(RoomsException.RoomNotFoundException), repository.deleteRoom("room-3"))
    }
}
