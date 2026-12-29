package com.kerymov.domain_rooms.repository

import com.kerymov.domain_core.sync.SyncedData
import com.kerymov.domain_core.utils.BaseResult
import com.kerymov.domain_rooms.models.Room
import com.kerymov.domain_rooms.models.RoomDetails
import com.kerymov.domain_rooms.models.RoomSettings
import kotlinx.coroutines.flow.Flow

interface RoomsRepository {

    val allRooms: Flow<SyncedData<List<Room>>>

    suspend fun refreshRooms(): BaseResult<Unit>

    suspend fun createRoom(
        name: String,
        password: String?,
        settings: RoomSettings
    ): BaseResult<RoomDetails>

    suspend fun loginRoom(
        roomId: String,
        password: String?
    ): BaseResult<RoomDetails>

    suspend fun deleteRoom(id: String): BaseResult<Boolean>
}