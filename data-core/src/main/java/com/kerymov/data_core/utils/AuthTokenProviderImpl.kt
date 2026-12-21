package com.kerymov.data_core.utils

import com.google.firebase.auth.FirebaseAuth
import com.kerymov.domain_core.auth.AuthTokenProvider
import com.kerymov.domain_core.preferences.Preferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.tasks.await

class AuthTokenProviderImpl(
    private val preferences: Preferences,
    private val firebaseAuth: FirebaseAuth
) : AuthTokenProvider {

    override val authToken: Flow<String?> = flow {
        val freshToken = try {
            firebaseAuth.currentUser?.getIdToken(false)?.await()?.token
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        emit(freshToken ?: preferences.user.firstOrNull()?.authToken)
    }
}