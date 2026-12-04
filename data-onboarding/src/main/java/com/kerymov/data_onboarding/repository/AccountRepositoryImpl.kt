package com.kerymov.data_onboarding.repository

import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.kerymov.data_onboarding.dataSources.LocalAccountDataSource
import com.kerymov.data_onboarding.dataSources.RemoteAccountDataSource
import com.kerymov.domain_core.exceptions.CommonException
import com.kerymov.domain_core.utils.BaseResult
import com.kerymov.domain_core.utils.coroutines.IoDispatcher
import com.kerymov.domain_onboarding.exceptions.AuthException
import com.kerymov.domain_onboarding.repository.AccountRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AccountRepositoryImpl(
    private val remoteDataSource: RemoteAccountDataSource,
    private val localAccountDataSource: LocalAccountDataSource,
    @IoDispatcher private val dispatcher: CoroutineDispatcher = Dispatchers.IO
) : AccountRepository {

    override suspend fun signInWithEmailAndPassword(email: String, password: String): BaseResult<Unit> {
        return withContext(dispatcher) {
            try {
                val authResult = remoteDataSource.signIn(email, password)
                val firebaseUser = authResult.user
                val token = remoteDataSource.getIdToken()

                if (firebaseUser != null && token != null) {
                    val username = firebaseUser.displayName.takeUnless { it.isNullOrBlank() }
                        ?: firebaseUser.email
                        ?: ""
                    saveUser(username = username, token = token, expiresIn = 3600)
                    BaseResult.Success(Unit)
                } else {
                    BaseResult.Error(CommonException.UnknownException)
                }
            } catch (e: FirebaseAuthInvalidCredentialsException) {
                BaseResult.Error(AuthException.InvalidCredentialsException)
            } catch (e: FirebaseAuthInvalidUserException) {
                BaseResult.Error(AuthException.InvalidCredentialsException)
            } catch (e: Exception) {
                BaseResult.Error(CommonException.ConnectionException(e))
            }
        }
    }

    override suspend fun signUpWithEmailAndPassword(
        email: String,
        password: String,
        passwordConfirm: String,
        username: String
    ): BaseResult<Unit> {
        return withContext(dispatcher) {
            try {
                val authResult = remoteDataSource.signUp(email, password, username)
                val firebaseUser = authResult.user
                val token = remoteDataSource.getIdToken()

                if (firebaseUser != null && token != null) {
                    val displayName = username.ifBlank { firebaseUser.email ?: "" }
                    saveUser(username = displayName, token = token, expiresIn = 3600)
                    BaseResult.Success(Unit)
                } else {
                    BaseResult.Error(CommonException.UnknownException)
                }
            } catch (e: FirebaseAuthUserCollisionException) {
                BaseResult.Error(AuthException.UserAlreadyExistsException)
            } catch (e: FirebaseAuthWeakPasswordException) {
                BaseResult.Error(AuthException.InvalidCredentialsException)
            } catch (e: Exception) {
                BaseResult.Error(CommonException.ConnectionException(e))
            }
        }
    }

    private suspend fun saveUser(username: String, token: String, expiresIn: Int) {
        localAccountDataSource.saveUser(
            username = username,
            authToken = token,
            expiresIn = expiresIn
        )
    }
}

