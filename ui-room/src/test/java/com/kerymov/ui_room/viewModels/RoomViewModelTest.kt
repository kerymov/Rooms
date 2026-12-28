package com.kerymov.ui_room.viewModels

import com.kerymov.domain_common_speedcubing.models.Event
import com.kerymov.domain_common_speedcubing.models.Penalty
import com.kerymov.domain_common_speedcubing.models.Scramble
import com.kerymov.domain_common_speedcubing.models.Solve
import com.kerymov.domain_core.user.UserProvider
import com.kerymov.domain_core.utils.BaseResult
import com.kerymov.domain_room.exceptions.RoomException
import com.kerymov.domain_room.models.NewSolveResult
import com.kerymov.domain_room.models.RoomDisconnectReason
import com.kerymov.domain_room.models.RoomParticipant
import com.kerymov.domain_room.models.RoomSession
import com.kerymov.domain_room.models.RoomSessionEvent
import com.kerymov.domain_room.useCases.AcknowledgeScrambleUseCase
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
import com.kerymov.ui_room.models.RoomDetailsUi
import com.kerymov.ui_room.models.SettingsUi
import com.kerymov.ui_room.utils.TimerRunner
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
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
    private lateinit var prewarmScrambleUseCase: PrewarmScrambleUseCase

    private lateinit var sessionFlow: MutableSharedFlow<BaseResult<RoomSessionEvent>>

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
        prewarmScrambleUseCase = mockk(relaxed = true)

        sessionFlow = MutableSharedFlow(replay = 1)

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
        prewarmScrambleUseCase = prewarmScrambleUseCase,
        ioDispatcher = testDispatcher
    )

    @Test
    fun `typing mode applies PLUS_TWO penalty and submits exact time without resetting to zero`() = runTest {
        val viewModel = createViewModel()
        val solve1 = Solve(1, Scramble("R U R' U'", "<svg/>"), emptyList())
        sessionFlow.emit(
            BaseResult.Success(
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
            BaseResult.Success(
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
        sessionFlow.emit(BaseResult.Success(RoomSessionEvent.Active(activeAdminSession)))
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
        sessionFlow.emit(BaseResult.Success(RoomSessionEvent.Active(staleAdminSession)))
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
            ),
            allParticipantNames = mapOf("u1" to "Alice", "u2" to "DisconnectedBob", "u-ghost" to "")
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

        sessionFlow.emit(BaseResult.Success(RoomSessionEvent.Active(baseSession)))

        coEvery { fetchSolvesHistoryUseCase("room-1", beforeSolveNumber = 2, limit = 2) } returns
            BaseResult.Success(listOf(finalizedRound1))

        sessionFlow.emit(
            BaseResult.Success(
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
            BaseResult.Success(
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
}
