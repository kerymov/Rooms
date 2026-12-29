package com.kerymov.domain_common_speedcubing.utils

import com.kerymov.domain_common_speedcubing.models.Event
import com.kerymov.domain_common_speedcubing.models.Scramble

interface ScrambleGenerator {
    suspend fun generateScramble(event: Event): Scramble
    suspend fun generateScrambleText(event: Event): String
    suspend fun renderScrambleSvg(event: Event, scramble: String): String
}
