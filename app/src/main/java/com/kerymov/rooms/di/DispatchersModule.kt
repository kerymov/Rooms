package com.kerymov.rooms.di

import com.kerymov.domain_core.utils.coroutines.DefaultDispatcher
import com.kerymov.domain_core.utils.coroutines.IoDispatcher
import com.kerymov.domain_core.utils.coroutines.MainDispatcher
import com.kerymov.domain_core.utils.coroutines.MainImmediateDispatcher
import com.kerymov.domain_core.utils.coroutines.UnconfinedDispatcher
import com.kerymov.rooms.BuildConfig
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import javax.inject.Named
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DispatchersModule {

    @Provides
    @Singleton
    @IoDispatcher
    fun provideIoDispatcher() : CoroutineDispatcher = Dispatchers.IO

    @Provides
    @Singleton
    @DefaultDispatcher
    fun provideDefaultDispatcher() : CoroutineDispatcher = Dispatchers.Default

    @Provides
    @Singleton
    @MainDispatcher
    fun provideMainDispatcher() : CoroutineDispatcher = Dispatchers.Main

    @Provides
    @Singleton
    @MainImmediateDispatcher
    fun provideMainImmediateDispatcher() : CoroutineDispatcher = Dispatchers.Main.immediate

    @Provides
    @Singleton
    @UnconfinedDispatcher
    fun provideUnconfinedDispatcher() : CoroutineDispatcher = Dispatchers.Unconfined

    @Provides
    @Singleton
    @Named("isDebug")
    fun provideIsDebug(): Boolean = BuildConfig.DEBUG
}