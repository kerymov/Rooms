package com.kerymov.data_onboarding.di

import com.google.firebase.auth.FirebaseAuth
import com.kerymov.data_onboarding.dataSources.LocalAccountDataSource
import com.kerymov.data_onboarding.dataSources.RemoteAccountDataSource
import com.kerymov.data_onboarding.repository.AccountRepositoryImpl
import com.kerymov.domain_core.preferences.Preferences
import com.kerymov.domain_core.utils.coroutines.IoDispatcher
import com.kerymov.domain_onboarding.repository.AccountRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object OnboardingModule {

    @Provides
    @Singleton
    fun provideAccountRepository(
        localDataSource: LocalAccountDataSource,
        remoteDataSource: RemoteAccountDataSource,
        @IoDispatcher dispatcher: CoroutineDispatcher = Dispatchers.IO
    ): AccountRepository {
        return AccountRepositoryImpl(
            remoteDataSource = remoteDataSource,
            localAccountDataSource = localDataSource,
            dispatcher = dispatcher
        )
    }

    @Provides
    @Singleton
    fun provideLocalAccountDataSource(
        preferences: Preferences,
    ): LocalAccountDataSource {
        return LocalAccountDataSource(preferences = preferences)
    }

    @Provides
    @Singleton
    fun provideRemoteAccountDataSource(
        firebaseAuth: FirebaseAuth
    ): RemoteAccountDataSource {
        return RemoteAccountDataSource(firebaseAuth = firebaseAuth)
    }

    @Provides
    @Singleton
    fun provideFirebaseAuth(): FirebaseAuth = FirebaseAuth.getInstance()
}