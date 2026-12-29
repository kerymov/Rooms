package com.kerymov.data_room.repository

import android.util.Log
import com.google.firebase.firestore.FirebaseFirestoreException
import com.kerymov.data_core.firestore.FirestoreExceptionMapper
import com.kerymov.data_core.firestore.FirestoreSnapshot
import com.kerymov.data_core.firestore.observeSignalsWithSyncStatus
import com.kerymov.data_room.dataSources.NotRoomAdminDataException
import com.kerymov.data_room.dataSources.RemoteRoomDataSource
import com.kerymov.data_room.dataSources.RoomFullDataException
import com.kerymov.data_room.dataSources.RoomNotFoundDataException
import com.kerymov.data_room.dataSources.RoundAlreadyAdvancedDataException
import com.kerymov.data_room.dataSources.UserNotInRoomDataException
import com.kerymov.data_room.models.SolveFirestoreDto
import com.kerymov.data_room.models.mappers.isValidParticipant
import com.kerymov.data_room.models.mappers.parseEvent
import com.kerymov.data_room.models.mappers.toDomainRoomSession
import com.kerymov.data_room.models.mappers.toDomainSolve
import com.kerymov.domain_common_speedcubing.models.Event
import com.kerymov.domain_common_speedcubing.models.Solve
import com.kerymov.domain_common_speedcubing.utils.ScrambleGenerator
import com.kerymov.domain_core.exceptions.AppException
import com.kerymov.domain_core.sync.NetworkMonitor
import com.kerymov.domain_core.sync.SnapshotSignal
import com.kerymov.domain_core.sync.SyncState
import com.kerymov.domain_core.sync.SyncStateCombiner
import com.kerymov.domain_core.sync.SyncStatus
import com.kerymov.domain_core.sync.SyncedData
import com.kerymov.domain_core.user.UserProvider
import com.kerymov.domain_core.utils.BaseResult
import com.kerymov.domain_core.utils.coroutines.IoDispatcher
import com.kerymov.domain_room.exceptions.RoomException
import com.kerymov.domain_room.models.NewSolveResult
import com.kerymov.domain_room.models.RoomDisconnectReason
import com.kerymov.domain_room.models.RoomSessionEvent
import com.kerymov.domain_room.repository.RoomRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

