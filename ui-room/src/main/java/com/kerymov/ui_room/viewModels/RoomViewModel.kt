package com.kerymov.ui_room.viewModels

import android.os.SystemClock
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kerymov.domain_common_speedcubing.models.Penalty
import com.kerymov.domain_common_speedcubing.utils.PenaltyManager
import com.kerymov.domain_core.exceptions.AppException
import com.kerymov.domain_core.exceptions.CommonException
import com.kerymov.domain_core.sync.NetworkMonitor
import com.kerymov.domain_core.sync.SyncStateCombiner
import com.kerymov.domain_core.sync.SyncStatus
import com.kerymov.domain_core.user.UserProvider
import com.kerymov.domain_core.utils.BaseResult
import com.kerymov.domain_core.utils.coroutines.ApplicationScope
import com.kerymov.domain_core.utils.coroutines.IoDispatcher
import com.kerymov.domain_room.exceptions.RoomException
import com.kerymov.domain_room.models.RoomDisconnectReason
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
import com.kerymov.ui_common_speedcubing.mappers.mapToDomainModel
import com.kerymov.ui_common_speedcubing.mappers.mapToUiModel
import com.kerymov.ui_common_speedcubing.models.PenaltyUi
import com.kerymov.ui_common_speedcubing.models.SolveUi
import com.kerymov.ui_common_speedcubing.utils.TimerPenaltyManager
import com.kerymov.ui_core.models.SyncStatusUi
import com.kerymov.ui_core.models.mappers.toUiModel
import com.kerymov.ui_room.mappers.mapToDomainModel
import com.kerymov.ui_room.mappers.mapToUiModel
import com.kerymov.ui_room.models.NewSolveResultUi
import com.kerymov.ui_room.models.RoomDetailsUi
import com.kerymov.ui_room.models.RoomParticipantUi
import com.kerymov.ui_room.utils.MAX_TIME_LENGTH
import com.kerymov.ui_room.utils.TimerRunner
import com.kerymov.ui_room.utils.TimerRunnerState
import com.kerymov.ui_room.utils.formatRawStringTimeToMills
import com.kerymov.ui_room.utils.formatStringTimeToStopwatchPattern
import com.kerymov.ui_room.utils.formatTimeFromMills
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

@Immutable
enum class TimerMode(val label: String) {
    TIMER("Timer"),
    TYPING("Typing")
}

@Immutable
sealed interface TimerState {
    val timeInMilliseconds: Long
    val penalty: PenaltyUi
}

@Immutable
data class Timer(
    override val timeInMilliseconds: Long = 0L,
    override val penalty: PenaltyUi = PenaltyUi.NO_PENALTY,
    val formattedTime: String = timeInMilliseconds.formatTimeFromMills(),
    val runnerState: TimerRunnerState = TimerRunnerState.IDLE
) : TimerState, PenaltyManager by TimerPenaltyManager() {

    fun setPenalty(newPenalty: PenaltyUi): Timer {
        val timeWithPenalty = updateTimeWithPenalty(
            time = timeInMilliseconds,
            currentPenalty = penalty.mapToDomainModel(),
            newPenalty = newPenalty.mapToDomainModel()
        )

        return this.copy(
            timeInMilliseconds = timeWithPenalty,
            formattedTime = timeWithPenalty.formatTimeFromMills(),
            penalty = newPenalty,
        )
    }
}

@Immutable
data class Typing(
    val inputTimeText: String = "",
    val isInEditingMode: Boolean = false,
    override val penalty: PenaltyUi = PenaltyUi.NO_PENALTY,
) : TimerState, PenaltyManager by TimerPenaltyManager() {

    private val rawTimeInMilliseconds: Long
        get() = inputTimeText.formatRawStringTimeToMills()

    override val timeInMilliseconds: Long
        get() = updateTimeWithPenalty(
            time = rawTimeInMilliseconds,
            currentPenalty = Penalty.NO_PENALTY,
            newPenalty = penalty.mapToDomainModel()
        )

    val formattedTime: String
        get() = when {
            isInEditingMode -> inputTimeText.formatStringTimeToStopwatchPattern()
            penalty == PenaltyUi.PLUS_TWO && inputTimeText.isNotBlank() -> timeInMilliseconds.formatTimeFromMills()
            else -> inputTimeText.formatStringTimeToStopwatchPattern()
        }

    fun toggleEditing(isEditing: Boolean): Typing {
        return this.copy(isInEditingMode = isEditing)
    }

    fun setPenalty(penalty: PenaltyUi): Typing {
        return this.copy(penalty = penalty)
    }
}

@Immutable
enum class WaitingStatus {
    NONE,
    LOADING_SCRAMBLE,
    SYNCING_SCRAMBLE,
    WAITING_FOR_OTHERS
}

@Immutable
data class RoomUiState(
    val roomDetails: RoomDetailsUi,
    val currentUserUid: String = "",
    val administratorUid: String = roomDetails.administratorUid,
    val administratorName: String = roomDetails.administratorName,
    val currentSolve: SolveUi? = null,
    val timerMode: TimerMode = TimerMode.TIMER,
    val timerState: Timer = Timer(),
    val typingState: Typing = Typing(),
    val isWaitingForNewScramble: Boolean = true,
    val waitingStatus: WaitingStatus = WaitingStatus.LOADING_SCRAMBLE,
    val isCurrentRoundReady: Boolean = false,
    val acknowledgedUsersCount: Int = 0,
    val requiredAckUsersCount: Int = 0,
    val isActionButtonsVisible: Boolean = false,
    val isExitConfirmationDialogShown: Boolean = false,
    val isResultsSheetOpen: Boolean = false,
    val isManagementSheetOpen: Boolean = false,
    val isForcingNewRound: Boolean = false,
    val isDeletingRoom: Boolean = false,
    val isRoomDeleted: Boolean = false,
    val isSubmittingResult: Boolean = false,
    val isReconnecting: Boolean = false,
    val syncStatusUi: SyncStatusUi = SyncStatusUi.Hidden,
    val hasMoreHistory: Boolean = false,
    val isLoadingHistory: Boolean = false,
    val connectedParticipants: List<RoomParticipantUi> = emptyList(),
    val solves: List<SolveUi> = emptyList(),
    val disconnectReason: RoomDisconnectReason? = null,
    val errorMessage: String? = null
) {
    val isCurrentUserAdmin: Boolean
        get() = disconnectReason == null && currentUserUid.isNotBlank() && currentUserUid == administratorUid

    val users: List<String>
        get() = connectedParticipants.map { it.username }

    val resultsParticipants: List<Pair<String, String>>
        get() = connectedParticipants
            .filter { it.uid.isNotBlank() && it.username.isNotBlank() }
            .map { it.uid to it.username.trim() }
}

