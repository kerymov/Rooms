package com.kerymov.domain_room.useCases

import com.kerymov.domain_core.utils.BaseResult
import com.kerymov.domain_room.models.NewSolveResult
import com.kerymov.domain_room.repository.RoomRepository
import javax.inject.Inject

class SendSolveResultUseCase @Inject constructor(
    private val roomRepository: RoomRepository
) {
    suspend operator fun invoke(result: NewSolveResult): BaseResult<Unit> {
        return roomRepository.submitSolveResult(result)
    }
}
