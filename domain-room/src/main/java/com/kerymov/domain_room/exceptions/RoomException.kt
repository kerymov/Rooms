package com.kerymov.domain_room.exceptions

import com.kerymov.domain_core.exceptions.AppException

sealed class RoomException : AppException {
    data object RoomNotFoundException : RoomException()
    data object RoomFullException : RoomException()
    data object NotRoomAdminException : RoomException()
    data object PermissionDeniedException : RoomException()
    data object UserNotInRoomException : RoomException()
    data object RoundAlreadyAdvancedException : RoomException()
    data object UnauthorizedException : RoomException()
}
