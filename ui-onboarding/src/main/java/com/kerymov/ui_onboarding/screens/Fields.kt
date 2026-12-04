package com.kerymov.ui_onboarding.screens

internal enum class Field(
    val placeholder: String,
    val onEmptyErrorMessage: String
) {
    EMAIL("Email", "Email can not be blank"),
    USERNAME("Username", "Username can not be blank"),
    PASSWORD("Password", "Password can not be blank"),
    REPEAT_PASSWORD("Repeat password", "Repeated password can not be blank")
}