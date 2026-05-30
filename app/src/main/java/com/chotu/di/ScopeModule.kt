package com.chotu.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Singleton

/**
 * Dedicated module for providing coroutine scopes.
 * Separated from AppModule to avoid circular dependency issues.
 * 
 * Architecture:
 * - IntentEngineScope annotation: IntentEngineScope.kt (standalone)
 * - IntentEngineScope provider: ScopeModule.kt
 */
@Module
@InstallIn(SingletonComponent::class)
object ScopeModule {
    
    /**
     * Provides CoroutineScope for IntentEngine.
     * This separates infrastructure (threading) from business logic.
     * Uses SupervisorJob so child failures don't cancel siblings.
     */
    @Provides
    @Singleton
    @IntentEngineScope
    fun provideIntentEngineScope(): CoroutineScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default
    )
    
    /**
     * Provides CoroutineScope for EventBus operations.
     * Uses limited parallelism (4) to prevent unbounded concurrent operations.
     * 
     * Memory leak fix: Previously emitWithCallback created new CoroutineScope(Dispatchers.Default)
     * on every call, which never got cancelled. This shared scope is properly managed
     * and prevents memory leaks while maintaining bounded parallelism.
     */
    @Provides
    @Singleton
    @EventBusScope
    fun provideEventBusScope(): CoroutineScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default.limitedParallelism(4)
    )
}
