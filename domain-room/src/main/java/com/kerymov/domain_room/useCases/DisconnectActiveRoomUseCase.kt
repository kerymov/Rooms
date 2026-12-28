package com.kerymov.domain_room.useCases

import com.kerymov.domain_core.utils.BaseResult
import com.kerymov.domain_room.repository.RoomRepository
import javax.inject.Inject

class DisconnectActiveRoomUseCase @Inject constructor(
    private val roomRepository: RoomRepository
) {
    suspend operator fun invoke(): BaseResult<Unit> {
        return roomRepository.disconnectActiveRoomIfAny()
    }
}
