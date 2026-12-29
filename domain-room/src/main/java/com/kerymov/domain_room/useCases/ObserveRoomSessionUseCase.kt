package com.kerymov.domain_room.useCases

import com.kerymov.domain_core.sync.SyncedData
import com.kerymov.domain_room.models.RoomSessionEvent
import com.kerymov.domain_room.repository.RoomRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class ObserveRoomSessionUseCase @Inject constructor(
    private val roomRepository: RoomRepository
) {
    operator fun invoke(roomId: String): Flow<SyncedData<RoomSessionEvent>> {
        return roomRepository.observeRoomSession(roomId)
    }
}
