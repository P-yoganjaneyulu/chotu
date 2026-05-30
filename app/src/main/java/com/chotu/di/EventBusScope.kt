package com.chotu.di

import javax.inject.Qualifier
import kotlin.annotation.AnnotationRetention

/**
 * Qualifier annotation for EventBus coroutine scope.
 * 
 * Provides a properly managed CoroutineScope with:
 * - SupervisorJob: Child failures don't cancel siblings
 * - Limited parallelism: Prevents unbounded concurrent operations
 * 
 * Memory leak fix: Previously emitWithCallback created unbounded scopes
 * that never got cancelled. Now we use a shared, properly scoped instance.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class EventBusScope
