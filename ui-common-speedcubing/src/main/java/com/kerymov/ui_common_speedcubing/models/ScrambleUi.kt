package com.kerymov.ui_common_speedcubing.models

import kotlinx.serialization.Serializable

@Serializable
data class ScrambleUi(
    val scramble: String,
    val imageSvg: String? = null,
)
