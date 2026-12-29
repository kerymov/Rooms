package com.kerymov.data_common_speedcubing.models

data class SolveDto(
    val solveNumber: Int,
    val scramble: String,
    val imageSvg: String? = null,
    val results: List<ResultDto>
)
