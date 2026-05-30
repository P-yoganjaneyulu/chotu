package com.chotu.platform.execution.di

import android.content.Context
import com.chotu.platform.AccessibilityController
import com.chotu.platform.execution.InputExecutionService
import com.chotu.platform.execution.ScreenStateCapture
import com.chotu.platform.execution.ScreenshotService
import com.chotu.platform.execution.SemanticTreeBuilder
import com.chotu.platform.execution.shizuku.ActivityIdentityService
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Hilt module for Execution layer dependencies.
 * Provides singleton instances of all execution components.
 *
 * Architecture:
 * ```
 * ScreenStateCapture (orchestrator)
 *   ├── ActivityIdentityService (Shizuku Binder IPC)
 *   ├── SemanticTreeBuilder (AccessibilityService)
 *   └── ScreenshotService (screencap/MediaProjection)
 *
 * InputExecutionService (action executor)
 *   ├── AccessibilityService.performAction()
 *   └── ShizukuShellExecutor (shell commands)
 * ```
 */
@Module
@InstallIn(SingletonComponent::class)
object ExecutionModule {
    
    /**
     * Provides the SemanticTreeBuilder.
     * Depends on AccessibilityController for screen access.
     */
    @Provides
    @Singleton
    fun provideSemanticTreeBuilder(
        accessibilityController: AccessibilityController
    ): SemanticTreeBuilder = SemanticTreeBuilder(accessibilityController)
    
    /**
     * Provides the ActivityIdentityService.
     * Uses Shizuku Binder IPC for activity identification.
     */
    @Provides
    @Singleton
    fun provideActivityIdentityService(): ActivityIdentityService =
        ActivityIdentityService()
    
    /**
     * Provides the ScreenshotService.
     * Handles screenshot capture via Shizuku or MediaProjection.
     */
    @Provides
    @Singleton
    fun provideScreenshotService(
        @ApplicationContext context: Context
    ): ScreenshotService = ScreenshotService(context)
    
    /**
     * Provides the InputExecutionService.
     * Coordinates action execution with priority fallback.
     */
    @Provides
    @Singleton
    fun provideInputExecutionService(
        accessibilityController: AccessibilityController
    ): InputExecutionService = InputExecutionService(accessibilityController)
    
    /**
     * Provides the ScreenStateCapture orchestrator.
     * Main entry point for VLM input generation.
     */
    @Provides
    @Singleton
    fun provideScreenStateCapture(
        @ApplicationContext context: Context,
        accessibilityController: AccessibilityController
    ): ScreenStateCapture = ScreenStateCapture(context, accessibilityController)
}
