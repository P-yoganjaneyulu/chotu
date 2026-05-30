package com.chotu.di

import android.content.Context
import com.chotu.core.memory.WorkingMemory
import com.chotu.platform.AccessibilityController
import com.chotu.safety.AutonomousGuard
import com.chotu.safety.ExecutionGuard
import com.chotu.safety.HealthGuard
import com.chotu.safety.IntentGuard
import com.chotu.safety.ScreenGuard
import com.chotu.voice.TtsEngine
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Safety module providing all guard components for Chotu's safety layer.
 * Guards protect against unsafe operations and enforce safety policies.
 */
@Module
@InstallIn(SingletonComponent::class)
object SafetyModule {

    @Provides
    @Singleton
    fun provideAccessibilityController(): AccessibilityController = AccessibilityController()

    @Provides
    @Singleton
    fun provideHealthGuard(@ApplicationContext context: Context): HealthGuard = HealthGuard(context)

    @Provides
    @Singleton
    fun provideScreenGuard(): ScreenGuard = ScreenGuard()

    @Provides
    @Singleton
    fun provideAutonomousGuard(ttsEngine: TtsEngine): AutonomousGuard = AutonomousGuard(ttsEngine)

    @Provides
    @Singleton
    fun provideIntentGuard(workingMemory: WorkingMemory): IntentGuard = IntentGuard(workingMemory)

    @Provides
    @Singleton
    fun provideExecutionGuard(
        health: HealthGuard,
        screen: ScreenGuard,
        intent: IntentGuard,
        autonomousGuard: AutonomousGuard,
        accessibilityController: AccessibilityController
    ): ExecutionGuard = ExecutionGuard(health, screen, intent, autonomousGuard, accessibilityController)
}
