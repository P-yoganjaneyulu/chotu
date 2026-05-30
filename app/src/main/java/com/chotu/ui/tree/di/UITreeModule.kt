package com.chotu.ui.tree.di

import com.chotu.platform.AccessibilityController
import com.chotu.ui.tree.mapping.CoordinateMapper
import com.chotu.ui.tree.parser.UITreeParser
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Hilt module for UI Tree Awareness dependencies.
 * Provides singleton instances of UI tree components.
 */
@Module
@InstallIn(SingletonComponent::class)
object UITreeModule {

    /**
     * Provides the UI Tree Parser.
     * Depends on AccessibilityController for screen reading.
     */
    @Provides
    @Singleton
    fun provideUITreeParser(
        accessibilityController: AccessibilityController
    ): UITreeParser = UITreeParser(accessibilityController)

    /**
     * Provides the Coordinate Mapper.
     * Used for coordinate transformations.
     */
    @Provides
    @Singleton
    fun provideCoordinateMapper(): CoordinateMapper = CoordinateMapper()
}
