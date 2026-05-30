package com.chotu.di

import javax.inject.Qualifier
import kotlin.annotation.AnnotationRetention

/**
 * Qualifier annotation for Intent Engine coroutine scope.
 * 
 * This annotation is separated to avoid circular dependencies:
 * 
 * Previous dependency chain that caused issues:
 *   AppModule → StateCore → IntentEngine → ToolsModule → IntentEngineScope → AppModule
 * 
 * Solution: Annotation is defined in its own file, and ScopeModule provides
 * the actual CoroutineScope instance using this qualifier.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class IntentEngineScope
