package com.kerymov.domain_rooms.useCases

import com.kerymov.domain_core.utils.BaseResult
import com.kerymov.domain_rooms.repository.RoomsRepository
import javax.inject.Inject

class RefreshRoomsUseCase @Inject constructor(
    private val repository: RoomsRepository
) {

    suspend operator fun invoke(): BaseResult<Unit> = repository.refreshRooms()
}
