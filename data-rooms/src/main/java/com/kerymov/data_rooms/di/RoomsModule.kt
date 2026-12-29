package com.kerymov.data_rooms.di

import com.google.firebase.firestore.FirebaseFirestore
import com.kerymov.data_core.firestore.FirestoreExceptionMapper
import com.kerymov.data_rooms.dataSources.RemoteRoomsDataSource
import com.kerymov.data_rooms.repository.RoomsRepositoryImpl
import com.kerymov.data_rooms.utils.PasswordHasher
import com.kerymov.domain_core.sync.NetworkMonitor
import com.kerymov.domain_core.sync.SyncStateCombiner
import com.kerymov.domain_core.user.UserProvider
import com.kerymov.domain_core.utils.coroutines.IoDispatcher
import com.kerymov.domain_rooms.repository.RoomsRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object RoomsModule {

    @Provides
    @Singleton
    fun provideRoomsRepository(
        remoteRoomsDataSource: RemoteRoomsDataSource,
        userProvider: UserProvider,
        passwordHasher: PasswordHasher,
        networkMonitor: NetworkMonitor,
        syncStateCombiner: SyncStateCombiner,
        firestoreExceptionMapper: FirestoreExceptionMapper,
        @IoDispatcher ioDispatcher: CoroutineDispatcher
    ): RoomsRepository {
        return RoomsRepositoryImpl(
            remoteDataSource = remoteRoomsDataSource,
            userProvider = userProvider,
            passwordHasher = passwordHasher,
            networkMonitor = networkMonitor,
            syncStateCombiner = syncStateCombiner,
            firestoreExceptionMapper = firestoreExceptionMapper,
            dispatcher = ioDispatcher
        )
    }

    @Provides
    @Singleton
    fun provideRemoteRoomsDataSource(
        firestore: FirebaseFirestore
    ): RemoteRoomsDataSource {
        return RemoteRoomsDataSource(firestore = firestore)
    }

    @Provides
    @Singleton
    fun providePasswordHasher(): PasswordHasher {
        return PasswordHasher()
    }
}
