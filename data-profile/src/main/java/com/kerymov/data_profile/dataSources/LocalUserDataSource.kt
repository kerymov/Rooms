package com.kerymov.data_profile.dataSources

import com.google.firebase.auth.FirebaseAuth
import com.kerymov.domain_core.model.User
import com.kerymov.domain_core.preferences.Preferences
import kotlinx.coroutines.flow.Flow

class LocalUserDataSource(
    private val preferences: Preferences,
    private val firebaseAuth: FirebaseAuth
) {
    fun getUser(): Flow<User?> = preferences.user

    suspend fun signOut() {
        firebaseAuth.signOut()
        preferences.clear()
    }
}