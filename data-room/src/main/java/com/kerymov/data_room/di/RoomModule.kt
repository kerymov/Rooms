package com.kerymov.data_room.di

import com.google.firebase.firestore.FirebaseFirestore
import com.kerymov.data_common_speedcubing.scrambler.TNoodleScrambleGenerator
import com.kerymov.data_core.firestore.FirestoreExceptionMapper
import com.kerymov.data_room.dataSources.RemoteRoomDataSource
import com.kerymov.data_room.repository.RoomRepositoryImpl
import com.kerymov.domain_common_speedcubing.utils.ScrambleGenerator
import com.kerymov.domain_core.sync.NetworkMonitor
import com.kerymov.domain_core.sync.SyncStateCombiner
import com.kerymov.domain_core.user.UserProvider
import com.kerymov.domain_core.utils.coroutines.DefaultDispatcher
import com.kerymov.domain_core.utils.coroutines.IoDispatcher
import com.kerymov.domain_room.repository.RoomRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object RoomModule {

    @Provides
    @Singleton
    fun provideScrambleGenerator(
        @DefaultDispatcher defaultDispatcher: CoroutineDispatcher
    ): ScrambleGenerator {
        return TNoodleScrambleGenerator(defaultDispatcher)
    }

    @Provides
    @Singleton
    fun provideRemoteRoomDataSource(
        firestore: FirebaseFirestore
    ): RemoteRoomDataSource {
        return RemoteRoomDataSource(firestore)
    }

    @Provides
    @Singleton
    fun provideRoomRepository(
        remoteRoomDataSource: RemoteRoomDataSource,
        scrambleGenerator: ScrambleGenerator,
        userProvider: UserProvider,
        networkMonitor: NetworkMonitor,
        syncStateCombiner: SyncStateCombiner,
        firestoreExceptionMapper: FirestoreExceptionMapper,
        @IoDispatcher ioDispatcher: CoroutineDispatcher
    ): RoomRepository {
        return RoomRepositoryImpl(
            remoteDataSource = remoteRoomDataSource,
            scrambleGenerator = scrambleGenerator,
            userProvider = userProvider,
            networkMonitor = networkMonitor,
            syncStateCombiner = syncStateCombiner,
            firestoreExceptionMapper = firestoreExceptionMapper,
            ioDispatcher = ioDispatcher
        )
    }
}
