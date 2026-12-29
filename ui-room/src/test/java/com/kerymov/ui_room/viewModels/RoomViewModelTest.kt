package com.kerymov.ui_room.viewModels

import com.kerymov.domain_common_speedcubing.models.Event
import com.kerymov.domain_common_speedcubing.models.Penalty
import com.kerymov.domain_common_speedcubing.models.Scramble
import com.kerymov.domain_common_speedcubing.models.Solve
import com.kerymov.domain_core.exceptions.CommonException
import com.kerymov.domain_core.sync.NetworkMonitor
import com.kerymov.domain_core.sync.SyncState
import com.kerymov.domain_core.sync.SyncStatus
import com.kerymov.domain_core.sync.SyncedData
import com.kerymov.domain_core.user.UserProvider
import com.kerymov.domain_core.utils.BaseResult
import com.kerymov.domain_room.exceptions.RoomException
import com.kerymov.domain_room.models.NewSolveResult
import com.kerymov.domain_room.models.RoomDisconnectReason
import com.kerymov.domain_room.models.RoomParticipant
import com.kerymov.domain_room.models.RoomSession
import com.kerymov.domain_room.models.RoomSessionEvent
import com.kerymov.domain_room.useCases.AcknowledgeScrambleUseCase
import com.kerymov.domain_room.useCases.DeleteRoomUseCase
import com.kerymov.domain_room.useCases.FetchSolvesHistoryUseCase
import com.kerymov.domain_room.useCases.ForceNewRoundUseCase
import com.kerymov.domain_room.useCases.JoinRoomUseCase
import com.kerymov.domain_room.useCases.LeaveRoomUseCase
import com.kerymov.domain_room.useCases.ObserveRoomSessionUseCase
import com.kerymov.domain_room.useCases.PrewarmScrambleUseCase
import com.kerymov.domain_room.useCases.PruneStaleUsersUseCase
import com.kerymov.domain_room.useCases.PublishNextRoundUseCase
import com.kerymov.domain_room.useCases.RemoveUserUseCase
import com.kerymov.domain_room.useCases.SendHeartbeatUseCase
import com.kerymov.domain_room.useCases.SendSolveResultUseCase
import com.kerymov.domain_room.useCases.TransferAdminRightsUseCase
import com.kerymov.ui_common_speedcubing.models.EventUi
import com.kerymov.ui_common_speedcubing.models.PenaltyUi
import com.kerymov.ui_core.models.SyncStatusUi
import com.kerymov.ui_room.models.RoomDetailsUi
import com.kerymov.ui_room.models.SettingsUi
import com.kerymov.ui_room.utils.TimerRunner
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RoomViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    private lateinit var timerRunner: TimerRunner
    private lateinit var userProvider: UserProvider
    private lateinit var joinRoomUseCase: JoinRoomUseCase
    private lateinit var leaveRoomUseCase: LeaveRoomUseCase
    private lateinit var observeRoomSessionUseCase: ObserveRoomSessionUseCase
    private lateinit var fetchSolvesHistoryUseCase: FetchSolvesHistoryUseCase
    private lateinit var sendSolveResultUseCase: SendSolveResultUseCase
    private lateinit var sendHeartbeatUseCase: SendHeartbeatUseCase
    private lateinit var pruneStaleUsersUseCase: PruneStaleUsersUseCase
    private lateinit var publishNextRoundUseCase: PublishNextRoundUseCase
    private lateinit var acknowledgeScrambleUseCase: AcknowledgeScrambleUseCase
    private lateinit var forceNewRoundUseCase: ForceNewRoundUseCase
    private lateinit var removeUserUseCase: RemoveUserUseCase
    private lateinit var transferAdminRightsUseCase: TransferAdminRightsUseCase
    private lateinit var deleteRoomUseCase: DeleteRoomUseCase
    private lateinit var prewarmScrambleUseCase: PrewarmScrambleUseCase
    private lateinit var isOnlineFlow: MutableStateFlow<Boolean>
    private lateinit var networkMonitor: NetworkMonitor

    private lateinit var sessionFlow: MutableSharedFlow<SyncedData<RoomSessionEvent>>
    private var fakeElapsedRealtimeMs = 1_000L

    private fun syncedEvent(
        event: RoomSessionEvent?,
        status: SyncStatus = SyncStatus.Synced,
        hasPendingWrites: Boolean = false,
        isFromCache: Boolean = false
    ) = SyncedData(
        data = event,
        syncState = SyncState(status = status, hasPendingWrites = hasPendingWrites),
        isFromCache = isFromCache
    )

    private val defaultRoomDetails = RoomDetailsUi(
        id = "room-1",
        name = "Test Room",
        administratorUid = "uid-admin",
        administratorName = "Admin",
        cachedScrambles = emptyList(),
        connectedUserNames = emptyList(),
        wasOnceConnectedUserNames = emptyList(),
        solves = emptyList(),
        settings = SettingsUi(event = EventUi.THREE_BY_THREE)
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        timerRunner = TimerRunner(testDispatcher)
        userProvider = mockk()
        joinRoomUseCase = mockk()
        leaveRoomUseCase = mockk()
        observeRoomSessionUseCase = mockk()
        fetchSolvesHistoryUseCase = mockk()
        sendSolveResultUseCase = mockk()
        sendHeartbeatUseCase = mockk()
        pruneStaleUsersUseCase = mockk()
        publishNextRoundUseCase = mockk()
        acknowledgeScrambleUseCase = mockk()
        forceNewRoundUseCase = mockk()
        removeUserUseCase = mockk()
        transferAdminRightsUseCase = mockk()
        deleteRoomUseCase = mockk()
        prewarmScrambleUseCase = mockk(relaxed = true)
        isOnlineFlow = MutableStateFlow(true)
        networkMonitor = object : NetworkMonitor {
            override val isOnline = isOnlineFlow
        }

        sessionFlow = MutableSharedFlow(replay = 1)
        fakeElapsedRealtimeMs = 1_000L

        every { userProvider.userUid } returns flowOf("uid-admin")
        coEvery { joinRoomUseCase("room-1") } returns BaseResult.Success(Unit)
        coEvery { leaveRoomUseCase("room-1") } returns BaseResult.Success(Unit)
        every { observeRoomSessionUseCase("room-1") } returns sessionFlow
        coEvery { fetchSolvesHistoryUseCase("room-1", any(), any()) } returns BaseResult.Success(emptyList())
        coEvery { sendSolveResultUseCase(any()) } returns BaseResult.Success(Unit)
        coEvery { sendHeartbeatUseCase("room-1") } returns BaseResult.Success(Unit)
        coEvery { pruneStaleUsersUseCase("room-1") } returns BaseResult.Success(Unit)
        coEvery { publishNextRoundUseCase("room-1", any(), any()) } returns BaseResult.Success(Unit)
        coEvery { acknowledgeScrambleUseCase("room-1", any()) } returns BaseResult.Success(Unit)
        coEvery { forceNewRoundUseCase("room-1", any()) } returns BaseResult.Success(Unit)
        coEvery { removeUserUseCase("room-1", any()) } returns BaseResult.Success(Unit)
        coEvery { transferAdminRightsUseCase("room-1", any()) } returns BaseResult.Success(Unit)
        coEvery { deleteRoomUseCase("room-1") } returns BaseResult.Success(Unit)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createViewModel(): RoomViewModel = RoomViewModel(
        roomDetails = defaultRoomDetails,
        timerRunner = timerRunner,
        userProvider = userProvider,
        joinRoomUseCase = joinRoomUseCase,
        leaveRoomUseCase = leaveRoomUseCase,
        observeRoomSessionUseCase = observeRoomSessionUseCase,
        fetchSolvesHistoryUseCase = fetchSolvesHistoryUseCase,
        sendSolveResultUseCase = sendSolveResultUseCase,
        sendHeartbeatUseCase = sendHeartbeatUseCase,
        pruneStaleUsersUseCase = pruneStaleUsersUseCase,
        publishNextRoundUseCase = publishNextRoundUseCase,
        acknowledgeScrambleUseCase = acknowledgeScrambleUseCase,
        forceNewRoundUseCase = forceNewRoundUseCase,
        removeUserUseCase = removeUserUseCase,
        transferAdminRightsUseCase = transferAdminRightsUseCase,
        deleteRoomUseCase = deleteRoomUseCase,
        prewarmScrambleUseCase = prewarmScrambleUseCase,
        networkMonitor = networkMonitor,
        ioDispatcher = testDispatcher,
        applicationScope = CoroutineScope(SupervisorJob() + testDispatcher)
    ).apply {
        elapsedRealtimeProvider = { fakeElapsedRealtimeMs }
    }

    @Test
    fun `typing mode applies PLUS_TWO penalty and submits exact time without resetting to zero`() = runTest {
        val viewModel = createViewModel()
        val solve1 = Solve(1, Scramble("R U R' U'", "<svg/>"), emptyList())
        sessionFlow.emit(
            syncedEvent(
                RoomSessionEvent.Active(
                    RoomSession(
                        roomId = "room-1",
                        roomName = "Test Room",
                        event = Event.THREE_BY_THREE,
                        administratorUid = "uid-admin",
                        administratorName = "Admin",
                        currentSolveNumber = 1,
                        currentSolve = solve1,
                        isCurrentRoundReady = true,
                        acknowledgedUsersCount = 1,
                        requiredAckUsersCount = 1,
                        hasCurrentUserAcknowledged = true,
                        areAllConnectedUsersFinishedCurrentSolve = false,
                        hasStaleUsers = false,
                        isAdminStaleOrAbsent = false,
                        connectedUsers = listOf(RoomParticipant("uid-admin", "Admin", isAdmin = true)),
                        allParticipantNames = mapOf("uid-admin" to "Admin"),
                        usersLimit = 10
                    )
                )
            )
        )

        viewModel.toggleTimerMode(TimerMode.TYPING)
        viewModel.updateTypingInputTimeText("1050") // 10.50s = 10500ms
        viewModel.updatePenalty(PenaltyUi.PLUS_TWO) // +2s = 12500ms

        assertEquals(12_500L, viewModel.uiState.value.typingState.timeInMilliseconds)
        assertEquals("12.50", viewModel.uiState.value.typingState.formattedTime)

        val submittedSlot = slot<NewSolveResult>()
        coEvery { sendSolveResultUseCase(capture(submittedSlot)) } returns BaseResult.Success(Unit)

        viewModel.sendSolveResult()

        assertEquals(12_500L, submittedSlot.captured.timeInMilliseconds)
        assertEquals(Penalty.PLUS_TWO, submittedSlot.captured.penalty)
        assertEquals(1, submittedSlot.captured.solveNumber)

        viewModel.leaveRoom()
    }

    @Test
    fun `admin automatically publishes solve 1 when room has currentSolveNumber 0`() = runTest {
        val viewModel = createViewModel()

        sessionFlow.emit(
            syncedEvent(
                RoomSessionEvent.Active(
                    RoomSession(
                        roomId = "room-1",
                        roomName = "Test Room",
                        event = Event.THREE_BY_THREE,
                        administratorUid = "uid-admin",
                        administratorName = "Admin",
                        currentSolveNumber = 0,
                        currentSolve = null,
                        isCurrentRoundReady = false,
                        acknowledgedUsersCount = 0,
                        requiredAckUsersCount = 0,
                        hasCurrentUserAcknowledged = false,
                        areAllConnectedUsersFinishedCurrentSolve = false,
                        hasStaleUsers = false,
                        isAdminStaleOrAbsent = false,
                        connectedUsers = listOf(RoomParticipant("uid-admin", "Admin", isAdmin = true)),
                        allParticipantNames = mapOf("uid-admin" to "Admin"),
                        usersLimit = 10
                    )
                )
            )
        )

        coVerify(exactly = 1) { publishNextRoundUseCase("room-1", 0, Event.THREE_BY_THREE) }

        viewModel.leaveRoom()
    }

    @Test
    fun `stale pruning runs only on admin while active and falls back to lowest UID only when admin is stale`() = runTest {
        every { userProvider.userUid } returns flowOf("uid-a")
        val viewModel = createViewModel()

        // Admin (uid-z) is active -> non-admin uid-a must NOT prune
        val activeAdminSession = RoomSession(
            roomId = "room-1",
            roomName = "Test Room",
            event = Event.THREE_BY_THREE,
            administratorUid = "uid-z",
            administratorName = "Zed",
            currentSolveNumber = 1,
            currentSolve = Solve(1, Scramble("R U", "<svg/>"), emptyList()),
            isCurrentRoundReady = true,
            acknowledgedUsersCount = 2,
            requiredAckUsersCount = 2,
            hasCurrentUserAcknowledged = true,
            areAllConnectedUsersFinishedCurrentSolve = false,
            hasStaleUsers = true,
            isAdminStaleOrAbsent = false,
            connectedUsers = listOf(
                RoomParticipant("uid-a", "Alice", isAdmin = false),
                RoomParticipant("uid-z", "Zed", isAdmin = true)
            ),
            allParticipantNames = emptyMap(),
            usersLimit = 10
        )
        sessionFlow.emit(syncedEvent(RoomSessionEvent.Active(activeAdminSession)))
        viewModel.tryPruneStaleUsersIfResponsible(nowMillis = 100_000L)

        coVerify(exactly = 0) { pruneStaleUsersUseCase("room-1") }

        // Admin (uid-z) becomes stale -> lowest active UID (uid-a) MUST prune as fallback
        val staleAdminSession = activeAdminSession.copy(
            isAdminStaleOrAbsent = true,
            connectedUsers = listOf(
                RoomParticipant("uid-a", "Alice", isAdmin = false),
                RoomParticipant("uid-b", "Bob", isAdmin = false)
            )
        )
        sessionFlow.emit(syncedEvent(RoomSessionEvent.Active(staleAdminSession)))
        viewModel.tryPruneStaleUsersIfResponsible(nowMillis = 200_000L)

        coVerify(exactly = 1) { pruneStaleUsersUseCase("room-1") }

        viewModel.leaveRoom()
    }

    @Test
    fun `exit confirmation dialog toggles and leaveRoom invokes useCase once`() = runTest {
        val viewModel = createViewModel()

        viewModel.toggleExitConfirmationDialog(true)
        assertTrue(viewModel.uiState.value.isExitConfirmationDialogShown)

        viewModel.toggleExitConfirmationDialog(false)
        assertFalse(viewModel.uiState.value.isExitConfirmationDialogShown)

        var exited = false
        viewModel.leaveRoom { exited = true }
        viewModel.leaveRoom()

        assertTrue(exited)
        coVerify(exactly = 1) { leaveRoomUseCase("room-1") }
    }

    @Test
    fun `autoDisconnectForInactivity blocks room with SESSION_EXPIRED and reconnect restores session`() = runTest {
        val viewModel = createViewModel()

        viewModel.autoDisconnectForInactivity()

        assertEquals(RoomDisconnectReason.SESSION_EXPIRED, viewModel.uiState.value.disconnectReason)
        assertFalse(viewModel.uiState.value.isCurrentUserAdmin)
        coVerify(exactly = 1) { leaveRoomUseCase("room-1") }

        viewModel.reconnect()

        assertEquals(null, viewModel.uiState.value.disconnectReason)
        assertFalse(viewModel.uiState.value.isReconnecting)
        coVerify(exactly = 2) { joinRoomUseCase("room-1") }

        viewModel.leaveRoom()
    }

    @Test
    fun `resultsParticipants includes only currently connected valid participants and hides disconnected or nameless users`() = runTest {
        val state = RoomUiState(
            roomDetails = defaultRoomDetails,
            connectedParticipants = listOf(
                com.kerymov.ui_room.models.RoomParticipantUi("u1", "Alice", isAdmin = true),
                com.kerymov.ui_room.models.RoomParticipantUi("u-ghost", "   ", isAdmin = false),
                com.kerymov.ui_room.models.RoomParticipantUi("", "", isAdmin = false)
            )
        )

        assertEquals(listOf("u1" to "Alice"), state.resultsParticipants)
    }

    @Test
    fun `advancing to a new round refreshes the finalized previous solve results`() = runTest {
        val viewModel = createViewModel()
        val partialRound1 = Solve(
            solveNumber = 1,
            scramble = Scramble("R U", "<svg/>"),
            results = listOf(com.kerymov.domain_common_speedcubing.models.Result("uid-admin", "Admin", 10_000L, Penalty.NO_PENALTY))
        )
        val finalizedRound1 = Solve(
            solveNumber = 1,
            scramble = Scramble("R U", null),
            results = listOf(
                com.kerymov.domain_common_speedcubing.models.Result("uid-admin", "Admin", 10_000L, Penalty.NO_PENALTY),
                com.kerymov.domain_common_speedcubing.models.Result("uid-2", "Bob", 12_000L, Penalty.NO_PENALTY)
            )
        )
        val round2 = Solve(solveNumber = 2, scramble = Scramble("F D", "<svg/>"), results = emptyList())

        val baseSession = RoomSession(
            roomId = "room-1",
            roomName = "Test Room",
            event = Event.THREE_BY_THREE,
            administratorUid = "uid-admin",
            administratorName = "Admin",
            currentSolveNumber = 1,
            currentSolve = partialRound1,
            isCurrentRoundReady = true,
            acknowledgedUsersCount = 2,
            requiredAckUsersCount = 2,
            hasCurrentUserAcknowledged = true,
            areAllConnectedUsersFinishedCurrentSolve = false,
            hasStaleUsers = false,
            isAdminStaleOrAbsent = false,
            connectedUsers = listOf(
                RoomParticipant("uid-admin", "Admin", isAdmin = true),
                RoomParticipant("uid-2", "Bob", isAdmin = false)
            ),
            allParticipantNames = mapOf("uid-admin" to "Admin", "uid-2" to "Bob"),
            usersLimit = 10
        )

        sessionFlow.emit(syncedEvent(RoomSessionEvent.Active(baseSession)))

        coEvery { fetchSolvesHistoryUseCase("room-1", beforeSolveNumber = 2, limit = 2) } returns
            BaseResult.Success(listOf(finalizedRound1))

        sessionFlow.emit(
            syncedEvent(
                RoomSessionEvent.Active(baseSession.copy(currentSolveNumber = 2, currentSolve = round2))
            )
        )

        val storedRound1 = viewModel.uiState.value.solves.first { it.solveNumber == 1 }
        assertEquals(2, storedRound1.results.size)
        assertEquals(listOf("uid-admin", "uid-2"), storedRound1.results.map { it.userUid })

        viewModel.leaveRoom()
    }

    @Test
    fun `submitSolveResult transitions to SESSION_EXPIRED when server reports UserNotInRoomException`() = runTest {
        val viewModel = createViewModel()
        val solve1 = Solve(1, Scramble("R U R' U'", "<svg/>"), emptyList())
        sessionFlow.emit(
            syncedEvent(
                RoomSessionEvent.Active(
                    RoomSession(
                        roomId = "room-1",
                        roomName = "Test Room",
                        event = Event.THREE_BY_THREE,
                        administratorUid = "uid-admin",
                        administratorName = "Admin",
                        currentSolveNumber = 1,
                        currentSolve = solve1,
                        isCurrentRoundReady = true,
                        acknowledgedUsersCount = 1,
                        requiredAckUsersCount = 1,
                        hasCurrentUserAcknowledged = true,
                        areAllConnectedUsersFinishedCurrentSolve = false,
                        hasStaleUsers = false,
                        isAdminStaleOrAbsent = false,
                        connectedUsers = listOf(RoomParticipant("uid-admin", "Admin", isAdmin = true)),
                        allParticipantNames = mapOf("uid-admin" to "Admin"),
                        usersLimit = 10
                    )
                )
            )
        )

        viewModel.toggleTimerMode(TimerMode.TYPING)
        viewModel.updateTypingInputTimeText("950")
        coEvery { sendSolveResultUseCase(any()) } returns BaseResult.Error(RoomException.UserNotInRoomException)

        viewModel.sendSolveResult()

        assertEquals(RoomDisconnectReason.SESSION_EXPIRED, viewModel.uiState.value.disconnectReason)
        viewModel.leaveRoom()
    }

    @Test
    fun `removeUser shows error message when target user is no longer in room`() = runTest {
        coEvery { removeUserUseCase("room-1", "uid-2") } returns
            BaseResult.Error(RoomException.UserNotInRoomException)

        val viewModel = createViewModel()
        viewModel.removeUser("uid-2")

        assertEquals("User is no longer in the room", viewModel.uiState.value.errorMessage)
        viewModel.leaveRoom()
    }

    @Test
    fun `kicked user immediately clears own session and keeps leaveRoom idempotent`() = runTest {
        val viewModel = createViewModel()

        sessionFlow.emit(syncedEvent(RoomSessionEvent.Disconnected(RoomDisconnectReason.KICKED_BY_ADMIN)))

        assertEquals(RoomDisconnectReason.KICKED_BY_ADMIN, viewModel.uiState.value.disconnectReason)
        coVerify(exactly = 1) { leaveRoomUseCase("room-1") }

        var exited = false
        viewModel.leaveRoom { exited = true }

        assertTrue(exited)
        coVerify(exactly = 1) { leaveRoomUseCase("room-1") }
    }

    @Test
    fun `room deleted immediately clears own session and keeps leaveRoom idempotent`() = runTest {
        val viewModel = createViewModel()

        sessionFlow.emit(syncedEvent(RoomSessionEvent.Disconnected(RoomDisconnectReason.ROOM_DELETED)))

        assertEquals(RoomDisconnectReason.ROOM_DELETED, viewModel.uiState.value.disconnectReason)
        coVerify(exactly = 1) { leaveRoomUseCase("room-1") }

        var exited = false
        viewModel.leaveRoom { exited = true }

        assertTrue(exited)
        coVerify(exactly = 1) { leaveRoomUseCase("room-1") }
    }

    @Test
    fun `toggleResultsSheet avoids redundant history fetch once loaded and retries after failure`() = runTest {
        val viewModel = createViewModel()

        // Initial load succeeded on connectToRoom -> toggling results sheet does not refetch
        viewModel.toggleResultsSheet(true)
        viewModel.toggleResultsSheet(false)
        viewModel.toggleResultsSheet(true)

        coVerify(exactly = 1) {
            fetchSolvesHistoryUseCase("room-1", beforeSolveNumber = null, limit = RoomViewModel.INITIAL_HISTORY_LIMIT)
        }
        viewModel.leaveRoom()

        // When initial load fails, opening the results sheet retries until it succeeds
        coEvery {
            fetchSolvesHistoryUseCase("room-1", beforeSolveNumber = null, limit = RoomViewModel.INITIAL_HISTORY_LIMIT)
        } returnsMany listOf(
            BaseResult.Error(RoomException.RoomNotFoundException),
            BaseResult.Success(emptyList())
        )

        val retryViewModel = createViewModel()
        retryViewModel.toggleResultsSheet(true)
        retryViewModel.toggleResultsSheet(false)
        retryViewModel.toggleResultsSheet(true)

        coVerify(exactly = 3) {
            fetchSolvesHistoryUseCase("room-1", beforeSolveNumber = null, limit = RoomViewModel.INITIAL_HISTORY_LIMIT)
        }
        retryViewModel.leaveRoom()
    }

    @Test
    fun `leaveRoom called while joinRoom is in-flight invokes leaveRoomUseCase and never starts observer`() = runTest {
        val joinDeferred = CompletableDeferred<BaseResult<Unit>>()
        coEvery { joinRoomUseCase("room-1") } coAnswers { joinDeferred.await() }

        val viewModel = createViewModel()
        viewModel.leaveRoom()

        joinDeferred.complete(BaseResult.Success(Unit))

        coVerify(atLeast = 1) { leaveRoomUseCase("room-1") }
        coVerify(exactly = 0) { observeRoomSessionUseCase("room-1") }
        coVerify(exactly = 0) { sendHeartbeatUseCase("room-1") }
    }

    @Test
    fun `sendSolveResult preserves time and penalty on transient ConnectionException and allows retry`() = runTest {
        val viewModel = createViewModel()
        val solve1 = Solve(1, Scramble("R U R' U'", "<svg/>"), emptyList())
        sessionFlow.emit(
            syncedEvent(
                RoomSessionEvent.Active(
                    RoomSession(
                        roomId = "room-1",
                        roomName = "Test Room",
                        event = Event.THREE_BY_THREE,
                        administratorUid = "uid-admin",
                        administratorName = "Admin",
                        currentSolveNumber = 1,
                        currentSolve = solve1,
                        isCurrentRoundReady = true,
                        acknowledgedUsersCount = 1,
                        requiredAckUsersCount = 1,
                        hasCurrentUserAcknowledged = true,
                        areAllConnectedUsersFinishedCurrentSolve = false,
                        hasStaleUsers = false,
                        isAdminStaleOrAbsent = false,
                        connectedUsers = listOf(RoomParticipant("uid-admin", "Admin", isAdmin = true)),
                        allParticipantNames = mapOf("uid-admin" to "Admin"),
                        usersLimit = 10
                    )
                )
            )
        )

        viewModel.toggleTimerMode(TimerMode.TYPING)
        viewModel.updateTypingInputTimeText("1050")
        viewModel.updatePenalty(PenaltyUi.PLUS_TWO)

        coEvery { sendSolveResultUseCase(any()) } returns
            BaseResult.Error(CommonException.ConnectionException(RuntimeException("offline")))

        viewModel.sendSolveResult()

        assertEquals("1050", viewModel.uiState.value.typingState.inputTimeText)
        assertEquals(PenaltyUi.PLUS_TWO, viewModel.uiState.value.typingState.penalty)
        assertEquals(12_500L, viewModel.uiState.value.typingState.timeInMilliseconds)
        assertEquals(WaitingStatus.NONE, viewModel.uiState.value.waitingStatus)
        assertTrue(viewModel.uiState.value.isActionButtonsVisible)
        assertEquals("No internet connection", viewModel.uiState.value.errorMessage)

        val retrySlot = slot<NewSolveResult>()
        coEvery { sendSolveResultUseCase(capture(retrySlot)) } returns BaseResult.Success(Unit)

        viewModel.sendSolveResult()

        assertEquals(12_500L, retrySlot.captured.timeInMilliseconds)
        assertEquals(Penalty.PLUS_TWO, retrySlot.captured.penalty)
        assertEquals("", viewModel.uiState.value.typingState.inputTimeText)
        viewModel.leaveRoom()
    }

    @Test
    fun `incoming heartbeat snapshot during in-flight sendSolveResult keeps WAITING_FOR_OTHERS`() = runTest {
        val viewModel = createViewModel()
        val solve1 = Solve(1, Scramble("R U R' U'", "<svg/>"), emptyList())
        val activeSession = RoomSession(
            roomId = "room-1",
            roomName = "Test Room",
            event = Event.THREE_BY_THREE,
            administratorUid = "uid-admin",
            administratorName = "Admin",
            currentSolveNumber = 1,
            currentSolve = solve1,
            isCurrentRoundReady = true,
            acknowledgedUsersCount = 2,
            requiredAckUsersCount = 2,
            hasCurrentUserAcknowledged = true,
            areAllConnectedUsersFinishedCurrentSolve = false,
            hasStaleUsers = false,
            isAdminStaleOrAbsent = false,
            connectedUsers = listOf(
                RoomParticipant("uid-admin", "Admin", isAdmin = true),
                RoomParticipant("uid-2", "Bob", isAdmin = false)
            ),
            allParticipantNames = mapOf("uid-admin" to "Admin", "uid-2" to "Bob"),
            usersLimit = 10
        )
        sessionFlow.emit(syncedEvent(RoomSessionEvent.Active(activeSession)))

        viewModel.toggleTimerMode(TimerMode.TYPING)
        viewModel.updateTypingInputTimeText("950")

        val submitDeferred = CompletableDeferred<BaseResult<Unit>>()
        coEvery { sendSolveResultUseCase(any()) } coAnswers { submitDeferred.await() }

        viewModel.sendSolveResult()
        assertEquals(WaitingStatus.WAITING_FOR_OTHERS, viewModel.uiState.value.waitingStatus)

        // Incoming heartbeat snapshot while submission is still in flight
        sessionFlow.emit(syncedEvent(RoomSessionEvent.Active(activeSession)))

        assertEquals(WaitingStatus.WAITING_FOR_OTHERS, viewModel.uiState.value.waitingStatus)
        assertTrue(viewModel.uiState.value.isWaitingForNewScramble)

        submitDeferred.complete(BaseResult.Success(Unit))
        viewModel.leaveRoom()
    }

    @Test
    fun `sendSolveResult RoundAlreadyAdvancedException does not clobber new round SYNCING_SCRAMBLE state`() = runTest {
        val viewModel = createViewModel()
        val solve1 = Solve(1, Scramble("R U", "<svg/>"), emptyList())
        val solve2 = Solve(2, Scramble("F D", "<svg/>"), emptyList())
        val round1Session = RoomSession(
            roomId = "room-1",
            roomName = "Test Room",
            event = Event.THREE_BY_THREE,
            administratorUid = "uid-admin",
            administratorName = "Admin",
            currentSolveNumber = 1,
            currentSolve = solve1,
            isCurrentRoundReady = true,
            acknowledgedUsersCount = 2,
            requiredAckUsersCount = 2,
            hasCurrentUserAcknowledged = true,
            areAllConnectedUsersFinishedCurrentSolve = false,
            hasStaleUsers = false,
            isAdminStaleOrAbsent = false,
            connectedUsers = listOf(
                RoomParticipant("uid-admin", "Admin", isAdmin = true),
                RoomParticipant("uid-2", "Bob", isAdmin = false)
            ),
            allParticipantNames = mapOf("uid-admin" to "Admin", "uid-2" to "Bob"),
            usersLimit = 10
        )
        sessionFlow.emit(syncedEvent(RoomSessionEvent.Active(round1Session)))

        viewModel.toggleTimerMode(TimerMode.TYPING)
        viewModel.updateTypingInputTimeText("1100")

        val submitDeferred = CompletableDeferred<BaseResult<Unit>>()
        coEvery { sendSolveResultUseCase(any()) } coAnswers { submitDeferred.await() }

        viewModel.sendSolveResult()

        // New round arrives while round 1 submission is still in flight and is syncing scramble
        sessionFlow.emit(
            syncedEvent(
                RoomSessionEvent.Active(
                    round1Session.copy(
                        currentSolveNumber = 2,
                        currentSolve = solve2,
                        isCurrentRoundReady = false,
                        acknowledgedUsersCount = 1,
                        requiredAckUsersCount = 2,
                        hasCurrentUserAcknowledged = true
                    )
                )
            )
        )
        assertEquals(WaitingStatus.SYNCING_SCRAMBLE, viewModel.uiState.value.waitingStatus)

        submitDeferred.complete(BaseResult.Error(RoomException.RoundAlreadyAdvancedException))

        assertEquals(WaitingStatus.SYNCING_SCRAMBLE, viewModel.uiState.value.waitingStatus)
        assertTrue(viewModel.uiState.value.isWaitingForNewScramble)
        assertEquals("Round has already advanced", viewModel.uiState.value.errorMessage)
        viewModel.leaveRoom()
    }

    @Test
    fun `background and foreground within grace period resumes heartbeat without disconnecting`() = runTest {
        val viewModel = createViewModel()

        fakeElapsedRealtimeMs = 10_000L
        viewModel.onAppBackgrounded()

        fakeElapsedRealtimeMs = 10_000L + 30_000L
        viewModel.onAppForegrounded()

        assertEquals(null, viewModel.uiState.value.disconnectReason)
        coVerify(exactly = 1) { sendHeartbeatUseCase("room-1") }
        coVerify(exactly = 0) { leaveRoomUseCase("room-1") }
        viewModel.leaveRoom()
    }

    @Test
    fun `background and foreground after grace period elapsed under Doze immediately transitions to SESSION_EXPIRED`() = runTest {
        val viewModel = createViewModel()

        fakeElapsedRealtimeMs = 10_000L
        viewModel.onAppBackgrounded()

        // Simulate App Freezer / Doze where delay() paused while monotonic clock advanced past grace period
        fakeElapsedRealtimeMs = 10_000L + RoomViewModel.BACKGROUND_GRACE_PERIOD_MS + 5_000L
        viewModel.onAppForegrounded()

        assertEquals(RoomDisconnectReason.SESSION_EXPIRED, viewModel.uiState.value.disconnectReason)
        coVerify(exactly = 0) { sendHeartbeatUseCase("room-1") }
        coVerify(exactly = 1) { leaveRoomUseCase("room-1") }
    }

    @Test
    fun `initial onAppForegrounded without prior onAppBackgrounded does not send extra heartbeat`() = runTest {
        val viewModel = createViewModel()

        viewModel.onAppForegrounded()

        coVerify(exactly = 0) { sendHeartbeatUseCase("room-1") }
        viewModel.leaveRoom()
    }

    @Test
    fun `PermissionDeniedException maps to user-facing permission error message`() = runTest {
        coEvery { joinRoomUseCase("room-1") } returns BaseResult.Error(RoomException.PermissionDeniedException)

        val viewModel = createViewModel()

        assertEquals(
            "You don't have permission to perform this action",
            viewModel.uiState.value.errorMessage
        )
        viewModel.leaveRoom()
    }

    @Test
    fun `connectToRoom failure with RoomFullException surfaces message and does not start observer`() = runTest {
        coEvery { joinRoomUseCase("room-1") } returns BaseResult.Error(RoomException.RoomFullException)

        val viewModel = createViewModel()

        assertEquals("Room is full", viewModel.uiState.value.errorMessage)
        coVerify(exactly = 0) { observeRoomSessionUseCase("room-1") }
        coVerify(exactly = 0) { leaveRoomUseCase("room-1") }
        viewModel.leaveRoom()
        coVerify(exactly = 0) { leaveRoomUseCase("room-1") }
    }

    @Test
    fun `forceNewRound invokes useCase, closes management sheet, and prewarms scramble`() = runTest {
        val viewModel = createViewModel()
        viewModel.toggleManagementSheet(true)
        assertTrue(viewModel.uiState.value.isManagementSheetOpen)

        viewModel.forceNewRound()

        assertFalse(viewModel.uiState.value.isForcingNewRound)
        assertFalse(viewModel.uiState.value.isManagementSheetOpen)
        coVerify(exactly = 1) { forceNewRoundUseCase("room-1", Event.THREE_BY_THREE) }
        coVerify(exactly = 1) { prewarmScrambleUseCase(Event.THREE_BY_THREE) }
        viewModel.leaveRoom()
    }

    @Test
    fun `removeUser invokes useCase for admin and ignores non-admin caller`() = runTest {
        val adminVm = createViewModel()
        adminVm.removeUser("uid-2")
        coVerify(exactly = 1) { removeUserUseCase("room-1", "uid-2") }
        adminVm.leaveRoom()

        every { userProvider.userUid } returns flowOf("uid-member")
        val memberVm = createViewModel()
        memberVm.removeUser("uid-2")
        coVerify(exactly = 1) { removeUserUseCase("room-1", "uid-2") }
        memberVm.leaveRoom()
    }

    @Test
    fun `transferAdminRights closes management sheet on success and shows message on UserNotInRoomException`() = runTest {
        val viewModel = createViewModel()
        viewModel.toggleManagementSheet(true)

        viewModel.transferAdminRights("uid-2")

        assertFalse(viewModel.uiState.value.isManagementSheetOpen)
        coVerify(exactly = 1) { transferAdminRightsUseCase("room-1", "uid-2") }

        coEvery { transferAdminRightsUseCase("room-1", "uid-3") } returns
            BaseResult.Error(RoomException.UserNotInRoomException)
        viewModel.transferAdminRights("uid-3")
        assertEquals("Selected participant is no longer active in the room", viewModel.uiState.value.errorMessage)
        viewModel.leaveRoom()
    }

    @Test
    fun `loadOlderSolves paginates older solves and updates hasMoreHistory`() = runTest {
        val initialBatch = (51..150).map { Solve(it, Scramble("R U $it", null), emptyList()) }
        val olderPage = (1..50).map { Solve(it, Scramble("F D $it", null), emptyList()) }

        coEvery {
            fetchSolvesHistoryUseCase("room-1", beforeSolveNumber = null, limit = RoomViewModel.INITIAL_HISTORY_LIMIT)
        } returns BaseResult.Success(initialBatch)
        coEvery {
            fetchSolvesHistoryUseCase("room-1", beforeSolveNumber = 51, limit = RoomViewModel.HISTORY_PAGE_SIZE)
        } returns BaseResult.Success(olderPage)

        val viewModel = createViewModel()
        assertTrue(viewModel.uiState.value.hasMoreHistory)
        assertEquals(100, viewModel.uiState.value.solves.size)

        viewModel.loadOlderSolves()

        assertEquals(150, viewModel.uiState.value.solves.size)
        assertFalse(viewModel.uiState.value.hasMoreHistory)
        assertFalse(viewModel.uiState.value.isLoadingHistory)
        coVerify(exactly = 1) {
            fetchSolvesHistoryUseCase("room-1", beforeSolveNumber = 51, limit = RoomViewModel.HISTORY_PAGE_SIZE)
        }
        viewModel.leaveRoom()
    }

    @Test
    fun `CONNECTED_ELSEWHERE disconnects cleanly without clearing the other session`() = runTest {
        val viewModel = createViewModel()

        sessionFlow.emit(syncedEvent(RoomSessionEvent.Disconnected(RoomDisconnectReason.CONNECTED_ELSEWHERE)))

        assertEquals(RoomDisconnectReason.CONNECTED_ELSEWHERE, viewModel.uiState.value.disconnectReason)
        coVerify(exactly = 0) { leaveRoomUseCase("room-1") }

        var exited = false
        viewModel.leaveRoom { exited = true }
        assertTrue(exited)
        coVerify(exactly = 0) { leaveRoomUseCase("room-1") }
    }

    @Test
    fun `mid-round joiner not required to ack does not call acknowledgeScrambleUseCase`() = runTest {
        every { userProvider.userUid } returns flowOf("uid-late")
        val viewModel = createViewModel()

        sessionFlow.emit(
            syncedEvent(
                RoomSessionEvent.Active(
                    RoomSession(
                        roomId = "room-1",
                        roomName = "Test Room",
                        event = Event.THREE_BY_THREE,
                        administratorUid = "uid-admin",
                        administratorName = "Admin",
                        currentSolveNumber = 3,
                        currentSolve = Solve(3, Scramble("R U", "<svg/>"), emptyList()),
                        isCurrentRoundReady = true,
                        acknowledgedUsersCount = 1,
                        requiredAckUsersCount = 1,
                        hasCurrentUserAcknowledged = false,
                        isCurrentUserRequiredToAck = false,
                        areAllConnectedUsersFinishedCurrentSolve = false,
                        hasStaleUsers = false,
                        isAdminStaleOrAbsent = false,
                        connectedUsers = listOf(
                            RoomParticipant("uid-admin", "Admin", isAdmin = true),
                            RoomParticipant("uid-late", "Late", isAdmin = false)
                        ),
                        allParticipantNames = mapOf("uid-admin" to "Admin", "uid-late" to "Late"),
                        usersLimit = 10
                    )
                )
            )
        )

        coVerify(exactly = 0) { acknowledgeScrambleUseCase("room-1", any()) }
        viewModel.leaveRoom()
    }

    @Test
    fun `startTimer and stopTimer update uiState runnerState and final time without per-tick uiState spam`() = runTest {
        val viewModel = createViewModel()

        viewModel.startTimer()
        assertEquals(com.kerymov.ui_room.utils.TimerRunnerState.ACTIVE, viewModel.uiState.value.timerState.runnerState)

        viewModel.stopTimer()
        assertEquals(com.kerymov.ui_room.utils.TimerRunnerState.STOPPED, viewModel.uiState.value.timerState.runnerState)
        assertEquals(viewModel.liveTimerMillis.value, viewModel.uiState.value.timerState.timeInMilliseconds)
        viewModel.leaveRoom()
    }

    @Test
    fun `syncStatusUi transitions WaitingForNetwork to Updating to Hidden and sends heartbeat automatically`() = runTest {
        val viewModel = createViewModel()
        val session = RoomSession(
            roomId = "room-1",
            roomName = "Test Room",
            event = Event.THREE_BY_THREE,
            administratorUid = "uid-admin",
            administratorName = "Admin",
            currentSolveNumber = 1,
            currentSolve = Solve(1, Scramble("R U", "<svg/>"), emptyList()),
            isCurrentRoundReady = true,
            acknowledgedUsersCount = 1,
            requiredAckUsersCount = 1,
            hasCurrentUserAcknowledged = true,
            areAllConnectedUsersFinishedCurrentSolve = false,
            hasStaleUsers = false,
            isAdminStaleOrAbsent = false,
            connectedUsers = listOf(RoomParticipant("uid-admin", "Admin", isAdmin = true)),
            allParticipantNames = mapOf("uid-admin" to "Admin"),
            usersLimit = 10
        )

        sessionFlow.emit(
            syncedEvent(
                event = RoomSessionEvent.Active(session),
                status = SyncStatus.Offline(hasCachedData = true),
                hasPendingWrites = true,
                isFromCache = true
            )
        )
        assertEquals(SyncStatusUi.WaitingForNetwork, viewModel.uiState.value.syncStatusUi)

        sessionFlow.emit(
            syncedEvent(
                event = RoomSessionEvent.Active(session),
                status = SyncStatus.Syncing,
                isFromCache = true
            )
        )
        assertEquals(SyncStatusUi.Updating, viewModel.uiState.value.syncStatusUi)
        coVerify(exactly = 1) { sendHeartbeatUseCase("room-1") }

        sessionFlow.emit(syncedEvent(event = RoomSessionEvent.Active(session), status = SyncStatus.Synced))
        assertEquals(SyncStatusUi.Hidden, viewModel.uiState.value.syncStatusUi)

        viewModel.leaveRoom()
    }

    @Test
    fun `joining room offline immediately shows WaitingForNetwork without waiting for transaction timeout and auto-joins online`() = runTest {
        isOnlineFlow.value = false
        coEvery { joinRoomUseCase("room-1") } returns BaseResult.Success(Unit)

        val viewModel = createViewModel()
        assertEquals(SyncStatusUi.WaitingForNetwork, viewModel.uiState.value.syncStatusUi)
        assertEquals(null, viewModel.uiState.value.errorMessage)
        // Must NOT call joinRoomUseCase (runTransaction) while offline
        coVerify(exactly = 0) { joinRoomUseCase("room-1") }

        // Network returns -> automatically joins and starts observing session
        isOnlineFlow.value = true

        coVerify(exactly = 1) { joinRoomUseCase("room-1") }
        coVerify(exactly = 1) { observeRoomSessionUseCase("room-1") }
        viewModel.leaveRoom()
    }

    @Test
    fun `in-flight joinRoom shows Updating immediately and clears on success`() = runTest {
        val joinDeferred = CompletableDeferred<BaseResult<Unit>>()
        coEvery { joinRoomUseCase("room-1") } coAnswers { joinDeferred.await() }

        val viewModel = createViewModel()
        assertEquals(SyncStatusUi.Updating, viewModel.uiState.value.syncStatusUi)

        joinDeferred.complete(BaseResult.Success(Unit))
        coVerify(exactly = 1) { observeRoomSessionUseCase("room-1") }
        viewModel.leaveRoom()
    }

    @Test
    fun `non-connection SyncStatus Error during active session surfaces errorMessage without re-running handleActiveSession`() = runTest {
        val viewModel = createViewModel()
        val session = RoomSession(
            roomId = "room-1",
            roomName = "Test Room",
            event = Event.THREE_BY_THREE,
            administratorUid = "uid-admin",
            administratorName = "Admin",
            currentSolveNumber = 1,
            currentSolve = Solve(1, Scramble("R U", "<svg/>"), emptyList()),
            isCurrentRoundReady = true,
            acknowledgedUsersCount = 1,
            requiredAckUsersCount = 1,
            hasCurrentUserAcknowledged = true,
            areAllConnectedUsersFinishedCurrentSolve = false,
            hasStaleUsers = false,
            isAdminStaleOrAbsent = false,
            connectedUsers = listOf(RoomParticipant("uid-admin", "Admin", isAdmin = true)),
            allParticipantNames = mapOf("uid-admin" to "Admin"),
            usersLimit = 10
        )

        sessionFlow.emit(syncedEvent(event = RoomSessionEvent.Active(session), status = SyncStatus.Synced))
        assertEquals(null, viewModel.uiState.value.errorMessage)

        sessionFlow.emit(
            syncedEvent(
                event = RoomSessionEvent.Active(session),
                status = SyncStatus.Error(
                    exception = RoomException.PermissionDeniedException,
                    hasCachedData = true
                )
            )
        )

        assertEquals(
            "You don't have permission to perform this action",
            viewModel.uiState.value.errorMessage
        )
        assertEquals(SyncStatusUi.Hidden, viewModel.uiState.value.syncStatusUi)
        viewModel.leaveRoom()
    }

    @Test
    fun `pure sync status transitions on unchanged session do not wipe errorMessage or re-trigger side effects`() = runTest {
        val viewModel = createViewModel()
        val session = RoomSession(
            roomId = "room-1",
            roomName = "Test Room",
            event = Event.THREE_BY_THREE,
            administratorUid = "uid-admin",
            administratorName = "Admin",
            currentSolveNumber = 1,
            currentSolve = Solve(1, Scramble("R U", "<svg/>"), emptyList()),
            isCurrentRoundReady = true,
            acknowledgedUsersCount = 1,
            requiredAckUsersCount = 1,
            hasCurrentUserAcknowledged = true,
            areAllConnectedUsersFinishedCurrentSolve = false,
            hasStaleUsers = false,
            isAdminStaleOrAbsent = false,
            connectedUsers = listOf(RoomParticipant("uid-admin", "Admin", isAdmin = true)),
            allParticipantNames = mapOf("uid-admin" to "Admin"),
            usersLimit = 10
        )

        sessionFlow.emit(syncedEvent(event = RoomSessionEvent.Active(session), status = SyncStatus.Synced))
        coVerify(exactly = 1) { prewarmScrambleUseCase(Event.THREE_BY_THREE) }

        // Surface an error message from an action
        coEvery { removeUserUseCase("room-1", "uid-2") } returns
            BaseResult.Error(RoomException.UserNotInRoomException)
        viewModel.removeUser("uid-2")
        assertEquals("User is no longer in the room", viewModel.uiState.value.errorMessage)

        // Sync status transitions with the exact same session must NOT wipe errorMessage or re-run prewarm
        sessionFlow.emit(
            syncedEvent(
                event = RoomSessionEvent.Active(session),
                status = SyncStatus.Offline(hasCachedData = true),
                isFromCache = true
            )
        )
        sessionFlow.emit(
            syncedEvent(
                event = RoomSessionEvent.Active(session),
                status = SyncStatus.Syncing,
                isFromCache = true
            )
        )
        sessionFlow.emit(syncedEvent(event = RoomSessionEvent.Active(session), status = SyncStatus.Synced))

        assertEquals("User is no longer in the room", viewModel.uiState.value.errorMessage)
        coVerify(exactly = 1) { prewarmScrambleUseCase(Event.THREE_BY_THREE) }
        viewModel.leaveRoom()
    }

    @Test
    fun `recovery from WaitingForNetwork while backgrounded or on non-connection Error does not send heartbeat`() = runTest {
        val viewModel = createViewModel()
        val session = RoomSession(
            roomId = "room-1",
            roomName = "Test Room",
            event = Event.THREE_BY_THREE,
            administratorUid = "uid-admin",
            administratorName = "Admin",
            currentSolveNumber = 1,
            currentSolve = Solve(1, Scramble("R U", "<svg/>"), emptyList()),
            isCurrentRoundReady = true,
            acknowledgedUsersCount = 1,
            requiredAckUsersCount = 1,
            hasCurrentUserAcknowledged = true,
            areAllConnectedUsersFinishedCurrentSolve = false,
            hasStaleUsers = false,
            isAdminStaleOrAbsent = false,
            connectedUsers = listOf(RoomParticipant("uid-admin", "Admin", isAdmin = true)),
            allParticipantNames = mapOf("uid-admin" to "Admin"),
            usersLimit = 10
        )

        sessionFlow.emit(
            syncedEvent(
                event = RoomSessionEvent.Active(session),
                status = SyncStatus.Offline(hasCachedData = true),
                isFromCache = true
            )
        )
        assertEquals(SyncStatusUi.WaitingForNetwork, viewModel.uiState.value.syncStatusUi)

        // App goes to background, then network recovers while still backgrounded -> must NOT send heartbeat
        viewModel.onAppBackgrounded()
        sessionFlow.emit(syncedEvent(event = RoomSessionEvent.Active(session), status = SyncStatus.Synced))
        coVerify(exactly = 0) { sendHeartbeatUseCase("room-1") }

        // Return to foreground (sends 1 foreground heartbeat), then go Offline -> Error (Hidden) -> must NOT send extra heartbeat
        viewModel.onAppForegrounded()
        coVerify(exactly = 1) { sendHeartbeatUseCase("room-1") }

        sessionFlow.emit(
            syncedEvent(
                event = RoomSessionEvent.Active(session),
                status = SyncStatus.Offline(hasCachedData = true),
                isFromCache = true
            )
        )
        sessionFlow.emit(
            syncedEvent(
                event = RoomSessionEvent.Active(session),
                status = SyncStatus.Error(
                    exception = RoomException.PermissionDeniedException,
                    hasCachedData = true
                )
            )
        )
        coVerify(exactly = 1) { sendHeartbeatUseCase("room-1") }
        viewModel.leaveRoom()
    }

    @Test
    fun `no Hidden flicker between connectToRoom success and first InitialLoading emission`() = runTest {
        val viewModel = createViewModel()
        // connectToRoom succeeded -> syncStatusUi starts as Updating
        assertEquals(SyncStatusUi.Updating, viewModel.uiState.value.syncStatusUi)

        // First emission from observeRoomSession is InitialLoading -> must remain Updating, NOT flicker to Hidden
        sessionFlow.emit(
            syncedEvent(
                event = null,
                status = SyncStatus.InitialLoading,
                isFromCache = true
            )
        )
        assertEquals(SyncStatusUi.Updating, viewModel.uiState.value.syncStatusUi)

        // Server snapshot arrives -> transitions cleanly to Hidden
        sessionFlow.emit(
            syncedEvent(
                event = RoomSessionEvent.Active(
                    RoomSession(
                        roomId = "room-1",
                        roomName = "Test Room",
                        event = Event.THREE_BY_THREE,
                        administratorUid = "uid-admin",
                        administratorName = "Admin",
                        currentSolveNumber = 1,
                        currentSolve = Solve(1, Scramble("R U", "<svg/>"), emptyList()),
                        isCurrentRoundReady = true,
                        acknowledgedUsersCount = 1,
                        requiredAckUsersCount = 1,
                        hasCurrentUserAcknowledged = true,
                        areAllConnectedUsersFinishedCurrentSolve = false,
                        hasStaleUsers = false,
                        isAdminStaleOrAbsent = false,
                        connectedUsers = listOf(RoomParticipant("uid-admin", "Admin", isAdmin = true)),
                        allParticipantNames = mapOf("uid-admin" to "Admin"),
                        usersLimit = 10
                    )
                ),
                status = SyncStatus.Synced
            )
        )
        assertEquals(SyncStatusUi.Hidden, viewModel.uiState.value.syncStatusUi)
        viewModel.leaveRoom()
    }

    @Test
    fun `admin deleteRoom sets isRoomDeleted, closes management sheet, leaves disconnectReason null, and skips leaveRoomUseCase`() = runTest {
        val viewModel = createViewModel()
        viewModel.toggleManagementSheet(true)
        assertTrue(viewModel.uiState.value.isManagementSheetOpen)

        viewModel.deleteRoom()

        val state = viewModel.uiState.value
        assertTrue(state.isRoomDeleted)
        assertFalse(state.isDeletingRoom)
        assertFalse(state.isManagementSheetOpen)
        assertEquals(null, state.disconnectReason)
        coVerify(exactly = 1) { deleteRoomUseCase("room-1") }
        coVerify(exactly = 0) { leaveRoomUseCase(any()) }
    }

    @Test
    fun `admin deleteRoom suppresses ROOM_DELETED disconnect race while deletion is in flight`() = runTest {
        val deleteDeferred = CompletableDeferred<BaseResult<Unit>>()
        coEvery { deleteRoomUseCase("room-1") } coAnswers { deleteDeferred.await() }

        val viewModel = createViewModel()
        viewModel.toggleManagementSheet(true)
        viewModel.deleteRoom()

        assertTrue(viewModel.uiState.value.isDeletingRoom)
        // Cannot dismiss sheet while deletion is in flight
        viewModel.toggleManagementSheet(false)
        assertTrue(viewModel.uiState.value.isManagementSheetOpen)

        sessionFlow.emit(syncedEvent(RoomSessionEvent.Disconnected(RoomDisconnectReason.ROOM_DELETED)))
        assertEquals(null, viewModel.uiState.value.disconnectReason)

        deleteDeferred.complete(BaseResult.Success(Unit))

        val state = viewModel.uiState.value
        assertTrue(state.isRoomDeleted)
        assertFalse(state.isDeletingRoom)
        assertFalse(state.isManagementSheetOpen)
        assertEquals(null, state.disconnectReason)
        coVerify(exactly = 0) { leaveRoomUseCase(any()) }
    }

    @Test
    fun `non-admin calling deleteRoom does not invoke deleteRoomUseCase`() = runTest {
        val viewModel = createViewModel()
        sessionFlow.emit(
            syncedEvent(
                RoomSessionEvent.Active(
                    RoomSession(
                        roomId = "room-1",
                        roomName = "Test Room",
                        event = Event.THREE_BY_THREE,
                        administratorUid = "uid-other-admin",
                        administratorName = "Other Admin",
                        currentSolveNumber = 1,
                        currentSolve = Solve(1, Scramble("R U", "<svg/>"), emptyList()),
                        isCurrentRoundReady = true,
                        acknowledgedUsersCount = 1,
                        requiredAckUsersCount = 1,
                        hasCurrentUserAcknowledged = true,
                        areAllConnectedUsersFinishedCurrentSolve = false,
                        hasStaleUsers = false,
                        isAdminStaleOrAbsent = false,
                        connectedUsers = listOf(
                            RoomParticipant("uid-other-admin", "Other Admin", isAdmin = true),
                            RoomParticipant("uid-admin", "Admin", isAdmin = false)
                        ),
                        allParticipantNames = mapOf("uid-other-admin" to "Other Admin", "uid-admin" to "Admin"),
                        usersLimit = 10
                    )
                )
            )
        )

        viewModel.deleteRoom()

        assertFalse(viewModel.uiState.value.isDeletingRoom)
        assertFalse(viewModel.uiState.value.isRoomDeleted)
        coVerify(exactly = 0) { deleteRoomUseCase(any()) }
        viewModel.leaveRoom()
    }

    @Test
    fun `deleteRoom fails fast when offline`() = runTest {
        val viewModel = createViewModel()
        viewModel.toggleManagementSheet(true)
        isOnlineFlow.value = false

        viewModel.deleteRoom()

        val state = viewModel.uiState.value
        assertFalse(state.isDeletingRoom)
        assertFalse(state.isManagementSheetOpen)
        assertFalse(state.isRoomDeleted)
        assertEquals("No internet connection", state.errorMessage)
        coVerify(exactly = 0) { deleteRoomUseCase(any()) }
        viewModel.leaveRoom()
    }

    @Test
    fun `deleteRoom surfaces error and closes management sheet on failure`() = runTest {
        coEvery { deleteRoomUseCase("room-1") } returns BaseResult.Error(RoomException.NotRoomAdminException)
        val viewModel = createViewModel()
        viewModel.toggleManagementSheet(true)

        viewModel.deleteRoom()

        val state = viewModel.uiState.value
        assertFalse(state.isDeletingRoom)
        assertFalse(state.isManagementSheetOpen)
        assertFalse(state.isRoomDeleted)
        assertEquals("Only the room administrator can perform this action", state.errorMessage)
        viewModel.leaveRoom()
    }

    @Test
    fun `deleteRoom returning RoomNotFoundException disconnects with ROOM_DELETED`() = runTest {
        coEvery { deleteRoomUseCase("room-1") } returns BaseResult.Error(RoomException.RoomNotFoundException)
        val viewModel = createViewModel()
        viewModel.toggleManagementSheet(true)

        viewModel.deleteRoom()

        val state = viewModel.uiState.value
        assertEquals(RoomDisconnectReason.ROOM_DELETED, state.disconnectReason)
        assertFalse(state.isDeletingRoom)
        assertFalse(state.isManagementSheetOpen)
        assertFalse(state.isRoomDeleted)
        assertEquals(null, state.errorMessage)
        viewModel.leaveRoom()
    }

    @Test
    fun `deleteRoom returning UserNotInRoomException disconnects with SESSION_EXPIRED`() = runTest {
        coEvery { deleteRoomUseCase("room-1") } returns BaseResult.Error(RoomException.UserNotInRoomException)
        val viewModel = createViewModel()
        viewModel.toggleManagementSheet(true)

        viewModel.deleteRoom()

        val state = viewModel.uiState.value
        assertEquals(RoomDisconnectReason.SESSION_EXPIRED, state.disconnectReason)
        assertFalse(state.isDeletingRoom)
        assertFalse(state.isManagementSheetOpen)
        assertFalse(state.isRoomDeleted)
        assertEquals(null, state.errorMessage)
        viewModel.leaveRoom()
    }

    @Test
    fun `deleteRoom error after concurrent ROOM_DELETED emission disconnects with ROOM_DELETED and no stale error`() = runTest {
        val deleteDeferred = CompletableDeferred<BaseResult<Unit>>()
        coEvery { deleteRoomUseCase("room-1") } coAnswers { deleteDeferred.await() }

        val viewModel = createViewModel()
        viewModel.toggleManagementSheet(true)
        viewModel.deleteRoom()

        sessionFlow.emit(syncedEvent(RoomSessionEvent.Disconnected(RoomDisconnectReason.ROOM_DELETED)))
        assertEquals(null, viewModel.uiState.value.disconnectReason)

        deleteDeferred.complete(BaseResult.Error(RoomException.PermissionDeniedException))

        val state = viewModel.uiState.value
        assertEquals(RoomDisconnectReason.ROOM_DELETED, state.disconnectReason)
        assertFalse(state.isDeletingRoom)
        assertFalse(state.isManagementSheetOpen)
        assertFalse(state.isRoomDeleted)
        assertEquals(null, state.errorMessage)
        viewModel.leaveRoom()
    }

    @Test
    fun `deleteRoom does not invoke deleteRoomUseCase before join completes`() = runTest {
        val joinDeferred = CompletableDeferred<BaseResult<Unit>>()
        coEvery { joinRoomUseCase("room-1") } coAnswers { joinDeferred.await() }

        val viewModel = createViewModel()
        viewModel.deleteRoom()

        assertFalse(viewModel.uiState.value.isDeletingRoom)
        assertFalse(viewModel.uiState.value.isRoomDeleted)
        coVerify(exactly = 0) { deleteRoomUseCase(any()) }

        viewModel.leaveRoom()
        joinDeferred.complete(BaseResult.Success(Unit))
    }

    @Test
    fun `other admin actions are ignored while deleteRoom is in flight`() = runTest {
        val deleteDeferred = CompletableDeferred<BaseResult<Unit>>()
        coEvery { deleteRoomUseCase("room-1") } coAnswers { deleteDeferred.await() }

        val viewModel = createViewModel()
        viewModel.deleteRoom()

        viewModel.forceNewRound()
        viewModel.removeUser("uid-2")
        viewModel.transferAdminRights("uid-2")

        coVerify(exactly = 0) { forceNewRoundUseCase(any(), any()) }
        coVerify(exactly = 0) { removeUserUseCase(any(), any()) }
        coVerify(exactly = 0) { transferAdminRightsUseCase(any(), any()) }

        deleteDeferred.complete(BaseResult.Success(Unit))
    }
}
