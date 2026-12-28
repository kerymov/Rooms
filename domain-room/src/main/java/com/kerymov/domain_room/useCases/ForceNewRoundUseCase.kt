package com.kerymov.domain_room.useCases

import com.kerymov.domain_common_speedcubing.models.Event
import com.kerymov.domain_core.utils.BaseResult
import com.kerymov.domain_room.repository.RoomRepository
import javax.inject.Inject

class ForceNewRoundUseCase @Inject constructor(
    private val roomRepository: RoomRepository
) {
    suspend operator fun invoke(roomId: String, event: Event): BaseResult<Unit> {
        return roomRepository.forceNewRound(roomId, event)
    }
}
