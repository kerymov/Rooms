package com.kerymov.ui_rooms.viewModels

import com.kerymov.domain_common_speedcubing.models.Event
import com.kerymov.domain_core.exceptions.CommonException
import com.kerymov.domain_core.sync.SyncState
import com.kerymov.domain_core.sync.SyncStatus
import com.kerymov.domain_core.sync.SyncedData
import com.kerymov.domain_core.utils.BaseResult
import com.kerymov.domain_rooms.models.Room
import com.kerymov.domain_rooms.useCases.CreateRoomUseCase
import com.kerymov.domain_rooms.useCases.DeleteRoomUseCase
import com.kerymov.domain_rooms.useCases.GetRoomsUseCase
import com.kerymov.domain_rooms.useCases.LoginRoomUseCase
import com.kerymov.domain_rooms.useCases.RefreshRoomsUseCase
import com.kerymov.ui_core.models.SyncStatusUi
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RoomsViewModelTest {

    private lateinit var getRoomsUseCase: GetRoomsUseCase
    private lateinit var refreshRoomsUseCase: RefreshRoomsUseCase
    private lateinit var createRoomUseCase: CreateRoomUseCase
    private lateinit var loginRoomUseCase: LoginRoomUseCase
    private lateinit var deleteRoomUseCase: DeleteRoomUseCase
    private lateinit var roomsStream: MutableSharedFlow<SyncedData<List<Room>>>
    private var createdViewModel: RoomsViewModel? = null

    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        getRoomsUseCase = mockk()
        refreshRoomsUseCase = mockk()
        createRoomUseCase = mockk(relaxed = true)
        loginRoomUseCase = mockk(relaxed = true)
        deleteRoomUseCase = mockk(relaxed = true)
        roomsStream = MutableSharedFlow(replay = 1)

        every { getRoomsUseCase.invoke() } returns roomsStream
    }

    @After
    fun tearDown() {
        createdViewModel?.stopObservingRooms()
        createdViewModel = null
    }

    private fun createViewModel(): RoomsViewModel = RoomsViewModel(
        getRoomsUseCase = getRoomsUseCase,
        refreshRoomsUseCase = refreshRoomsUseCase,
        createRoomUseCase = createRoomUseCase,
        loginRoomUseCase = loginRoomUseCase,
        deleteRoomUseCase = deleteRoomUseCase,
        ioDispatcher = testDispatcher
    ).also { createdViewModel = it }

    @Test
    fun `empty offline cache sets isEmptyOfflineCache and WaitingForNetwork in TopBar instead of NoRooms`() = runTest {
        val viewModel = createViewModel()

        roomsStream.tryEmit(
            SyncedData(
                data = emptyList(),
                syncState = SyncState(status = SyncStatus.Syncing),
                isFromCache = true
            )
        )
        assertEquals(RoomsStatus.None, viewModel.uiState.value.roomsStatus)
        assertEquals(LoadingState.LOADING, viewModel.uiState.value.loadingState)
        assertEquals(SyncStatusUi.Updating, viewModel.uiState.value.syncStatusUi)
        assertFalse(viewModel.uiState.value.isEmptyOfflineCache)

        roomsStream.tryEmit(
            SyncedData(
                data = emptyList(),
                syncState = SyncState(status = SyncStatus.Offline(hasCachedData = false)),
                isFromCache = true
            )
        )
        assertEquals(RoomsStatus.None, viewModel.uiState.value.roomsStatus)
        assertEquals(LoadingState.NONE, viewModel.uiState.value.loadingState)
        assertTrue(viewModel.uiState.value.isEmptyOfflineCache)
        assertEquals(SyncStatusUi.WaitingForNetwork, viewModel.uiState.value.syncStatusUi)
    }

    @Test
    fun `confirmed empty server snapshot clears offline flag and hides TopBar status`() = runTest {
        val viewModel = createViewModel()

        roomsStream.tryEmit(
            SyncedData(
                data = emptyList(),
                syncState = SyncState(status = SyncStatus.Synced),
                isFromCache = false
            )
        )

        val state = viewModel.uiState.value
        assertEquals(RoomsStatus.Success(emptyList()), state.roomsStatus)
        assertFalse(state.isEmptyOfflineCache)
        assertEquals(SyncStatusUi.Hidden, state.syncStatusUi)
        assertEquals(LoadingState.NONE, state.loadingState)
    }

    @Test
    fun `cached rooms show Updating during cold start then WaitingForNetwork when offline`() = runTest {
        val viewModel = createViewModel()
        val room = Room(
            id = "r1",
            name = "3x3 Lobby",
            event = Event.THREE_BY_THREE,
            administratorUid = "u1",
            administratorName = "Admin",
            connectedUsersCount = 1,
            maxUsersCount = 10,
            isOpen = true
        )

        roomsStream.tryEmit(
            SyncedData(
                data = listOf(room),
                syncState = SyncState(status = SyncStatus.Syncing),
                isFromCache = true
            )
        )
        assertTrue(viewModel.uiState.value.roomsStatus is RoomsStatus.Success)
        assertEquals(SyncStatusUi.Updating, viewModel.uiState.value.syncStatusUi)

        roomsStream.tryEmit(
            SyncedData(
                data = listOf(room),
                syncState = SyncState(status = SyncStatus.Offline(hasCachedData = true)),
                isFromCache = true
            )
        )
        assertEquals(SyncStatusUi.WaitingForNetwork, viewModel.uiState.value.syncStatusUi)
        assertFalse(viewModel.uiState.value.isEmptyOfflineCache)
    }

    @Test
    fun `pull to refresh probes server and preserves cached rooms on connection error`() = runTest {
        val viewModel = createViewModel()
        val room = Room(
            id = "r1",
            name = "Cached Room",
            event = Event.THREE_BY_THREE,
            administratorUid = "u1",
            administratorName = "Admin",
            connectedUsersCount = 1,
            maxUsersCount = 10,
            isOpen = true
        )
        roomsStream.tryEmit(
            SyncedData(
                data = listOf(room),
                syncState = SyncState(status = SyncStatus.Offline(hasCachedData = true)),
                isFromCache = true
            )
        )
        coEvery { refreshRoomsUseCase() } returns BaseResult.Error(CommonException.ConnectionException(null))

        viewModel.refreshRooms()

        coVerify(exactly = 1) { refreshRoomsUseCase() }
        assertTrue(viewModel.uiState.value.roomsStatus is RoomsStatus.Success)
        assertEquals(1, (viewModel.uiState.value.roomsStatus as RoomsStatus.Success).rooms.size)
        assertEquals(LoadingState.NONE, viewModel.uiState.value.loadingState)
    }

    @Test
    fun `applySyncedRooms during in-flight refreshRooms keeps REFRESHING until refreshRoomsUseCase completes`() = runTest {
        val viewModel = createViewModel()
        val room = Room(
            id = "r1",
            name = "Room 1",
            event = Event.THREE_BY_THREE,
            administratorUid = "u1",
            administratorName = "Admin",
            connectedUsersCount = 1,
            maxUsersCount = 10,
            isOpen = true
        )
        roomsStream.tryEmit(
            SyncedData(
                data = listOf(room),
                syncState = SyncState(status = SyncStatus.Synced),
                isFromCache = false
            )
        )

        val refreshDeferred = CompletableDeferred<BaseResult<Unit>>()
        coEvery { refreshRoomsUseCase() } coAnswers { refreshDeferred.await() }

        viewModel.refreshRooms()
        assertEquals(LoadingState.REFRESHING, viewModel.uiState.value.loadingState)

        // Incoming stream emissions while refresh is still in flight must NOT clear REFRESHING
        val updatedRoom = room.copy(name = "Room 1 Updated")
        roomsStream.tryEmit(
            SyncedData(
                data = listOf(updatedRoom),
                syncState = SyncState(status = SyncStatus.Synced),
                isFromCache = false
            )
        )
        assertEquals(LoadingState.REFRESHING, viewModel.uiState.value.loadingState)
        assertEquals(
            "Room 1 Updated",
            (viewModel.uiState.value.roomsStatus as RoomsStatus.Success).rooms.single().name
        )

        // Completing refreshRoomsUseCase clears REFRESHING
        refreshDeferred.complete(BaseResult.Success(Unit))
        assertEquals(LoadingState.NONE, viewModel.uiState.value.loadingState)
    }
}
