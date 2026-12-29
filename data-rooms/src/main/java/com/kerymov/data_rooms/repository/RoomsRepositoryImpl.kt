package com.kerymov.data_rooms.repository

import android.util.Log
import com.google.firebase.firestore.FirebaseFirestoreException
import com.kerymov.data_core.firestore.FirestoreExceptionMapper
import com.kerymov.data_core.firestore.observeFirestoreWithSyncStatus
import com.kerymov.data_rooms.dataSources.RemoteRoomsDataSource
import com.kerymov.data_rooms.dataSources.RoomAlreadyExistsFirestoreException
import com.kerymov.data_rooms.dataSources.RoomNotFoundFirestoreException
import com.kerymov.data_rooms.dataSources.UnauthorizedFirestoreException
import com.kerymov.data_rooms.models.RoomFirestoreDto
import com.kerymov.data_rooms.models.mappers.toDomainRoom
import com.kerymov.data_rooms.models.mappers.toDomainRoomDetails
import com.kerymov.data_rooms.models.mappers.toFirestoreDto
import com.kerymov.data_rooms.utils.PasswordHasher
import com.kerymov.domain_core.exceptions.AppException
import com.kerymov.domain_core.sync.NetworkMonitor
import com.kerymov.domain_core.sync.SyncStateCombiner
import com.kerymov.domain_core.sync.SyncedData
import com.kerymov.domain_core.user.UserProvider
import com.kerymov.domain_core.utils.BaseResult
import com.kerymov.domain_core.utils.coroutines.IoDispatcher
import com.kerymov.domain_rooms.exceptions.RoomsException
import com.kerymov.domain_rooms.models.Room
import com.kerymov.domain_rooms.models.RoomDetails
import com.kerymov.domain_rooms.models.RoomSettings
import com.kerymov.domain_rooms.repository.RoomsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withContext

class RoomsRepositoryImpl(
    private val remoteDataSource: RemoteRoomsDataSource,
    private val userProvider: UserProvider,
    private val passwordHasher: PasswordHasher,
    private val networkMonitor: NetworkMonitor,
    private val syncStateCombiner: SyncStateCombiner = SyncStateCombiner(),
    private val firestoreExceptionMapper: FirestoreExceptionMapper = FirestoreExceptionMapper(),
    @IoDispatcher private val dispatcher: CoroutineDispatcher = Dispatchers.IO
) : RoomsRepository {

    private val manualRefreshEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    override val allRooms: Flow<SyncedData<List<Room>>> = observeFirestoreWithSyncStatus(
        observeSnapshots = { remoteDataSource.observeRooms() },
        networkMonitor = networkMonitor,
        syncStateCombiner = syncStateCombiner,
        hasData = { it.isNotEmpty() },
        mapData = { roomDtos -> roomDtos.map { it.toDomainRoom() } },
        mapError = ::mapException,
        probeServerOnReconnect = { remoteDataSource.fetchRoomsFromServer() },
        manualRefreshSuccess = manualRefreshEvents
    )

    override suspend fun refreshRooms(): BaseResult<Unit> = withContext(dispatcher) {
        try {
            remoteDataSource.fetchRoomsFromServer()
            manualRefreshEvents.tryEmit(Unit)
            BaseResult.Success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            BaseResult.Error(mapException(e))
        }
    }

    override suspend fun createRoom(
        name: String,
        password: String?,
        settings: RoomSettings
    ): BaseResult<RoomDetails> = withContext(dispatcher) {
        val trimmedName = name.trim()
        if (trimmedName.isBlank()) {
            return@withContext BaseResult.Error(RoomsException.InvalidRoomNameException)
        }

        if (!settings.isOpen && password.isNullOrBlank()) {
            return@withContext BaseResult.Error(RoomsException.InvalidRoomPasswordException)
        }

        val currentUid = userProvider.userUid.firstOrNull()
        if (currentUid.isNullOrBlank()) {
            return@withContext BaseResult.Error(RoomsException.UnauthorizedRoomActionException)
        }
        val currentUsername = userProvider.username.firstOrNull().orEmpty()

        val passwordHash = if (!settings.isOpen && !password.isNullOrBlank()) {
            passwordHasher.hashPassword(password)
        } else {
            null
        }

        val roomDto = RoomFirestoreDto(
            name = trimmedName,
            normalizedNameHash = passwordHasher.hashRoomName(trimmedName),
            administratorUid = currentUid,
            administratorName = currentUsername,
            isOpen = settings.isOpen,
            passwordHash = passwordHash,
            connectedUserNames = emptyList(),
            connectedUsersCount = 0,
            settings = settings.toFirestoreDto()
        )

        try {
            val createdRoom = remoteDataSource.createRoom(roomDto)
            BaseResult.Success(createdRoom.toDomainRoomDetails())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            BaseResult.Error(mapException(e))
        }
    }

    override suspend fun loginRoom(
        roomId: String,
        password: String?
    ): BaseResult<RoomDetails> = withContext(dispatcher) {
        try {
            val room = remoteDataSource.getRoomById(roomId)
                ?: return@withContext BaseResult.Error(RoomsException.RoomNotFoundException)

            val currentUid = userProvider.userUid.firstOrNull()
            val isAdmin = !currentUid.isNullOrBlank() && room.administratorUid == currentUid

            val isAccessGranted = when {
                room.isOpen -> true
                isAdmin -> true
                !password.isNullOrEmpty() && !room.passwordHash.isNullOrEmpty() -> {
                    passwordHasher.verifyPassword(password, room.passwordHash)
                }
                else -> false
            }

            if (!isAccessGranted) {
                return@withContext BaseResult.Error(RoomsException.RoomPasswordIsWrongException)
            }

            BaseResult.Success(room.toDomainRoomDetails())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            BaseResult.Error(mapException(e))
        }
    }

    override suspend fun deleteRoom(id: String): BaseResult<Boolean> = withContext(dispatcher) {
        val currentUid = userProvider.userUid.firstOrNull()
        if (currentUid.isNullOrBlank()) {
            return@withContext BaseResult.Error(RoomsException.UnauthorizedRoomActionException)
        }

        try {
            val deleted = remoteDataSource.deleteRoom(roomId = id, currentUserUid = currentUid)
            BaseResult.Success(deleted)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            BaseResult.Error(mapException(e))
        }
    }

    private fun mapException(throwable: Throwable): AppException {
        Log.e(TAG, "Firestore operation failed", throwable)
        return firestoreExceptionMapper.map(throwable) { error ->
            when (error) {
                is RoomAlreadyExistsFirestoreException -> {
                    RoomsException.RoomWithSameNameAlreadyExistsException
                }
                is RoomNotFoundFirestoreException -> {
                    RoomsException.RoomNotFoundException
                }
                is UnauthorizedFirestoreException -> {
                    RoomsException.UnauthorizedRoomActionException
                }
                is FirebaseFirestoreException -> when (error.code) {
                    FirebaseFirestoreException.Code.PERMISSION_DENIED,
                    FirebaseFirestoreException.Code.UNAUTHENTICATED -> {
                        RoomsException.UnauthorizedRoomActionException
                    }
                    FirebaseFirestoreException.Code.NOT_FOUND -> {
                        RoomsException.RoomNotFoundException
                    }
                    else -> null
                }
                else -> null
            }
        }
    }

    private companion object {
        const val TAG = "RoomsRepositoryImpl"
    }
}
