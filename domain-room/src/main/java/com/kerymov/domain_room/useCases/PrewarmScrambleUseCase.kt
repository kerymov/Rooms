package com.kerymov.domain_room.useCases

import com.kerymov.domain_common_speedcubing.models.Event
import com.kerymov.domain_room.repository.RoomRepository
import javax.inject.Inject

class PrewarmScrambleUseCase @Inject constructor(
    private val roomRepository: RoomRepository
) {
    suspend operator fun invoke(event: Event) {
        roomRepository.prewarmNextScramble(event)
    }
}
