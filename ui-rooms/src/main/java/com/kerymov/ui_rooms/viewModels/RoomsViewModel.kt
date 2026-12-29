package com.kerymov.ui_rooms.viewModels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kerymov.domain_core.exceptions.CommonException
import com.kerymov.domain_core.utils.BaseResult
import com.kerymov.domain_core.utils.coroutines.IoDispatcher
import com.kerymov.domain_rooms.exceptions.RoomsException
import com.kerymov.domain_rooms.useCases.CreateRoomUseCase
import com.kerymov.domain_rooms.useCases.DeleteRoomUseCase
import com.kerymov.domain_rooms.useCases.GetRoomsUseCase
import com.kerymov.domain_rooms.useCases.LoginRoomUseCase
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
    val error: Error? = null
)

@HiltViewModel
class RoomsViewModel @Inject constructor(
    private val getRoomsUseCase: GetRoomsUseCase,
    private val createRoomUseCase: CreateRoomUseCase,
    private val loginRoomUseCase: LoginRoomUseCase,
    private val deleteRoomUseCase: DeleteRoomUseCase,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {

    private val _uiState = MutableStateFlow(RoomsUiState())
    val uiState: StateFlow<RoomsUiState> = _uiState.asStateFlow()

    private var observeRoomsJob: Job? = null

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
        _uiState.update { state ->
            if (state.loadingState == LoadingState.REFRESHING) {
                state.copy(loadingState = LoadingState.NONE)
            } else {
                state
            }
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
                state.copy(loadingState = nextLoadingState)
            }

            getRoomsUseCase.invoke()
                .catch { e ->
                    _uiState.update { state ->
                        state.copy(
                            roomsStatus = RoomsStatus.Failure(
                                error = Error(
                                    code = null,
                                    message = e.message ?: "Unknown error has occurred"
                                )
                            ),
                            loadingState = LoadingState.NONE
                        )
                    }
                }
                .collect { result ->
                    _uiState.update { state ->
                        when (result) {
                            is BaseResult.Success -> state.copy(
                                roomsStatus = RoomsStatus.Success(
                                    rooms = result.data.map { it.mapToUiModel() }
                                ),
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
                                    is RoomsException.UnauthorizedRoomActionException -> {
                                        Error(code = null, message = "You don't have permission to access rooms")
                                    }
                                    else -> {
                                        Error(code = null, message = "Unknown error has occurred")
                                    }
                                }

                                state.copy(
                                    roomsStatus = RoomsStatus.Failure(error = error),
                                    loadingState = LoadingState.NONE
                                )
                            }
                        }
                    }
                }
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
