package com.kerymov.data_onboarding.dataSources

import com.google.firebase.auth.AuthResult
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.UserProfileChangeRequest
import com.kerymov.data_onboarding.models.UserAuthResponse
import com.kerymov.data_onboarding.models.UserSignInRequest
import com.kerymov.data_onboarding.models.UserSignUpRequest
import com.kerymov.data_onboarding.service.AccountApi
import kotlinx.coroutines.tasks.await
import retrofit2.Response
import javax.inject.Inject

class RemoteAccountDataSource @Inject constructor(
    private val firebaseAuth: FirebaseAuth
) {
    suspend fun signIn(email: String, password: String): AuthResult {
        return firebaseAuth.signInWithEmailAndPassword(email, password).await()
    }

    suspend fun signUp(email: String, password: String, username: String): AuthResult {
        val authResult = firebaseAuth.createUserWithEmailAndPassword(email, password).await()
        val profileUpdates = UserProfileChangeRequest.Builder()
            .setDisplayName(username)
            .build()
        authResult.user?.updateProfile(profileUpdates)?.await()
        return authResult
    }

    suspend fun getIdToken(): String? {
        return firebaseAuth.currentUser?.getIdToken(true)?.await()?.token
    }
}