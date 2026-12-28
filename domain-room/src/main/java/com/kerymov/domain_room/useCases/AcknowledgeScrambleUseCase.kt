package com.kerymov.domain_room.useCases

import com.kerymov.domain_core.utils.BaseResult
import com.kerymov.domain_room.repository.RoomRepository
import javax.inject.Inject

class AcknowledgeScrambleUseCase @Inject constructor(
    private val roomRepository: RoomRepository
) {
    suspend operator fun invoke(roomId: String, solveNumber: Int): BaseResult<Unit> {
        return roomRepository.acknowledgeScramble(roomId, solveNumber)
    }
}
