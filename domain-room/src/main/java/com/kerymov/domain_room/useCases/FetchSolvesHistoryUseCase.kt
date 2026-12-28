package com.kerymov.domain_room.useCases

import com.kerymov.domain_common_speedcubing.models.Solve
import com.kerymov.domain_core.utils.BaseResult
import com.kerymov.domain_room.repository.RoomRepository
import javax.inject.Inject

class FetchSolvesHistoryUseCase @Inject constructor(
    private val roomRepository: RoomRepository
) {
    suspend operator fun invoke(
        roomId: String,
        beforeSolveNumber: Int? = null,
        limit: Int = 100
    ): BaseResult<List<Solve>> {
        return roomRepository.fetchSolvesHistory(roomId, beforeSolveNumber, limit)
    }
}
