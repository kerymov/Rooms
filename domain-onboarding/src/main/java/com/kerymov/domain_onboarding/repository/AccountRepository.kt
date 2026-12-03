package com.kerymov.domain_onboarding.repository

import com.kerymov.domain_core.utils.BaseResult

interface AccountRepository {

    suspend fun signInWithEmailAndPassword(email: String, password: String): BaseResult<Unit>
    suspend fun signUpWithEmailAndPassword(email: String, password: String, passwordConfirm: String, username: String): BaseResult<Unit>
}