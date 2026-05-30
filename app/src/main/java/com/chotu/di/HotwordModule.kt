package com.chotu.di

import android.content.Context
import com.chotu.core.eventbus.EventBus
import com.chotu.hotword.WakeWordManager
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Hilt module providing wake word detection components.
 */
@Module
@InstallIn(SingletonComponent::class)
object HotwordModule {
    
    @Provides
    @Singleton
    fun provideWakeWordManager(
        @ApplicationContext context: Context,
        eventBus: EventBus
    ): WakeWordManager = WakeWordManager.getInstance(context, eventBus)
}
