package com.kerymov.ui_rooms.viewModels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kerymov.domain_core.exceptions.AppException
import com.kerymov.domain_core.exceptions.CommonException
import com.kerymov.domain_core.sync.SyncStatus
import com.kerymov.domain_core.sync.SyncedData
import com.kerymov.domain_core.utils.BaseResult
import com.kerymov.domain_core.utils.coroutines.IoDispatcher
import com.kerymov.domain_rooms.exceptions.RoomsException
import com.kerymov.domain_rooms.models.Room
import com.kerymov.domain_rooms.useCases.CreateRoomUseCase
import com.kerymov.domain_rooms.useCases.DeleteRoomUseCase
import com.kerymov.domain_rooms.useCases.GetRoomsUseCase
import com.kerymov.domain_rooms.useCases.LoginRoomUseCase
import com.kerymov.domain_rooms.useCases.RefreshRoomsUseCase
import com.kerymov.ui_core.models.SyncStatusUi
import com.kerymov.ui_core.models.mappers.toUiModel
import com.kerymov.ui_rooms.mappers.mapToDomainModel
import com.kerymov.ui_rooms.mappers.mapToUiModel
import com.kerymov.ui_rooms.models.RoomDetailsUi
import com.kerymov.ui_rooms.models.RoomUi
import com.kerymov.ui_rooms.models.SettingsUi
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import javax.inject.Inject

sealed class RoomsStatus {
    data class Success(val rooms: List<RoomUi>) : RoomsStatus()
    data class Failure(val error: Error) : RoomsStatus()
    data object None : RoomsStatus()
}

data class Error(val code: Int?, val message: String)

enum class LoadingState {
    NONE,
    LOADING,
    REFRESHING
}

data class RoomsUiState(
    val roomsStatus: RoomsStatus = RoomsStatus.None,
    val currentRoomDetails: RoomDetailsUi? = null,
    val isCreateRoomBottomSheetOpen: Boolean = false,
    val loadingState: LoadingState = LoadingState.NONE,
    val syncStatusUi: SyncStatusUi = SyncStatusUi.Hidden,
    val isEmptyOfflineCache: Boolean = false,
    val error: Error? = null
)

