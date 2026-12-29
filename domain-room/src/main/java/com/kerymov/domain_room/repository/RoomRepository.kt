package com.kerymov.domain_room.repository

import com.kerymov.domain_common_speedcubing.models.Event
import com.kerymov.domain_common_speedcubing.models.Solve
import com.kerymov.domain_core.sync.SyncedData
import com.kerymov.domain_core.utils.BaseResult
import com.kerymov.domain_room.models.NewSolveResult
import com.kerymov.domain_room.models.RoomSessionEvent
import kotlinx.coroutines.flow.Flow

interface RoomRepository {

    fun observeRoomSession(roomId: String): Flow<SyncedData<RoomSessionEvent>>

    suspend fun fetchSolvesHistory(
        roomId: String,
        beforeSolveNumber: Int? = null,
        limit: Int = 100
    ): BaseResult<List<Solve>>

    suspend fun joinRoom(roomId: String): BaseResult<Unit>

    suspend fun leaveRoom(roomId: String): BaseResult<Unit>

    suspend fun sendHeartbeat(roomId: String): BaseResult<Unit>

    suspend fun pruneStaleUsers(roomId: String): BaseResult<Unit>

    suspend fun submitSolveResult(result: NewSolveResult): BaseResult<Unit>

    suspend fun publishNextRound(
        roomId: String,
        expectedCurrentSolveNumber: Int,
        event: Event
    ): BaseResult<Unit>

    suspend fun acknowledgeScramble(roomId: String, solveNumber: Int): BaseResult<Unit>

    suspend fun forceNewRound(roomId: String, event: Event): BaseResult<Unit>

    suspend fun removeUser(roomId: String, targetUserUid: String): BaseResult<Unit>

    suspend fun transferAdminRights(roomId: String, targetUserUid: String): BaseResult<Unit>

    suspend fun deleteRoom(roomId: String): BaseResult<Unit>

    suspend fun prewarmNextScramble(event: Event)

    suspend fun disconnectActiveRoomIfAny(): BaseResult<Unit>
}