@OptIn(ExperimentalCoroutinesApi::class)
class RoomRepositoryImpl(
    private val remoteDataSource: RemoteRoomDataSource,
    private val scrambleGenerator: ScrambleGenerator,
    private val userProvider: UserProvider,
    private val networkMonitor: NetworkMonitor,
    private val syncStateCombiner: SyncStateCombiner = SyncStateCombiner(),
    private val firestoreExceptionMapper: FirestoreExceptionMapper = FirestoreExceptionMapper(),
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : RoomRepository {

    private val sessionMutex = Mutex()
    @Volatile
    private var activeRoomId: String? = null

    private val prewarmedScrambles = ConcurrentHashMap<Event, String>()
    private val prewarmMutexes = ConcurrentHashMap<Event, Mutex>()

    override fun observeRoomSession(roomId: String): Flow<SyncedData<RoomSessionEvent>> = channelFlow {
        val currentUid = userProvider.userUid.firstOrNull()
        if (currentUid.isNullOrBlank()) {
            send(
                SyncedData(
                    data = null,
                    syncState = SyncState(
                        status = SyncStatus.Error(
                            exception = RoomException.UnauthorizedException,
                            hasCachedData = false
                        )
                    ),
                    isFromCache = true
                )
            )
            return@channelFlow
        }

        val hasSeenSelfConnected = AtomicBoolean(false)
        val lastConfirmedActive = AtomicReference<RoomSessionEvent.Active?>(null)

        observeSignalsWithSyncStatus(
            observeSignals = {
                channelFlow<SnapshotSignal<RoomSessionEvent?>> {
                    var disconnectedCleanly = false
                    try {
                        coroutineScope {
                            val sharedRoomFlow = remoteDataSource.observeRoom(roomId)
                                .shareIn(
                                    scope = this,
                                    started = SharingStarted.Eagerly,
                                    replay = 1
                                )

                            val currentSolveFlow: Flow<FirestoreSnapshot<SolveFirestoreDto?>?> = sharedRoomFlow
                                .scan(0) { lastConfirmed, roomSnap ->
                                    if (roomSnap.isFromCache) {
                                        lastConfirmed
                                    } else {
                                        roomSnap.data?.currentSolveNumber ?: 0
                                    }
                                }
                                .drop(1)
                                .distinctUntilChanged()
                                .flatMapLatest { solveNumber ->
                                    if (solveNumber > 0) {
                                        remoteDataSource.observeCurrentSolve(roomId, solveNumber)
                                    } else {
                                        flowOf(null)
                                    }
                                }

                            val latestObservedActiveRoomId = AtomicReference<String?>(null)
                            val userSessionFlow = remoteDataSource.observeUserSession(currentUid)
                                .onEach { sessionSnap ->
                                    if (!sessionSnap.isFromCache) {
                                        latestObservedActiveRoomId.set(
                                            sessionSnap.data?.activeRoomId?.takeIf { it.isNotBlank() }
                                        )
                                    }
                                }

                            combine(
                                sharedRoomFlow,
                                currentSolveFlow,
                                userSessionFlow
                            ) { roomSnap, solveSnap, userSessionSnap ->
                                Triple(roomSnap, solveSnap, userSessionSnap)
                            }
                                .collect { (roomSnap, solveSnap, userSessionSnap) ->
                                    val anyFromCache = roomSnap.isFromCache ||
                                        userSessionSnap.isFromCache ||
                                        (solveSnap?.isFromCache == true)
                                    val anyPendingWrites = roomSnap.hasPendingWrites ||
                                        userSessionSnap.hasPendingWrites ||
                                        (solveSnap?.hasPendingWrites == true)

                                    // Preserve safety invariant: never evaluate disconnect/deletion or emit cold-start
                                    // Active room state from cached room/session snapshots (mutations run in server transactions).
                                    // Still forward metadata so SyncStateCombiner drives Updating / Waiting for network.
                                    if (roomSnap.isFromCache || userSessionSnap.isFromCache) {
                                        val cachedActive = lastConfirmedActive.get()
                                        send(
                                            SnapshotSignal.Value(
                                                data = cachedActive,
                                                hasData = cachedActive != null,
                                                isFromCache = true,
                                                hasPendingWrites = anyPendingWrites
                                            )
                                        )
                                        return@collect
                                    }

                                    val roomDto = roomSnap.data
                                    val solveDto = solveSnap?.data
                                    val userSessionDto = userSessionSnap.data

                                    if (roomDto == null) {
                                        send(
                                            SnapshotSignal.Value(
                                                data = RoomSessionEvent.Disconnected(RoomDisconnectReason.ROOM_DELETED),
                                                hasData = true,
                                                isFromCache = false,
                                                hasPendingWrites = false
                                            )
                                        )
                                        disconnectedCleanly = true
                                        close()
                                        cancel()
                                        return@collect
                                    }

                                    val sessionActiveRoom = userSessionDto?.activeRoomId?.takeIf { it.isNotBlank() }
                                    if (sessionActiveRoom != null && sessionActiveRoom != roomId) {
                                        send(
                                            SnapshotSignal.Value(
                                                data = RoomSessionEvent.Disconnected(RoomDisconnectReason.CONNECTED_ELSEWHERE),
                                                hasData = true,
                                                isFromCache = false,
                                                hasPendingWrites = false
                                            )
                                        )
                                        disconnectedCleanly = true
                                        close()
                                        cancel()
                                        return@collect
                                    }

                                    val selfEntry = roomDto.connectedUsers[currentUid]
                                    val isUserPresent = selfEntry != null && selfEntry.isValidParticipant(currentUid)
                                    if (isUserPresent) {
                                        hasSeenSelfConnected.set(true)
                                    } else if (hasSeenSelfConnected.get()) {
                                        val reason = if (roomDto.kickedAt.containsKey(currentUid)) {
                                            RoomDisconnectReason.KICKED_BY_ADMIN
                                        } else {
                                            val authoritativeActiveRoom = latestObservedActiveRoomId.get()?.takeIf { it != roomId }
                                                ?: try {
                                                    remoteDataSource.getActiveRoomId(currentUid)?.takeIf { it.isNotBlank() }
                                                } catch (e: CancellationException) {
                                                    throw e
                                                } catch (_: Exception) {
                                                    null
                                                }
                                                ?: latestObservedActiveRoomId.get()

                                            if (authoritativeActiveRoom != null && authoritativeActiveRoom != roomId) {
                                                RoomDisconnectReason.CONNECTED_ELSEWHERE
                                            } else {
                                                RoomDisconnectReason.SESSION_EXPIRED
                                            }
                                        }
                                        send(
                                            SnapshotSignal.Value(
                                                data = RoomSessionEvent.Disconnected(reason),
                                                hasData = true,
                                                isFromCache = false,
                                                hasPendingWrites = false
                                            )
                                        )
                                        disconnectedCleanly = true
                                        close()
                                        cancel()
                                        return@collect
                                    }

                                    if (roomDto.currentSolveNumber > 0 && solveDto != null && solveDto.solveNumber != roomDto.currentSolveNumber) {
                                        return@collect
                                    }

                                    val event = parseEvent(roomDto.settings.event)
                                    val matchingSolveDto = solveDto?.takeIf { it.solveNumber == roomDto.currentSolveNumber }
                                    val currentSolveSvg = matchingSolveDto?.scramble
                                        ?.takeIf { it.isNotBlank() }
                                        ?.let { scrambleText ->
                                            runCatching { scrambleGenerator.renderScrambleSvg(event, scrambleText) }
                                                .onFailure { Log.w(TAG, "Failed to render scramble SVG", it) }
                                                .getOrNull()
                                        }

                                    val session = roomDto.toDomainRoomSession(
                                        currentSolveDto = matchingSolveDto,
                                        currentSolveSvg = currentSolveSvg,
                                        currentUserUid = currentUid
                                    )
                                    val activeEvent = RoomSessionEvent.Active(session)
                                    lastConfirmedActive.set(activeEvent)
                                    send(
                                        SnapshotSignal.Value(
                                            data = activeEvent,
                                            hasData = true,
                                            isFromCache = anyFromCache,
                                            hasPendingWrites = anyPendingWrites
                                        )
                                    )
                                }
                        }
                    } catch (e: CancellationException) {
                        if (!disconnectedCleanly) throw e
                    }
                }
            },
            networkMonitor = networkMonitor,
            syncStateCombiner = syncStateCombiner,
            mapError = ::mapException,
            probeServerOnReconnect = {
                remoteDataSource.probeRoomSessionFromServer(roomId = roomId, uid = currentUid)
            },
            shouldContinue = { synced -> synced.data !is RoomSessionEvent.Disconnected }
        )
            .map { synced ->
                SyncedData(
                    data = synced.data,
                    syncState = synced.syncState,
                    isFromCache = synced.isFromCache
                )
            }
            .collect { send(it) }
    }

    override suspend fun fetchSolvesHistory(
        roomId: String,
        beforeSolveNumber: Int?,
        limit: Int
    ): BaseResult<List<Solve>> = withContext(ioDispatcher) {
        try {
            val solves = remoteDataSource.fetchSolvesHistory(
                roomId = roomId,
                beforeSolveNumber = beforeSolveNumber,
                limit = limit
            ).map { it.toDomainSolve(imageSvg = null) }
            BaseResult.Success(solves)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            BaseResult.Error(mapException(e))
        }
    }

    override suspend fun joinRoom(roomId: String): BaseResult<Unit> = withContext(ioDispatcher) {
        val currentUid = userProvider.userUid.firstOrNull()
        if (currentUid.isNullOrBlank()) {
            return@withContext BaseResult.Error(RoomException.UnauthorizedException)
        }
        val currentUsername = userProvider.username.firstOrNull().orEmpty().ifBlank { "Player" }

        sessionMutex.withLock {
            try {
                // Requirement #8: previous-room leave, new-room join, and userSessions/{uid} update
                // execute atomically inside a single Firestore transaction in RemoteRoomDataSource.joinRoom.
                remoteDataSource.joinRoom(
                    roomId = roomId,
                    uid = currentUid,
                    username = currentUsername
                )
                activeRoomId = roomId
                BaseResult.Success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                BaseResult.Error(mapException(e))
            }
        }
    }

    override suspend fun leaveRoom(roomId: String): BaseResult<Unit> = withContext(ioDispatcher) {
        val currentUid = userProvider.userUid.firstOrNull()
        if (currentUid.isNullOrBlank()) {
            return@withContext BaseResult.Error(RoomException.UnauthorizedException)
        }

        sessionMutex.withLock {
            try {
                remoteDataSource.leaveRoom(roomId = roomId, uid = currentUid)
                if (activeRoomId == roomId) {
                    activeRoomId = null
                }
                BaseResult.Success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                BaseResult.Error(mapException(e))
            }
        }
    }

    override suspend fun sendHeartbeat(roomId: String): BaseResult<Unit> = withContext(ioDispatcher) {
        val currentUid = userProvider.userUid.firstOrNull()
        if (currentUid.isNullOrBlank()) {
            return@withContext BaseResult.Error(RoomException.UnauthorizedException)
        }

        try {
            remoteDataSource.sendHeartbeat(roomId = roomId, uid = currentUid)
            BaseResult.Success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            BaseResult.Error(mapException(e))
        }
    }

    override suspend fun pruneStaleUsers(roomId: String): BaseResult<Unit> = withContext(ioDispatcher) {
        val currentUid = userProvider.userUid.firstOrNull()
        if (currentUid.isNullOrBlank()) {
            return@withContext BaseResult.Error(RoomException.UnauthorizedException)
        }

        try {
            remoteDataSource.pruneStaleUsers(roomId = roomId, callerUid = currentUid)
            BaseResult.Success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            BaseResult.Error(mapException(e))
        }
    }

    override suspend fun submitSolveResult(result: NewSolveResult): BaseResult<Unit> = withContext(ioDispatcher) {
        val currentUid = userProvider.userUid.firstOrNull()
        if (currentUid.isNullOrBlank()) {
            return@withContext BaseResult.Error(RoomException.UnauthorizedException)
        }
        val currentUsername = userProvider.username.firstOrNull().orEmpty().ifBlank { "Player" }

        try {
            remoteDataSource.submitSolveResult(
                roomId = result.roomId,
                solveNumber = result.solveNumber,
                uid = currentUid,
                username = currentUsername,
                timeInMilliseconds = result.timeInMilliseconds,
                penalty = result.penalty
            )
            BaseResult.Success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            BaseResult.Error(mapException(e))
        }
    }

    override suspend fun publishNextRound(
        roomId: String,
        expectedCurrentSolveNumber: Int,
        event: Event
    ): BaseResult<Unit> = withContext(ioDispatcher) {
        val currentUid = userProvider.userUid.firstOrNull()
        if (currentUid.isNullOrBlank()) {
            return@withContext BaseResult.Error(RoomException.UnauthorizedException)
        }

        try {
            val scrambleText = consumeOrGenerateScramble(event)
            remoteDataSource.publishNextRound(
                roomId = roomId,
                adminUid = currentUid,
                expectedCurrentSolveNumber = expectedCurrentSolveNumber,
                scramble = scrambleText
            )
            BaseResult.Success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            BaseResult.Error(mapException(e))
        }
    }

    override suspend fun acknowledgeScramble(
        roomId: String,
        solveNumber: Int
    ): BaseResult<Unit> = withContext(ioDispatcher) {
        val currentUid = userProvider.userUid.firstOrNull()
        if (currentUid.isNullOrBlank()) {
            return@withContext BaseResult.Error(RoomException.UnauthorizedException)
        }

        try {
            remoteDataSource.acknowledgeScramble(
                roomId = roomId,
                solveNumber = solveNumber,
                uid = currentUid
            )
            BaseResult.Success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            BaseResult.Error(mapException(e))
        }
    }

    override suspend fun forceNewRound(roomId: String, event: Event): BaseResult<Unit> = withContext(ioDispatcher) {
        val currentUid = userProvider.userUid.firstOrNull()
        if (currentUid.isNullOrBlank()) {
            return@withContext BaseResult.Error(RoomException.UnauthorizedException)
        }

        try {
            val scrambleText = consumeOrGenerateScramble(event)
            remoteDataSource.forceNewRound(
                roomId = roomId,
                adminUid = currentUid,
                scramble = scrambleText
            )
            BaseResult.Success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            BaseResult.Error(mapException(e))
        }
    }

    override suspend fun removeUser(roomId: String, targetUserUid: String): BaseResult<Unit> = withContext(ioDispatcher) {
        val currentUid = userProvider.userUid.firstOrNull()
        if (currentUid.isNullOrBlank()) {
            return@withContext BaseResult.Error(RoomException.UnauthorizedException)
        }

        try {
            remoteDataSource.removeUser(
                roomId = roomId,
                adminUid = currentUid,
                targetUid = targetUserUid
            )
            BaseResult.Success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            BaseResult.Error(mapException(e))
        }
    }

    override suspend fun transferAdminRights(
        roomId: String,
        targetUserUid: String
    ): BaseResult<Unit> = withContext(ioDispatcher) {
        val currentUid = userProvider.userUid.firstOrNull()
        if (currentUid.isNullOrBlank()) {
            return@withContext BaseResult.Error(RoomException.UnauthorizedException)
        }

        try {
            remoteDataSource.transferAdminRights(
                roomId = roomId,
                adminUid = currentUid,
                targetUid = targetUserUid
            )
            BaseResult.Success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            BaseResult.Error(mapException(e))
        }
    }

    override suspend fun deleteRoom(roomId: String): BaseResult<Unit> = withContext(ioDispatcher) {
        val currentUid = userProvider.userUid.firstOrNull()
        if (currentUid.isNullOrBlank()) {
            return@withContext BaseResult.Error(RoomException.UnauthorizedException)
        }

        sessionMutex.withLock {
            try {
                remoteDataSource.deleteRoom(
                    roomId = roomId,
                    adminUid = currentUid
                )
                if (activeRoomId == roomId) {
                    activeRoomId = null
                }
                BaseResult.Success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                BaseResult.Error(mapException(e))
            }
        }
    }

    override suspend fun prewarmNextScramble(event: Event) {
        if (prewarmedScrambles.containsKey(event)) return

        val mutex = prewarmMutexes.computeIfAbsent(event) { Mutex() }
        mutex.withLock {
            if (prewarmedScrambles.containsKey(event)) return@withLock
            runCatching {
                val scramble = scrambleGenerator.generateScrambleText(event)
                prewarmedScrambles.putIfAbsent(event, scramble)
            }.onFailure {
                Log.w(TAG, "Failed to prewarm scramble for $event", it)
            }
        }
    }

    override suspend fun disconnectActiveRoomIfAny(): BaseResult<Unit> = withContext(ioDispatcher) {
        val currentUid = userProvider.userUid.firstOrNull()
            ?: return@withContext BaseResult.Success(Unit)

        sessionMutex.withLock {
            val roomId = activeRoomId ?: return@withContext BaseResult.Success(Unit)

            try {
                remoteDataSource.leaveRoom(roomId = roomId, uid = currentUid)
                if (activeRoomId == roomId) {
                    activeRoomId = null
                }
                BaseResult.Success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                BaseResult.Error(mapException(e))
            }
        }
    }

    private suspend fun consumeOrGenerateScramble(event: Event): String {
        prewarmedScrambles.remove(event)?.let { return it }
        return scrambleGenerator.generateScrambleText(event)
    }

    private fun mapException(throwable: Throwable): AppException {
        Log.e(TAG, "Room Firestore operation failed", throwable)
        return firestoreExceptionMapper.map(throwable) { error ->
            when (error) {
                is RoomNotFoundDataException -> RoomException.RoomNotFoundException
                is RoomFullDataException -> RoomException.RoomFullException
                is NotRoomAdminDataException -> RoomException.NotRoomAdminException
                is UserNotInRoomDataException -> RoomException.UserNotInRoomException
                is RoundAlreadyAdvancedDataException -> RoomException.RoundAlreadyAdvancedException
                is FirebaseFirestoreException -> when (error.code) {
                    FirebaseFirestoreException.Code.UNAUTHENTICATED -> RoomException.UnauthorizedException
                    FirebaseFirestoreException.Code.PERMISSION_DENIED -> RoomException.PermissionDeniedException
                    FirebaseFirestoreException.Code.NOT_FOUND -> RoomException.RoomNotFoundException
                    else -> null
                }
                else -> null
            }
        }
    }

    private companion object {
        const val TAG = "RoomRepositoryImpl"
    }
}
