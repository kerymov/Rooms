package com.kerymov.ui_common_speedcubing.models

import kotlinx.serialization.Serializable

@Serializable
data class ResultUi(
    val userUid: String = "",
    val userName: String,
    val time: Long,
    val penalty: PenaltyUi
)
