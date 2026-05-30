package com.chotu.macro.di

import android.content.Context
import androidx.room.Room
import com.chotu.core.eventbus.EventBus
import com.chotu.macro.data.local.MacroDatabase
import com.chotu.macro.data.local.dao.MacroDao
import com.chotu.macro.data.repository.MacroRepository
import com.chotu.macro.domain.usecase.DeleteMacroUseCase
import com.chotu.macro.domain.usecase.ListMacrosUseCase
import com.chotu.macro.domain.usecase.PlayMacroUseCase
import com.chotu.macro.domain.usecase.RecordMacroUseCase
import com.chotu.macro.domain.usecase.UpdateMacroUseCase
import com.chotu.macro.playback.GestureExecutor
import com.chotu.macro.playback.MacroPlayer
import com.chotu.macro.service.MacroRecorder
import com.chotu.macro.service.SensitiveDataFilter
import com.chotu.macro.voice.MacroVoiceCommandProcessor
import com.chotu.platform.AccessibilityController
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Hilt module providing macro system dependencies.
 * Installs into SingletonComponent for application-wide singleton instances.
 */
@Module
@InstallIn(SingletonComponent::class)
object MacroModule {

    // ==========================================================================
    // Database
    // ==========================================================================

    /**
     * Provides the macro database instance.
     * Uses Room with SQLCipher for encrypted storage.
     */
    @Provides
    @Singleton
    fun provideMacroDatabase(
        @ApplicationContext context: Context
    ): MacroDatabase {
        return Room.databaseBuilder(
            context,
            MacroDatabase::class.java,
            MacroDatabase.DATABASE_NAME
        )
            .fallbackToDestructiveMigration()
            .build()
    }

    /**
     * Provides the macro DAO for database operations.
     */
    @Provides
    @Singleton
    fun provideMacroDao(database: MacroDatabase): MacroDao {
        return database.macroDao()
    }

    // ==========================================================================
    // Repository
    // ==========================================================================

    /**
     * Provides the macro repository.
     */
    @Provides
    @Singleton
    fun provideMacroRepository(
        macroDao: MacroDao
    ): MacroRepository {
        return MacroRepository(macroDao)
    }

    // ==========================================================================
    // Services
    // ==========================================================================

    /**
     * Provides the sensitive data filter.
     */
    @Provides
    @Singleton
    fun provideSensitiveDataFilter(): SensitiveDataFilter {
        return SensitiveDataFilter()
    }

    /**
     * Provides the macro recorder.
     */
    @Provides
    @Singleton
    fun provideMacroRecorder(
        macroRepository: MacroRepository,
        sensitiveDataFilter: SensitiveDataFilter
    ): MacroRecorder {
        return MacroRecorder(macroRepository, sensitiveDataFilter)
    }

    // ==========================================================================
    // Playback
    // ==========================================================================

    /**
     * Provides the gesture executor.
     */
    @Provides
    @Singleton
    fun provideGestureExecutor(
        accessibilityController: AccessibilityController
    ): GestureExecutor {
        return GestureExecutor(accessibilityController)
    }

    /**
     * Provides the macro player.
     */
    @Provides
    @Singleton
    fun provideMacroPlayer(
        macroRepository: MacroRepository,
        gestureExecutor: GestureExecutor,
        analyticsTracker: com.chotu.analytics.AnalyticsTracker
    ): MacroPlayer {
        return MacroPlayer(macroRepository, gestureExecutor, analyticsTracker)
    }

    // ==========================================================================
    // Use Cases
    // ==========================================================================

    /**
     * Provides the record macro use case.
     */
    @Provides
    @Singleton
    fun provideRecordMacroUseCase(
        macroRecorder: MacroRecorder,
        macroRepository: MacroRepository
    ): RecordMacroUseCase {
        return RecordMacroUseCase(macroRecorder, macroRepository)
    }

    /**
     * Provides the play macro use case.
     */
    @Provides
    @Singleton
    fun providePlayMacroUseCase(
        macroRepository: MacroRepository,
        macroPlayer: MacroPlayer
    ): PlayMacroUseCase {
        return PlayMacroUseCase(macroRepository, macroPlayer)
    }

    /**
     * Provides the list macros use case.
     */
    @Provides
    @Singleton
    fun provideListMacrosUseCase(
        macroRepository: MacroRepository
    ): ListMacrosUseCase {
        return ListMacrosUseCase(macroRepository)
    }

    /**
     * Provides the delete macro use case.
     */
    @Provides
    @Singleton
    fun provideDeleteMacroUseCase(
        macroRepository: MacroRepository
    ): DeleteMacroUseCase {
        return DeleteMacroUseCase(macroRepository)
    }

    /**
     * Provides the update macro use case.
     */
    @Provides
    @Singleton
    fun provideUpdateMacroUseCase(
        macroRepository: MacroRepository
    ): UpdateMacroUseCase {
        return UpdateMacroUseCase(macroRepository)
    }

    // ==========================================================================
    // Voice
    // ==========================================================================

    /**
     * Provides the macro voice command processor.
     */
    @Provides
    @Singleton
    fun provideMacroVoiceCommandProcessor(
        macroRecorder: MacroRecorder,
        macroPlayer: MacroPlayer,
        macroRepository: MacroRepository,
        eventBus: EventBus
    ): MacroVoiceCommandProcessor {
        return MacroVoiceCommandProcessor(
            macroRecorder,
            macroPlayer,
            macroRepository,
            eventBus
        )
    }
}
