package com.kerymov.data_core.di

import android.content.Context
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.kerymov.data_core.firestore.FirestoreExceptionMapper
import com.kerymov.data_core.mappers.NetworkResultMapper
import com.kerymov.data_core.mappers.UserMapper
import com.kerymov.data_core.network.AndroidNetworkMonitor
import com.kerymov.data_core.preferences.PreferencesImpl
import com.kerymov.data_core.utils.AuthTokenProviderImpl
import com.kerymov.data_core.utils.UserProviderImpl
import com.kerymov.domain_core.auth.AuthTokenProvider
import com.kerymov.domain_core.preferences.Preferences
import com.kerymov.domain_core.sync.NetworkMonitor
import com.kerymov.domain_core.sync.SyncStateCombiner
import com.kerymov.domain_core.user.UserProvider
import com.kerymov.domain_core.utils.coroutines.ApplicationScope
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DataModule {

    @Provides
    @Singleton
    fun provideFirebaseAuth(): FirebaseAuth = FirebaseAuth.getInstance()

    @Provides
    @Singleton
    fun provideFirebaseFirestore(): FirebaseFirestore = FirebaseFirestore.getInstance()

    @Provides
    @Singleton
    fun provideAuthTokenProvider(
        preferences: Preferences,
        firebaseAuth: FirebaseAuth
    ): AuthTokenProvider {
        return AuthTokenProviderImpl(preferences, firebaseAuth)
    }

    @Provides
    @Singleton
    fun provideUserProvider(
        preferences: Preferences,
        firebaseAuth: FirebaseAuth
    ): UserProvider {
        return UserProviderImpl(preferences, firebaseAuth)
    }

    @Provides
    @Singleton
    fun provideUserPreferences(
        @ApplicationContext context: Context,
        mapper: UserMapper
    ): Preferences {
        return PreferencesImpl(context, mapper)
    }

    @Provides
    @Singleton
    fun provideUserMapper(): UserMapper {
        return UserMapper()
    }

    @Provides
    @Singleton
    fun provideNetworkResultMapper(): NetworkResultMapper {
        return NetworkResultMapper()
    }

    @Provides
    @Singleton
    fun provideNetworkMonitor(
        @ApplicationContext context: Context,
        @ApplicationScope applicationScope: CoroutineScope
    ): NetworkMonitor {
        return AndroidNetworkMonitor(
            context = context,
            applicationScope = applicationScope
        )
    }

    @Provides
    @Singleton
    fun provideSyncStateCombiner(): SyncStateCombiner {
        return SyncStateCombiner()
    }

    @Provides
    @Singleton
    fun provideFirestoreExceptionMapper(): FirestoreExceptionMapper {
        return FirestoreExceptionMapper()
    }
}