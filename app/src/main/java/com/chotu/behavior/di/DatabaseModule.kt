package com.chotu.behavior.di

import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Hilt DI Module for Database configuration.
 * Database and all DAOs are provided by BehaviorEngineModule.
 */
@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    // Database and DAOs are provided by BehaviorEngineModule
}