@HiltViewModel
class RoomsViewModel @Inject constructor(
    private val getRoomsUseCase: GetRoomsUseCase,
    private val refreshRoomsUseCase: RefreshRoomsUseCase,
    private val createRoomUseCase: CreateRoomUseCase,
    private val loginRoomUseCase: LoginRoomUseCase,
    private val deleteRoomUseCase: DeleteRoomUseCase,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {

    private val _uiState = MutableStateFlow(RoomsUiState())
    val uiState: StateFlow<RoomsUiState> = _uiState.asStateFlow()

    private var observeRoomsJob: Job? = null
    private var refreshJob: Job? = null

    init {
        getRooms()
    }

    fun startObservingRooms() {
        if (observeRoomsJob?.isActive == true) return
        getRooms(isRefreshing = false)
    }

    fun stopObservingRooms() {
        observeRoomsJob?.cancel()
        observeRoomsJob = null
        refreshJob?.cancel()
        refreshJob = null
        _uiState.update { state ->
            state.copy(
                loadingState = if (state.loadingState == LoadingState.REFRESHING) LoadingState.NONE else state.loadingState
            )
        }
    }

    fun getRooms(isRefreshing: Boolean = false) {
        observeRoomsJob?.cancel()
        observeRoomsJob = viewModelScope.launch(ioDispatcher) {
            _uiState.update { state ->
                val nextLoadingState = when {
                    isRefreshing -> LoadingState.REFRESHING
                    state.roomsStatus is RoomsStatus.Success -> LoadingState.NONE
                    else -> LoadingState.LOADING
                }
                state.copy(
                    loadingState = nextLoadingState,
                    isEmptyOfflineCache = false
                )
            }

            getRoomsUseCase.invoke()
                .catch { e ->
                    _uiState.update { state ->
                        val fallbackError = Error(
                            code = null,
                            message = e.message ?: "Unknown error has occurred"
                        )
                        if (state.roomsStatus is RoomsStatus.Success) {
                            state.copy(
                                error = fallbackError,
                                loadingState = LoadingState.NONE
                            )
                        } else {
                            state.copy(
                                roomsStatus = RoomsStatus.Failure(error = fallbackError),
                                syncStatusUi = SyncStatusUi.Hidden,
                                isEmptyOfflineCache = false,
                                loadingState = LoadingState.NONE
                            )
                        }
                    }
                }
                .collect { syncedData ->
                    applySyncedRooms(syncedData)
                }
        }
    }

    fun refreshRooms() {
        val currentState = _uiState.value
        if (observeRoomsJob?.isActive != true || currentState.roomsStatus is RoomsStatus.Failure) {
            getRooms(isRefreshing = true)
            return
        }

        if (refreshJob?.isActive == true) return
        refreshJob = viewModelScope.launch(ioDispatcher) {
            _uiState.update { state ->
                state.copy(
                    loadingState = LoadingState.REFRESHING,
                    error = null
                )
            }

            val result = refreshRoomsUseCase()
            _uiState.update { state ->
                val nextLoading = if (state.loadingState == LoadingState.REFRESHING) {
                    LoadingState.NONE
                } else {
                    state.loadingState
                }
                when (result) {
                    is BaseResult.Success -> state.copy(
                        loadingState = nextLoading,
                        error = null
                    )

                    is BaseResult.Error -> {
                        val shouldShowBottomError = result.exception !is CommonException.ConnectionException
                        state.copy(
                            loadingState = nextLoading,
                            error = if (shouldShowBottomError) {
                                Error(code = null, message = mapRoomsSyncExceptionMessage(result.exception))
                            } else {
                                state.error
                            }
                        )
                    }
                }
            }
        }
    }

    private fun applySyncedRooms(syncedData: SyncedData<List<Room>>) {
        val mappedRooms = syncedData.data?.map { it.mapToUiModel() }
        val nextSyncStatusUi = syncedData.syncState.toUiModel()
        val isManualRefreshInFlight = refreshJob?.isActive == true

        _uiState.update { state ->
            fun settledLoadingState(defaultState: LoadingState): LoadingState {
                return if (isManualRefreshInFlight) LoadingState.REFRESHING else defaultState
            }

            when (val status = syncedData.syncState.status) {
                SyncStatus.InitialLoading -> {
                    val hasExistingSuccess = state.roomsStatus is RoomsStatus.Success
                    val nextLoading = when {
                        isManualRefreshInFlight || state.loadingState == LoadingState.REFRESHING ->
                            LoadingState.REFRESHING
                        hasExistingSuccess -> LoadingState.NONE
                        else -> LoadingState.LOADING
                    }
                    state.copy(
                        loadingState = nextLoading,
                        isEmptyOfflineCache = false,
                        syncStatusUi = nextSyncStatusUi
                    )
                }

                SyncStatus.Syncing -> {
                    when {
                        !mappedRooms.isNullOrEmpty() -> state.copy(
                            roomsStatus = RoomsStatus.Success(rooms = mappedRooms),
                            loadingState = settledLoadingState(LoadingState.NONE),
                            isEmptyOfflineCache = false,
                            syncStatusUi = nextSyncStatusUi,
                            error = null
                        )

                        syncedData.isFromCache -> {
                            // Empty local cache while awaiting server confirmation: show Updating… in TopBar,
                            // never falsely show "No rooms, create a new one".
                            val nextLoading = when {
                                isManualRefreshInFlight || state.loadingState == LoadingState.REFRESHING ->
                                    LoadingState.REFRESHING
                                state.roomsStatus is RoomsStatus.Success -> LoadingState.NONE
                                else -> LoadingState.LOADING
                            }
                            state.copy(
                                roomsStatus = if (state.roomsStatus is RoomsStatus.Success) {
                                    state.roomsStatus
                                } else {
                                    RoomsStatus.None
                                },
                                loadingState = nextLoading,
                                isEmptyOfflineCache = false,
                                syncStatusUi = nextSyncStatusUi
                            )
                        }

                        else -> state.copy(
                            roomsStatus = RoomsStatus.Success(rooms = mappedRooms.orEmpty()),
                            loadingState = settledLoadingState(LoadingState.NONE),
                            isEmptyOfflineCache = false,
                            syncStatusUi = nextSyncStatusUi,
                            error = null
                        )
                    }
                }

                SyncStatus.Synced -> {
                    state.copy(
                        roomsStatus = RoomsStatus.Success(rooms = mappedRooms.orEmpty()),
                        loadingState = settledLoadingState(LoadingState.NONE),
                        isEmptyOfflineCache = false,
                        syncStatusUi = nextSyncStatusUi,
                        error = null
                    )
                }

                is SyncStatus.Offline -> {
                    if (status.hasCachedData && !mappedRooms.isNullOrEmpty()) {
                        state.copy(
                            roomsStatus = RoomsStatus.Success(rooms = mappedRooms),
                            loadingState = settledLoadingState(LoadingState.NONE),
                            isEmptyOfflineCache = false,
                            syncStatusUi = nextSyncStatusUi
                        )
                    } else {
                        state.copy(
                            roomsStatus = RoomsStatus.None,
                            loadingState = settledLoadingState(LoadingState.NONE),
                            isEmptyOfflineCache = true,
                            syncStatusUi = nextSyncStatusUi
                        )
                    }
                }

                is SyncStatus.Error -> {
                    val errorMessage = mapRoomsSyncExceptionMessage(status.exception)
                    if (status.hasCachedData && !mappedRooms.isNullOrEmpty()) {
                        state.copy(
                            roomsStatus = RoomsStatus.Success(rooms = mappedRooms),
                            loadingState = settledLoadingState(LoadingState.NONE),
                            isEmptyOfflineCache = false,
                            syncStatusUi = nextSyncStatusUi,
                            error = Error(code = null, message = errorMessage)
                        )
                    } else {
                        state.copy(
                            roomsStatus = RoomsStatus.Failure(error = Error(code = null, message = errorMessage)),
                            loadingState = settledLoadingState(LoadingState.NONE),
                            isEmptyOfflineCache = false,
                            syncStatusUi = nextSyncStatusUi
                        )
                    }
                }
            }
        }
    }

    private fun mapRoomsSyncExceptionMessage(exception: AppException): String {
        return when (exception) {
            is CommonException.ConnectionException -> "No internet connection"
            is CommonException.BackendException -> exception.message ?: "Backend error"
            is RoomsException.UnauthorizedRoomActionException -> "You don't have permission to access rooms"
            else -> "Unknown error has occurred"
        }
    }

    fun createRoom(
        name: String,
        password: String? = null,
        settings: SettingsUi
    ) {
        viewModelScope.launch(ioDispatcher) {
            _uiState.update { state ->
                state.copy(loadingState = LoadingState.LOADING)
            }

            val result = createRoomUseCase.invoke(name, password, settings.mapToDomainModel())

            _uiState.update { state ->
                when (result) {
                    is BaseResult.Success -> state.copy(
                        currentRoomDetails = result.data.mapToUiModel(),
                        error = null,
                        loadingState = LoadingState.NONE
                    )

                    is BaseResult.Error -> {
                        val error = when (val exception = result.exception) {
                            is CommonException.ConnectionException -> {
                                Error(code = null, message = "No internet connection")
                            }
                            is CommonException.BackendException -> {
                                Error(code = null, message = exception.message ?: "Backend error")
                            }
                            is RoomsException.RoomWithSameNameAlreadyExistsException -> {
                                Error(code = null, message = "Room with the same name already exists")
                            }
                            is RoomsException.InvalidRoomNameException -> {
                                Error(code = null, message = "Invalid room name")
                            }
                            is RoomsException.InvalidRoomPasswordException -> {
                                Error(code = null, message = "Invalid room password")
                            }
                            is RoomsException.UnauthorizedRoomActionException -> {
                                Error(code = null, message = "You must be signed in to create a room")
                            }
                            else -> {
                                Error(code = null, message = "Unknown error has occurred")
                            }
                        }

                        state.copy(
                            error = error,
                            currentRoomDetails = null,
                            loadingState = LoadingState.NONE
                        )
                    }
                }
            }
        }
    }

    fun loginRoom(roomId: String, password: String?) {
        viewModelScope.launch(ioDispatcher) {
            _uiState.update { state ->
                state.copy(
                    loadingState = LoadingState.LOADING,
                )
            }

            val result = loginRoomUseCase.invoke(roomId, password)

            _uiState.update { state ->
                when (result) {
                    is BaseResult.Success -> state.copy(
                        currentRoomDetails = result.data.mapToUiModel(),
                        error = null,
                        loadingState = LoadingState.NONE
                    )

                    is BaseResult.Error -> {
                        val error = when (val exception = result.exception) {
                            is CommonException.ConnectionException -> {
                                Error(code = null, message = "No internet connection")
                            }
                            is CommonException.BackendException -> {
                                Error(code = null, message = exception.message ?: "Backend error")
                            }
                            RoomsException.RoomPasswordIsWrongException -> {
                                Error(code = null, message = "Room password is wrong")
                            }
                            RoomsException.RoomNotFoundException -> {
                                Error(code = null, message = "Room no longer exists")
                            }
                            else -> {
                                Error(code = null, message = "Unknown error has occurred")
                            }
                        }

                        state.copy(
                            error = error,
                            currentRoomDetails = null,
                            loadingState = LoadingState.NONE
                        )
                    }
                }
            }
        }
    }

    fun deleteRoom(id: String) {
        viewModelScope.launch(ioDispatcher) {
            _uiState.update { state ->
                state.copy(
                    loadingState = LoadingState.LOADING
                )
            }

            val result = deleteRoomUseCase.invoke(id)

            _uiState.update { state ->
                when (result) {
                    is BaseResult.Success -> state.copy(
                        roomsStatus = when (val status = state.roomsStatus) {
                            is RoomsStatus.Success -> RoomsStatus.Success(
                                rooms = status.rooms.filter { room -> room.id != id }
                            )
                            else -> status
                        },
                        error = null,
                        loadingState = LoadingState.NONE
                    )

                    is BaseResult.Error -> {
                        val error = when (val exception = result.exception) {
                            is CommonException.ConnectionException -> {
                                Error(code = null, message = "No internet connection")
                            }
                            is CommonException.BackendException -> {
                                Error(code = null, message = exception.message ?: "Backend error")
                            }
                            RoomsException.RoomNotFoundException -> {
                                Error(code = null, message = "Room no longer exists")
                            }
                            RoomsException.UnauthorizedRoomActionException -> {
                                Error(code = null, message = "Only the room administrator can delete this room")
                            }
                            else -> {
                                Error(code = null, message = "Unknown error has occurred")
                            }
                        }

                        state.copy(
                            error = error,
                            currentRoomDetails = null,
                            loadingState = LoadingState.NONE
                        )
                    }
                }
            }
        }
    }

    fun toggleCreateRoomBottomSheet(isOpen: Boolean) {
        _uiState.update { state -> state.copy(isCreateRoomBottomSheetOpen = isOpen) }
    }

    fun clearCurrentRoomDetails() {
        _uiState.update { state -> state.copy(currentRoomDetails = null) }
    }

    fun encodeRoomDetailsToString(): String? {
        _uiState.value.currentRoomDetails?.let { roomDetails ->
            try {
                val roomDetailsJson = Json.encodeToString(
                    serializer = RoomDetailsUi.serializer(),
                    value = roomDetails
                )

                return roomDetailsJson
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(error = Error(null, "An error has occurred"))
                }
                return null
            }
        } ?: return null
    }
}
