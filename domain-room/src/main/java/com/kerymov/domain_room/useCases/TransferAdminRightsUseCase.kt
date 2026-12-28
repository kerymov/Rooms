package com.kerymov.domain_room.useCases

import com.kerymov.domain_core.utils.BaseResult
import com.kerymov.domain_room.repository.RoomRepository
import javax.inject.Inject

class TransferAdminRightsUseCase @Inject constructor(
    private val roomRepository: RoomRepository
) {
    suspend operator fun invoke(roomId: String, targetUserUid: String): BaseResult<Unit> {
        return roomRepository.transferAdminRights(roomId, targetUserUid)
    }
}