@HiltViewModel(assistedFactory = RoomViewModel.Factory::class)
class RoomViewModel @AssistedInject constructor(
    @Assisted private val roomDetails: RoomDetailsUi,
    private val timerRunner: TimerRunner,
    private val userProvider: UserProvider,
    private val joinRoomUseCase: JoinRoomUseCase,
    private val leaveRoomUseCase: LeaveRoomUseCase,
    private val observeRoomSessionUseCase: ObserveRoomSessionUseCase,
    private val fetchSolvesHistoryUseCase: FetchSolvesHistoryUseCase,
    private val sendSolveResultUseCase: SendSolveResultUseCase,
    private val sendHeartbeatUseCase: SendHeartbeatUseCase,
    private val pruneStaleUsersUseCase: PruneStaleUsersUseCase,
    private val publishNextRoundUseCase: PublishNextRoundUseCase,
    private val acknowledgeScrambleUseCase: AcknowledgeScrambleUseCase,
    private val forceNewRoundUseCase: ForceNewRoundUseCase,
    private val removeUserUseCase: RemoveUserUseCase,
    private val transferAdminRightsUseCase: TransferAdminRightsUseCase,
    private val deleteRoomUseCase: DeleteRoomUseCase,
    private val prewarmScrambleUseCase: PrewarmScrambleUseCase,
    private val networkMonitor: NetworkMonitor,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @ApplicationScope private val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + ioDispatcher),
) : ViewModel() {

    private val _uiState = MutableStateFlow(RoomUiState(roomDetails))
    val uiState: StateFlow<RoomUiState> = _uiState.asStateFlow()

    val liveTimerMillis: StateFlow<Long> = timerRunner.timeInMillsFlow

    private val hasExitedRoom = AtomicBoolean(false)
    private val hasInitiatedJoin = AtomicBoolean(false)
    private val isConnectedToRoom = AtomicBoolean(false)
    private val isInBackground = AtomicBoolean(false)
    private val isInitialHistoryLoaded = AtomicBoolean(false)
    private val isLoadingInitialHistory = AtomicBoolean(false)
    private val isDeletingRoomFlag = AtomicBoolean(false)
    private val pendingRoomDeletedWhileDeleting = AtomicBoolean(false)
    private val solvesByNumber = LinkedHashMap<Int, SolveUi>()
    private val acknowledgedSolveNumbers = ConcurrentHashMap.newKeySet<Int>()

    @Volatile
    private var latestSession: RoomSession? = null
    @Volatile
    private var lastSeenSolveNumber: Int = 0
    @Volatile
    private var publishingForExpectedSolveNumber: Int? = null
    @Volatile
    private var lastPruneAttemptMillis: Long = 0L
    @Volatile
    private var backgroundedAtRealtimeMs: Long = 0L

    internal var elapsedRealtimeProvider: () -> Long = { SystemClock.elapsedRealtime() }

    private val jobLock = Any()
    private var timerJob: Job? = null
    private var connectJob: Job? = null
    private var observeSessionJob: Job? = null
    private var autoReconnectJoinJob: Job? = null
    private var heartbeatJob: Job? = null
    private var pruningJob: Job? = null
    private var backgroundDisconnectJob: Job? = null

    init {
        initUiState()
        getTimerRunnerState()
        connectToRoom()
    }

    private fun initUiState() {
        roomDetails.solves.forEach { solve ->
            solvesByNumber[solve.solveNumber] = solve
        }
        _uiState.update { state ->
            state.copy(
                solves = sortedSolves(),
                currentSolve = roomDetails.solves.lastOrNull(),
                isWaitingForNewScramble = true,
                waitingStatus = WaitingStatus.LOADING_SCRAMBLE
            )
        }
    }

    private fun connectToRoom() {
        if (hasExitedRoom.get()) return
        val jobToStart = synchronized(jobLock) {
            connectJob?.cancel()
            val newJob = viewModelScope.launch(ioDispatcher, start = CoroutineStart.LAZY) {
                val uid = userProvider.userUid.firstOrNull().orEmpty()
                _uiState.update { it.copy(currentUserUid = uid) }

                if (hasExitedRoom.get()) return@launch

                // Fail fast when offline instead of waiting ~8-10s for Firestore's runTransaction timeout.
                if (!networkMonitor.isOnline.first()) {
                    _uiState.update {
                        it.copy(
                            syncStatusUi = SyncStatusUi.WaitingForNetwork,
                            errorMessage = null
                        )
                    }
                    scheduleAutoReconnectJoin()
                    return@launch
                }

                hasInitiatedJoin.set(true)
                _uiState.update {
                    it.copy(
                        syncStatusUi = SyncStatusUi.Updating,
                        errorMessage = null
                    )
                }

                val joinNetworkWatcher = launch {
                    val stallFallbackJob = launch {
                        delay(SyncStateCombiner.DEFAULT_CACHE_SYNC_TIMEOUT_MS)
                        if (!isConnectedToRoom.get() && !hasExitedRoom.get()) {
                            _uiState.update { it.copy(syncStatusUi = SyncStatusUi.WaitingForNetwork) }
                        }
                    }
                    try {
                        networkMonitor.isOnline
                            .distinctUntilChanged()
                            .collectLatest { online ->
                                if (!online) {
                                    delay(SyncStateCombiner.DEFAULT_OFFLINE_DEBOUNCE_MS)
                                    if (!isConnectedToRoom.get() && !hasExitedRoom.get()) {
                                        _uiState.update { it.copy(syncStatusUi = SyncStatusUi.WaitingForNetwork) }
                                    }
                                } else if (!isConnectedToRoom.get() && !hasExitedRoom.get()) {
                                    _uiState.update { it.copy(syncStatusUi = SyncStatusUi.Updating) }
                                }
                            }
                    } finally {
                        stallFallbackJob.cancel()
                    }
                }

                val joinResult = try {
                    joinRoomUseCase(roomDetails.id)
                } finally {
                    joinNetworkWatcher.cancel()
                }

                when (joinResult) {
                    is BaseResult.Success -> {
                        if (hasExitedRoom.get()) {
                            hasInitiatedJoin.set(false)
                            launchLeaveRoomOnAppScope()
                            return@launch
                        }
                        isConnectedToRoom.set(true)
                        loadInitialHistory()
                        startObservingRoomSession()
                        if (isInBackground.get()) {
                            handleJoinedWhileInBackground()
                        } else {
                            startHeartbeatLoop()
                            startStaleUserPruningLoop()
                        }
                    }

                    is BaseResult.Error -> {
                        hasInitiatedJoin.set(false)
                        if (joinResult.exception is CommonException.ConnectionException) {
                            _uiState.update {
                                it.copy(
                                    syncStatusUi = SyncStatusUi.WaitingForNetwork,
                                    errorMessage = null
                                )
                            }
                            scheduleAutoReconnectJoin()
                        } else {
                            _uiState.update {
                                it.copy(
                                    syncStatusUi = SyncStatusUi.Hidden,
                                    errorMessage = joinResult.exception.toUserMessage("Failed to join room")
                                )
                            }
                        }
                    }
                }
            }
            connectJob = newJob
            newJob
        }
        jobToStart.start()
    }

    fun reconnect() {
        if (hasExitedRoom.get() || _uiState.value.isReconnecting) return

        val jobToStart = synchronized(jobLock) {
            connectJob?.cancel()
            connectJob = null
            autoReconnectJoinJob?.cancel()
            autoReconnectJoinJob = null

            _uiState.update { it.copy(isReconnecting = true, errorMessage = null) }
            hasInitiatedJoin.set(true)

            val newJob = viewModelScope.launch(ioDispatcher, start = CoroutineStart.LAZY) {
                val uid = userProvider.userUid.firstOrNull().orEmpty()
                if (hasExitedRoom.get()) {
                    if (hasInitiatedJoin.compareAndSet(true, false)) {
                        launchLeaveRoomOnAppScope()
                    }
                    return@launch
                }

                when (val joinResult = joinRoomUseCase(roomDetails.id)) {
                    is BaseResult.Success -> {
                        if (hasExitedRoom.get()) {
                            hasInitiatedJoin.set(false)
                            launchLeaveRoomOnAppScope()
                            return@launch
                        }
                        latestSession = null
                        lastSeenSolveNumber = 0
                        publishingForExpectedSolveNumber = null
                        acknowledgedSolveNumbers.clear()
                        isInitialHistoryLoaded.set(false)
                        isConnectedToRoom.set(true)
                        _uiState.update { state ->
                            state.copy(
                                currentUserUid = uid.ifBlank { state.currentUserUid },
                                disconnectReason = null,
                                isReconnecting = false,
                                errorMessage = null
                            )
                        }
                        resetTimerAndTypingStates()
                        if (_uiState.value.timerMode == TimerMode.TIMER) {
                            getTimerRunnerState()
                        }
                        loadInitialHistory()
                        startObservingRoomSession()
                        if (isInBackground.get()) {
                            handleJoinedWhileInBackground()
                        } else {
                            startHeartbeatLoop()
                            startStaleUserPruningLoop()
                        }
                    }

                    is BaseResult.Error -> {
                        hasInitiatedJoin.set(false)
                        _uiState.update { state ->
                            state.copy(
                                isReconnecting = false,
                                errorMessage = joinResult.exception.toUserMessage("Failed to reconnect")
                            )
                        }
                    }
                }
            }
            connectJob = newJob
            newJob
        }
        jobToStart.start()
    }

    private fun loadInitialHistory() {
        if (!isLoadingInitialHistory.compareAndSet(false, true)) return
        viewModelScope.launch(ioDispatcher) {
            try {
                when (val result = fetchSolvesHistoryUseCase(roomDetails.id, beforeSolveNumber = null, limit = INITIAL_HISTORY_LIMIT)) {
                    is BaseResult.Success -> {
                        isInitialHistoryLoaded.set(true)
                        val fetched = result.data.map { it.mapToUiModel() }
                        synchronized(solvesByNumber) {
                            fetched.forEach { solve ->
                                val existing = solvesByNumber[solve.solveNumber]
                                solvesByNumber[solve.solveNumber] = if (existing?.scramble?.imageSvg != null && solve.scramble.imageSvg == null) {
                                    solve.copy(scramble = solve.scramble.copy(imageSvg = existing.scramble.imageSvg))
                                } else {
                                    solve
                                }
                            }
                        }
                        val oldestSolveNumber = fetched.minOfOrNull { it.solveNumber } ?: 1
                        _uiState.update { state ->
                            state.copy(
                                solves = sortedSolves(),
                                hasMoreHistory = fetched.size >= INITIAL_HISTORY_LIMIT && oldestSolveNumber > 1
                            )
                        }
                    }

                    is BaseResult.Error -> Unit
                }
            } finally {
                isLoadingInitialHistory.set(false)
            }
        }
    }

    fun loadOlderSolves() {
        val currentState = _uiState.value
        if (currentState.isLoadingHistory || !currentState.hasMoreHistory) return

        val oldestLoaded = synchronized(solvesByNumber) {
            solvesByNumber.keys.minOrNull()
        } ?: return

        if (oldestLoaded <= 1) {
            _uiState.update { it.copy(hasMoreHistory = false) }
            return
        }

        _uiState.update { it.copy(isLoadingHistory = true) }
        viewModelScope.launch(ioDispatcher) {
            when (
                val result = fetchSolvesHistoryUseCase(
                    roomId = roomDetails.id,
                    beforeSolveNumber = oldestLoaded,
                    limit = HISTORY_PAGE_SIZE
                )
            ) {
                is BaseResult.Success -> {
                    val fetched = result.data.map { it.mapToUiModel() }
                    synchronized(solvesByNumber) {
                        fetched.forEach { solve ->
                            solvesByNumber.putIfAbsent(solve.solveNumber, solve)
                        }
                    }
                    val newOldest = synchronized(solvesByNumber) { solvesByNumber.keys.minOrNull() } ?: 1
                    _uiState.update { state ->
                        state.copy(
                            solves = sortedSolves(),
                            hasMoreHistory = fetched.size >= HISTORY_PAGE_SIZE && newOldest > 1,
                            isLoadingHistory = false
                        )
                    }
                }

                is BaseResult.Error -> {
                    _uiState.update { state ->
                        state.copy(
                            isLoadingHistory = false,
                            errorMessage = result.exception.toUserMessage("Failed to load older solves")
                        )
                    }
                }
            }
        }
    }

    private fun scheduleAutoReconnectJoin() {
        val jobToStart = synchronized(jobLock) {
            if (autoReconnectJoinJob?.isActive == true) return
            val newJob = viewModelScope.launch(ioDispatcher, start = CoroutineStart.LAZY) {
                val currentlyOnline = networkMonitor.isOnline.first()
                if (currentlyOnline) {
                    delay(AUTO_RECONNECT_ONLINE_RETRY_DELAY_MS)
                } else {
                    networkMonitor.isOnline.first { it }
                }
                synchronized(jobLock) {
                    if (autoReconnectJoinJob === coroutineContext[Job]) {
                        autoReconnectJoinJob = null
                    }
                }
                if (hasExitedRoom.get() || isConnectedToRoom.get() || _uiState.value.disconnectReason != null) {
                    return@launch
                }
                _uiState.update { it.copy(syncStatusUi = SyncStatusUi.Updating) }
                connectToRoom()
            }
            autoReconnectJoinJob = newJob
            newJob
        }
        jobToStart.start()
    }

    private fun startObservingRoomSession() {
        synchronized(jobLock) {
            observeSessionJob?.cancel()
            observeSessionJob = viewModelScope.launch(ioDispatcher) {
                observeRoomSessionUseCase(roomDetails.id).collect { syncedData ->
                    val status = syncedData.syncState.status
                    val previousSyncStatus = _uiState.value.syncStatusUi
                    val nextSyncStatusUi = when {
                        _uiState.value.disconnectReason != null -> SyncStatusUi.Hidden
                        status is SyncStatus.InitialLoading &&
                            latestSession == null &&
                            previousSyncStatus is SyncStatusUi.Updating -> SyncStatusUi.Updating
                        else -> syncedData.syncState.toUiModel()
                    }

                    _uiState.update { state ->
                        state.copy(syncStatusUi = nextSyncStatusUi)
                    }

                    // Automatically send a fresh heartbeat when recovering from WaitingForNetwork
                    // while foregrounded and receiving a live sync/synced status.
                    if (previousSyncStatus is SyncStatusUi.WaitingForNetwork &&
                        nextSyncStatusUi !is SyncStatusUi.WaitingForNetwork &&
                        (status is SyncStatus.Syncing || status is SyncStatus.Synced) &&
                        !isInBackground.get() &&
                        isConnectedToRoom.get() &&
                        !hasExitedRoom.get() &&
                        _uiState.value.disconnectReason == null
                    ) {
                        viewModelScope.launch(ioDispatcher) { sendHeartbeatAndHandleResult() }
                    }

                    if (status is SyncStatus.Error) {
                        if (status.exception !is CommonException.ConnectionException) {
                            _uiState.update {
                                it.copy(
                                    errorMessage = status.exception.toUserMessage("Connection error")
                                )
                            }
                        }
                        return@collect
                    }

                    when (val event = syncedData.data) {
                        is RoomSessionEvent.Active -> {
                            if (event.session != latestSession) {
                                handleActiveSession(event.session)
                            }
                        }
                        is RoomSessionEvent.Disconnected -> handleDisconnected(event.reason)
                        null -> Unit
                    }
                }
            }
        }
    }

    private fun handleActiveSession(session: RoomSession) {
        if (!isConnectedToRoom.get() || _uiState.value.disconnectReason != null) return

        latestSession = session
        val currentUid = _uiState.value.currentUserUid
        val isAdmin = currentUid.isNotBlank() && currentUid == session.administratorUid

        val currentSolveUi = session.currentSolve?.mapToUiModel()
        if (currentSolveUi != null) {
            synchronized(solvesByNumber) {
                solvesByNumber[currentSolveUi.solveNumber] = currentSolveUi
            }
        }

        val previousSolveNumber = lastSeenSolveNumber
        val isNewRound = session.currentSolveNumber > 0 && session.currentSolveNumber != lastSeenSolveNumber
        if (isNewRound) {
            lastSeenSolveNumber = session.currentSolveNumber
            publishingForExpectedSolveNumber = null
            resetTimerAndTypingStates()
            if (_uiState.value.timerMode == TimerMode.TIMER) {
                getTimerRunnerState()
            }
            // Fetch the finalized previous round only when another participant's result may have been missed
            if (previousSolveNumber > 0 && shouldRefreshPreviousSolve(previousSolveNumber, session)) {
                refreshFinalizedPreviousSolve(currentSolveNumber = session.currentSolveNumber)
            }
        }

        if (currentSolveUi != null && session.isCurrentUserRequiredToAck && !session.hasCurrentUserAcknowledged) {
            val solveNum = currentSolveUi.solveNumber
            if (acknowledgedSolveNumbers.add(solveNum)) {
                viewModelScope.launch(ioDispatcher) {
                    val ackResult = acknowledgeScrambleUseCase(roomDetails.id, solveNum)
                    if (ackResult is BaseResult.Error) {
                        acknowledgedSolveNumbers.remove(solveNum)
                    }
                }
            }
        }

        if (isAdmin) {
            val shouldPublishNextRound = session.currentSolveNumber == 0 ||
                session.areAllConnectedUsersFinishedCurrentSolve

            if (shouldPublishNextRound && publishingForExpectedSolveNumber != session.currentSolveNumber) {
                val expectedSolveNumber = session.currentSolveNumber
                publishingForExpectedSolveNumber = expectedSolveNumber
                viewModelScope.launch(ioDispatcher) {
                    when (publishNextRoundUseCase(roomDetails.id, expectedSolveNumber, session.event)) {
                        is BaseResult.Success -> {
                            launch { prewarmScrambleUseCase(session.event) }
                        }

                        is BaseResult.Error -> {
                            if (publishingForExpectedSolveNumber == expectedSolveNumber) {
                                publishingForExpectedSolveNumber = null
                            }
                        }
                    }
                }
            } else if (session.currentSolveNumber > 0) {
                viewModelScope.launch(ioDispatcher) {
                    prewarmScrambleUseCase(session.event)
                }
            }
        }

        val hasCurrentUserSolvedCurrentRound = currentSolveUi?.results?.any { result ->
            currentUid.isNotBlank() && result.userUid == currentUid
        } == true
        val isSubmittingForCurrentRound = _uiState.value.isSubmittingResult && !isNewRound

        val waitingStatus = when {
            currentSolveUi == null -> WaitingStatus.LOADING_SCRAMBLE
            !session.isCurrentRoundReady -> WaitingStatus.SYNCING_SCRAMBLE
            hasCurrentUserSolvedCurrentRound || isSubmittingForCurrentRound -> WaitingStatus.WAITING_FOR_OTHERS
            else -> WaitingStatus.NONE
        }

        val validParticipants = session.connectedUsers
            .filter { it.uid.isNotBlank() && it.username.isNotBlank() }
            .map { it.mapToUiModel() }

        _uiState.update { state ->
            state.copy(
                administratorUid = session.administratorUid,
                administratorName = session.administratorName,
                currentSolve = currentSolveUi,
                isCurrentRoundReady = session.isCurrentRoundReady,
                acknowledgedUsersCount = session.acknowledgedUsersCount,
                requiredAckUsersCount = session.requiredAckUsersCount,
                isWaitingForNewScramble = waitingStatus != WaitingStatus.NONE,
                waitingStatus = waitingStatus,
                connectedParticipants = validParticipants,
                solves = sortedSolves(),
                isManagementSheetOpen = state.isManagementSheetOpen && isAdmin,
                isActionButtonsVisible = if (isNewRound) false else state.isActionButtonsVisible,
                errorMessage = null
            )
        }
    }

    private fun handleDisconnected(reason: RoomDisconnectReason) {
        if (hasExitedRoom.get()) return
        if (reason == RoomDisconnectReason.ROOM_DELETED && isDeletingRoomFlag.get()) {
            pendingRoomDeletedWhileDeleting.set(true)
            return
        }

        val wasConnected = isConnectedToRoom.compareAndSet(true, false)
        hasInitiatedJoin.set(false)
        stopBackgroundLoops()
        cancelTimerJob()
        timerRunner.stop()
        _uiState.update { state ->
            state.copy(
                disconnectReason = reason,
                isReconnecting = false,
                isDeletingRoom = false,
                syncStatusUi = SyncStatusUi.Hidden,
                isManagementSheetOpen = false,
                isResultsSheetOpen = false,
                isExitConfirmationDialogShown = false,
                isActionButtonsVisible = false,
                typingState = state.typingState.toggleEditing(false),
                errorMessage = null
            )
        }

        if (wasConnected &&
            (reason == RoomDisconnectReason.KICKED_BY_ADMIN || reason == RoomDisconnectReason.ROOM_DELETED)
        ) {
            launchLeaveRoomOnAppScope()
        }
    }

    private fun startHeartbeatLoop() {
        synchronized(jobLock) {
            heartbeatJob?.cancel()
            heartbeatJob = viewModelScope.launch(ioDispatcher) {
                while (isActive && isConnectedToRoom.get() && !hasExitedRoom.get()) {
                    delay(HEARTBEAT_INTERVAL_MS)
                    if (isConnectedToRoom.get() && !hasExitedRoom.get()) {
                        sendHeartbeatAndHandleResult()
                    }
                }
            }
        }
    }

    private suspend fun sendHeartbeatAndHandleResult() {
        when (val result = sendHeartbeatUseCase(roomDetails.id)) {
            is BaseResult.Success -> Unit
            is BaseResult.Error -> {
                when (result.exception) {
                    RoomException.UserNotInRoomException -> handleDisconnected(RoomDisconnectReason.SESSION_EXPIRED)
                    RoomException.RoomNotFoundException -> handleDisconnected(RoomDisconnectReason.ROOM_DELETED)
                    else -> Unit
                }
            }
        }
    }

    private fun startStaleUserPruningLoop() {
        synchronized(jobLock) {
            pruningJob?.cancel()
            pruningJob = viewModelScope.launch(ioDispatcher) {
                while (isActive && isConnectedToRoom.get() && !hasExitedRoom.get()) {
                    delay(STALE_PRUNE_CHECK_INTERVAL_MS)
                    tryPruneStaleUsersIfResponsible()
                }
            }
        }
    }

    internal suspend fun tryPruneStaleUsersIfResponsible(nowMillis: Long = System.currentTimeMillis()) {
        if (!isConnectedToRoom.get() || _uiState.value.disconnectReason != null) return

        val session = latestSession ?: return
        if (!session.hasStaleUsers && !session.isAdminStaleOrAbsent) return
        if (nowMillis - lastPruneAttemptMillis < STALE_PRUNE_COOLDOWN_MS) return

        val currentUid = _uiState.value.currentUserUid
        if (currentUid.isBlank()) return

        val isResponsible = if (!session.isAdminStaleOrAbsent) {
            currentUid == session.administratorUid
        } else {
            val lowestActiveUid = session.connectedUsers.minOfOrNull { it.uid }
            currentUid == lowestActiveUid
        }

        if (!isResponsible) return

        lastPruneAttemptMillis = nowMillis
        pruneStaleUsersUseCase(roomDetails.id)
    }

    fun onAppBackgrounded() {
        if (hasExitedRoom.get()) return
        if (isInBackground.compareAndSet(false, true)) {
            backgroundedAtRealtimeMs = elapsedRealtimeProvider()
        }
        synchronized(jobLock) {
            heartbeatJob?.cancel()
            heartbeatJob = null
        }
        if (isConnectedToRoom.get() && _uiState.value.disconnectReason == null) {
            scheduleBackgroundDisconnect(BACKGROUND_GRACE_PERIOD_MS)
        }
    }

    private fun handleJoinedWhileInBackground() {
        val elapsedInBackgroundMs = (elapsedRealtimeProvider() - backgroundedAtRealtimeMs).coerceAtLeast(0L)
        val remainingGraceMs = BACKGROUND_GRACE_PERIOD_MS - elapsedInBackgroundMs
        if (remainingGraceMs <= 0L) {
            autoDisconnectForInactivity()
        } else {
            scheduleBackgroundDisconnect(remainingGraceMs)
        }
    }

    private fun scheduleBackgroundDisconnect(delayMs: Long) {
        synchronized(jobLock) {
            backgroundDisconnectJob?.cancel()
            backgroundDisconnectJob = viewModelScope.launch(ioDispatcher) {
                if (delayMs > 0L) {
                    delay(delayMs)
                }
                autoDisconnectForInactivity()
            }
        }
    }

    internal fun autoDisconnectForInactivity() {
        if (hasExitedRoom.get()) return

        val wasConnected = isConnectedToRoom.compareAndSet(true, false)
        hasInitiatedJoin.set(false)
        handleDisconnected(RoomDisconnectReason.SESSION_EXPIRED)

        if (wasConnected) {
            launchLeaveRoomOnAppScope()
        }
    }

    fun onAppForegrounded() {
        synchronized(jobLock) {
            backgroundDisconnectJob?.cancel()
            backgroundDisconnectJob = null
        }
        if (!isInBackground.compareAndSet(true, false)) return
        if (hasExitedRoom.get() || !isConnectedToRoom.get() || _uiState.value.disconnectReason != null) return

        val elapsedInBackgroundMs = (elapsedRealtimeProvider() - backgroundedAtRealtimeMs).coerceAtLeast(0L)
        if (elapsedInBackgroundMs >= BACKGROUND_GRACE_PERIOD_MS) {
            autoDisconnectForInactivity()
            return
        }

        viewModelScope.launch(ioDispatcher) {
            sendHeartbeatAndHandleResult()
        }
        startHeartbeatLoop()
        val needsPruningLoop = synchronized(jobLock) { pruningJob?.isActive != true }
        if (needsPruningLoop) {
            startStaleUserPruningLoop()
        }
    }

    fun sendSolveResult() {
        val currentState = _uiState.value
        val activeSolve = currentState.currentSolve ?: return
        if (currentState.disconnectReason != null || !isConnectedToRoom.get()) return
        if (currentState.isSubmittingResult || currentState.isWaitingForNewScramble) return

        val (timeInMilliseconds, penalty) = when (currentState.timerMode) {
            TimerMode.TIMER -> currentState.timerState.timeInMilliseconds to currentState.timerState.penalty
            TimerMode.TYPING -> currentState.typingState.timeInMilliseconds to currentState.typingState.penalty
        }

        val solveResult = NewSolveResultUi(
            roomId = roomDetails.id,
            solveNumber = activeSolve.solveNumber,
            timeInMilliseconds = timeInMilliseconds,
            penalty = penalty
        )

        _uiState.update {
            it.copy(
                isSubmittingResult = true,
                isWaitingForNewScramble = true,
                waitingStatus = WaitingStatus.WAITING_FOR_OTHERS,
                isActionButtonsVisible = false,
                errorMessage = null
            )
        }

        viewModelScope.launch(ioDispatcher) {
            when (val submitResult = sendSolveResultUseCase(solveResult.mapToDomainModel())) {
                is BaseResult.Success -> {
                    if (_uiState.value.currentSolve?.solveNumber == solveResult.solveNumber) {
                        resetTimerAndTypingStates()
                        if (_uiState.value.timerMode == TimerMode.TIMER) {
                            getTimerRunnerState()
                        }
                    }
                    _uiState.update { it.copy(isSubmittingResult = false) }
                }

                is BaseResult.Error -> {
                    when (submitResult.exception) {
                        RoomException.UserNotInRoomException -> {
                            _uiState.update { it.copy(isSubmittingResult = false) }
                            handleDisconnected(RoomDisconnectReason.SESSION_EXPIRED)
                        }

                        RoomException.RoomNotFoundException -> {
                            _uiState.update { it.copy(isSubmittingResult = false) }
                            handleDisconnected(RoomDisconnectReason.ROOM_DELETED)
                        }

                        RoomException.RoundAlreadyAdvancedException -> {
                            if (_uiState.value.currentSolve?.solveNumber == solveResult.solveNumber) {
                                resetTimerAndTypingStates()
                                if (_uiState.value.timerMode == TimerMode.TIMER) {
                                    getTimerRunnerState()
                                }
                            }
                            _uiState.update {
                                it.copy(
                                    isSubmittingResult = false,
                                    isActionButtonsVisible = false,
                                    errorMessage = submitResult.exception.toUserMessage("Failed to submit result")
                                )
                            }
                        }

                        else -> {
                            _uiState.update {
                                it.copy(
                                    isSubmittingResult = false,
                                    isWaitingForNewScramble = false,
                                    waitingStatus = WaitingStatus.NONE,
                                    isActionButtonsVisible = true,
                                    errorMessage = submitResult.exception.toUserMessage("Failed to submit result")
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    fun forceNewRound() {
        val state = _uiState.value
        if (!state.isCurrentUserAdmin || state.isForcingNewRound || state.isDeletingRoom) return

        val event = latestSession?.event ?: roomDetails.settings.event.mapToDomainModel()
        _uiState.update { it.copy(isForcingNewRound = true) }

        viewModelScope.launch(ioDispatcher) {
            when (val result = forceNewRoundUseCase(roomDetails.id, event)) {
                is BaseResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isForcingNewRound = false,
                            isManagementSheetOpen = false
                        )
                    }
                    launch { prewarmScrambleUseCase(event) }
                }

                is BaseResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isForcingNewRound = false,
                            errorMessage = result.exception.toUserMessage("Failed to start new round")
                        )
                    }
                }
            }
        }
    }

    fun removeUser(targetUid: String) {
        val state = _uiState.value
        if (!state.isCurrentUserAdmin || state.isDeletingRoom) return

        viewModelScope.launch(ioDispatcher) {
            when (val result = removeUserUseCase(roomDetails.id, targetUid)) {
                is BaseResult.Success -> Unit
                is BaseResult.Error -> {
                    if (result.exception == RoomException.UserNotInRoomException) {
                        _uiState.update { it.copy(errorMessage = "User is no longer in the room") }
                    } else {
                        _uiState.update {
                            it.copy(errorMessage = result.exception.toUserMessage("Failed to remove user"))
                        }
                    }
                }
            }
        }
    }

    fun transferAdminRights(targetUid: String) {
        val state = _uiState.value
        if (!state.isCurrentUserAdmin || state.isDeletingRoom) return

        viewModelScope.launch(ioDispatcher) {
            when (val result = transferAdminRightsUseCase(roomDetails.id, targetUid)) {
                is BaseResult.Success -> {
                    _uiState.update { it.copy(isManagementSheetOpen = false) }
                }

                is BaseResult.Error -> {
                    if (result.exception == RoomException.UserNotInRoomException) {
                        // Either caller was disconnected or target already left; heartbeat/observer will reconcile caller
                        _uiState.update {
                            it.copy(errorMessage = "Selected participant is no longer active in the room")
                        }
                    } else {
                        _uiState.update {
                            it.copy(errorMessage = result.exception.toUserMessage("Failed to transfer admin rights"))
                        }
                    }
                }
            }
        }
    }

    fun deleteRoom() {
        val state = _uiState.value
        if (!state.isCurrentUserAdmin ||
            state.disconnectReason != null ||
            !isConnectedToRoom.get() ||
            state.isDeletingRoom ||
            hasExitedRoom.get()
        ) return
        if (!isDeletingRoomFlag.compareAndSet(false, true)) return

        pendingRoomDeletedWhileDeleting.set(false)
        _uiState.update { it.copy(isDeletingRoom = true, errorMessage = null) }

        viewModelScope.launch(ioDispatcher) {
            try {
                if (!networkMonitor.isOnline.first()) {
                    isDeletingRoomFlag.set(false)
                    val wasDeletedBeforeOfflineCheck = pendingRoomDeletedWhileDeleting.getAndSet(false)
                    if (wasDeletedBeforeOfflineCheck) {
                        handleDisconnected(RoomDisconnectReason.ROOM_DELETED)
                    } else {
                        _uiState.update {
                            if (it.disconnectReason != null) {
                                it.copy(isDeletingRoom = false)
                            } else {
                                it.copy(
                                    isDeletingRoom = false,
                                    isManagementSheetOpen = false,
                                    errorMessage = "No internet connection"
                                )
                            }
                        }
                    }
                    return@launch
                }

                when (val result = deleteRoomUseCase(roomDetails.id)) {
                    is BaseResult.Success -> {
                        hasExitedRoom.set(true)
                        pendingRoomDeletedWhileDeleting.set(false)
                        isConnectedToRoom.set(false)
                        hasInitiatedJoin.set(false)
                        stopBackgroundLoops()
                        cancelTimerJob()
                        timerRunner.stop()
                        _uiState.update {
                            it.copy(
                                disconnectReason = null,
                                isDeletingRoom = false,
                                isManagementSheetOpen = false,
                                isResultsSheetOpen = false,
                                isExitConfirmationDialogShown = false,
                                isActionButtonsVisible = false,
                                syncStatusUi = SyncStatusUi.Hidden,
                                typingState = it.typingState.toggleEditing(false),
                                isRoomDeleted = true,
                                errorMessage = null
                            )
                        }
                    }

                    is BaseResult.Error -> {
                        isDeletingRoomFlag.set(false)
                        val wasDeletedDuringRequest = pendingRoomDeletedWhileDeleting.getAndSet(false)

                        when (result.exception) {
                            RoomException.RoomNotFoundException -> {
                                handleDisconnected(RoomDisconnectReason.ROOM_DELETED)
                            }

                            RoomException.UserNotInRoomException -> {
                                if (wasDeletedDuringRequest) {
                                    handleDisconnected(RoomDisconnectReason.ROOM_DELETED)
                                } else if (_uiState.value.disconnectReason == null) {
                                    handleDisconnected(RoomDisconnectReason.SESSION_EXPIRED)
                                }
                            }

                            else -> {
                                if (wasDeletedDuringRequest) {
                                    handleDisconnected(RoomDisconnectReason.ROOM_DELETED)
                                } else {
                                    _uiState.update {
                                        if (it.disconnectReason != null) {
                                            it.copy(isDeletingRoom = false)
                                        } else {
                                            it.copy(
                                                isDeletingRoom = false,
                                                isManagementSheetOpen = false,
                                                errorMessage = result.exception.toUserMessage("Failed to delete room")
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } finally {
                isDeletingRoomFlag.set(false)
            }
        }
    }

    fun leaveRoom(onComplete: (() -> Unit)? = null) {
        stopBackgroundLoops()
        cancelTimerJob()
        timerRunner.stop()

        hasExitedRoom.set(true)
        val wasConnected = isConnectedToRoom.compareAndSet(true, false)
        val hadInitiatedJoin = hasInitiatedJoin.compareAndSet(true, false)
        if (wasConnected || hadInitiatedJoin) {
            launchLeaveRoomOnAppScope()
        }
        onComplete?.invoke()
    }

    private fun launchLeaveRoomOnAppScope() {
        applicationScope.launch(ioDispatcher) {
            runCatching { leaveRoomUseCase(roomDetails.id) }
        }
    }

    private fun stopBackgroundLoops() {
        synchronized(jobLock) {
            connectJob?.cancel()
            connectJob = null
            observeSessionJob?.cancel()
            observeSessionJob = null
            autoReconnectJoinJob?.cancel()
            autoReconnectJoinJob = null
            heartbeatJob?.cancel()
            heartbeatJob = null
            pruningJob?.cancel()
            pruningJob = null
            backgroundDisconnectJob?.cancel()
            backgroundDisconnectJob = null
        }
    }

    private fun cancelTimerJob() {
        synchronized(jobLock) {
            timerJob?.cancel()
            timerJob = null
        }
    }

    fun startTimer() {
        if (_uiState.value.disconnectReason != null) return
        timerRunner.start()
    }

    fun stopTimer() = timerRunner.stop()

    fun resetTimer() = timerRunner.reset()

    private fun getTimerRunnerState() {
        synchronized(jobLock) {
            timerJob?.cancel()
            timerJob = viewModelScope.launch {
                timerRunner.timerStateFlow
                    .collectLatest { runnerState ->
                        val timeMillis = when (runnerState) {
                            TimerRunnerState.IDLE,
                            TimerRunnerState.ACTIVE -> 0L
                            TimerRunnerState.STOPPED -> timerRunner.timeInMillsFlow.value
                        }
                        _uiState.update {
                            it.copy(
                                timerState = Timer(
                                    runnerState = runnerState,
                                    timeInMilliseconds = timeMillis,
                                )
                            )
                        }
                    }
            }
        }
    }

    fun updateTypingInputTimeText(value: String) {
        if (_uiState.value.disconnectReason != null) return
        val filtered = value.filter { it.isDigit() }
        val trimmed = if (filtered.length >= MAX_TIME_LENGTH) {
            filtered.substring(0..<MAX_TIME_LENGTH)
        } else {
            filtered
        }

        _uiState.update { state ->
            state.copy(
                typingState = state.typingState.copy(
                    inputTimeText = trimmed
                )
            )
        }
    }

    fun toggleTypingEditingMode(isEditing: Boolean) {
        if (isEditing && _uiState.value.disconnectReason != null) return
        _uiState.update {
            it.copy(
                typingState = it.typingState.toggleEditing(isEditing)
            )
        }
    }

    fun updatePenalty(newPenalty: PenaltyUi) {
        if (_uiState.value.disconnectReason != null) return
        when (_uiState.value.timerMode) {
            TimerMode.TIMER -> {
                val newTimerState = _uiState.value.timerState.setPenalty(newPenalty)
                _uiState.update { state ->
                    state.copy(timerState = newTimerState)
                }
            }

            TimerMode.TYPING -> {
                val newTypingState = _uiState.value.typingState.setPenalty(newPenalty)
                _uiState.update { state ->
                    state.copy(typingState = newTypingState)
                }
            }
        }
    }

    fun toggleTimerMode(mode: TimerMode) {
        if (_uiState.value.disconnectReason != null) return
        _uiState.update { state ->
            state.copy(timerMode = mode)
        }
        resetTimerAndTypingStates()
        toggleActionButtonsVisibility(false)

        if (mode == TimerMode.TIMER) {
            getTimerRunnerState()
        }
    }

    private fun resetTimerAndTypingStates() {
        cancelTimerJob()
        resetTimer()

        _uiState.update { uiState ->
            uiState.copy(
                timerState = Timer(),
                typingState = Typing()
            )
        }
    }

    fun toggleActionButtonsVisibility(isVisible: Boolean) {
        _uiState.update { uiState ->
            uiState.copy(isActionButtonsVisible = isVisible && uiState.disconnectReason == null)
        }
    }

    fun toggleExitConfirmationDialog(isShown: Boolean) {
        _uiState.update { uiState ->
            uiState.copy(isExitConfirmationDialogShown = isShown)
        }
    }

    private fun shouldRefreshPreviousSolve(previousSolveNumber: Int, session: RoomSession): Boolean {
        if (session.connectedUsers.size <= 1) return false
        val cachedSolve = synchronized(solvesByNumber) { solvesByNumber[previousSolveNumber] }
            ?: return true
        val cachedResultUids = cachedSolve.results
            .mapNotNull { it.userUid.takeIf { uid -> uid.isNotBlank() } }
            .toSet()
        return session.connectedUsers.any { participant -> participant.uid !in cachedResultUids }
    }

    private fun refreshFinalizedPreviousSolve(currentSolveNumber: Int) {
        viewModelScope.launch(ioDispatcher) {
            when (
                val result = fetchSolvesHistoryUseCase(
                    roomId = roomDetails.id,
                    beforeSolveNumber = currentSolveNumber,
                    limit = 2
                )
            ) {
                is BaseResult.Success -> {
                    val fetched = result.data.map { it.mapToUiModel() }
                    if (fetched.isNotEmpty()) {
                        synchronized(solvesByNumber) {
                            fetched.forEach { solve ->
                                val existing = solvesByNumber[solve.solveNumber]
                                solvesByNumber[solve.solveNumber] = if (existing?.scramble?.imageSvg != null && solve.scramble.imageSvg == null) {
                                    solve.copy(scramble = solve.scramble.copy(imageSvg = existing.scramble.imageSvg))
                                } else {
                                    solve
                                }
                            }
                        }
                        _uiState.update { state -> state.copy(solves = sortedSolves()) }
                    }
                }

                is BaseResult.Error -> Unit
            }
        }
    }

    fun toggleResultsSheet(isShown: Boolean) {
        if (isShown && _uiState.value.disconnectReason != null) return
        _uiState.update { uiState ->
            uiState.copy(isResultsSheetOpen = isShown)
        }
        if (isShown && !isInitialHistoryLoaded.get()) {
            loadInitialHistory()
        }
    }

    fun toggleManagementSheet(isShown: Boolean) {
        if (isShown && !_uiState.value.isCurrentUserAdmin) return
        if (!isShown && _uiState.value.isDeletingRoom) return
        _uiState.update { uiState ->
            uiState.copy(isManagementSheetOpen = isShown)
        }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    private fun AppException.toUserMessage(fallback: String): String = when (this) {
        is RoomException.RoomNotFoundException -> "Room no longer exists"
        is RoomException.RoomFullException -> "Room is full"
        is RoomException.NotRoomAdminException -> "Only the room administrator can perform this action"
        is RoomException.PermissionDeniedException -> "You don't have permission to perform this action"
        is RoomException.UserNotInRoomException -> "User is not connected to this room"
        is RoomException.RoundAlreadyAdvancedException -> "Round has already advanced"
        is RoomException.UnauthorizedException -> "You must be signed in"
        is CommonException.ConnectionException -> "No internet connection"
        is CommonException.BackendException -> message ?: fallback
        else -> fallback
    }

    private fun sortedSolves(): List<SolveUi> = synchronized(solvesByNumber) {
        solvesByNumber.values.sortedBy { it.solveNumber }
    }

    override fun onCleared() {
        super.onCleared()
        leaveRoom()
    }

    @AssistedFactory
    interface Factory {
        fun create(roomDetails: RoomDetailsUi): RoomViewModel
    }

    companion object {
        const val HEARTBEAT_INTERVAL_MS = 45_000L
        const val BACKGROUND_GRACE_PERIOD_MS = 75_000L
        const val STALE_PRUNE_CHECK_INTERVAL_MS = 30_000L
        const val STALE_PRUNE_COOLDOWN_MS = 15_000L
        const val INITIAL_HISTORY_LIMIT = 100
        const val HISTORY_PAGE_SIZE = 50
        const val AUTO_RECONNECT_ONLINE_RETRY_DELAY_MS = 2_000L
    }
}
