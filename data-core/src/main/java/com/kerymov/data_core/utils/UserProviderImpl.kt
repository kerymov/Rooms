package com.kerymov.data_core.utils

import com.google.firebase.auth.FirebaseAuth
import com.kerymov.domain_core.preferences.Preferences
import com.kerymov.domain_core.user.UserProvider
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

class UserProviderImpl(
    preferences: Preferences,
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) : UserProvider {

    override val username: Flow<String?> = preferences.user
        .map { it?.username ?: auth.currentUser?.displayName ?: auth.currentUser?.email?.substringBefore("@") }
        .distinctUntilChanged()

    override val userUid: Flow<String?> = callbackFlow {
        trySend(auth.currentUser?.uid)
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            trySend(firebaseAuth.currentUser?.uid)
        }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }.distinctUntilChanged()
}
