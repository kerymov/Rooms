package com.kerymov.domain_onboarding.useCases

import com.kerymov.domain_core.utils.BaseResult
import com.kerymov.domain_onboarding.repository.AccountRepository
import javax.inject.Inject

class SignInWithEmailAndPasswordUseCase @Inject constructor(
    private val repository: AccountRepository
) {

    suspend fun invoke(email: String, password: String): BaseResult<Unit> {
        return repository.signInWithEmailAndPassword(email, password)
    }
}