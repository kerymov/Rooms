package com.kerymov.data_common_speedcubing.models

data class ResultDto(
    val userUid: String = "",
    val userName: String,
    val time: Long,
    val penalty: Int
)
