package com.chotu.di

import com.chotu.core.eventbus.EventBus
import com.chotu.core.state.EventProcessor
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Core module providing fundamental event and state management components.
 * Contains the event bus and event processor.
 * 
 * Note: IntentEngineScope is provided by ScopeModule to avoid circular dependencies.
 * StateCore is provided via @Inject constructor (see com.chotu.core.state.StateCore).
 * 
 * Architecture: Infrastructure Layer - provides execution contexts for domain classes.
 */
@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideEventBus(): EventBus = EventBus()

    @Provides
    @Singleton
    fun provideEventProcessor(): EventProcessor = EventProcessor()
}
