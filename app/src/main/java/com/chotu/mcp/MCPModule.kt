package com.chotu.mcp

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@javax.inject.Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class MCPHttpClient

/**
 * Hilt module providing MCP-related dependencies.
 * 
 * Architecture: Infrastructure Layer - provides OkHttpClient for domain classes.
 */
@Module
@dagger.hilt.InstallIn(SingletonComponent::class)
object MCPModule {

    /**
     * Provides OkHttpClient for MCP operations.
     * Separate from VLM client for isolation.
     */
    @Provides
    @Singleton
    @MCPHttpClient
    fun provideMcpOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    /**
     * Provides ConnectionManager for managing MCP server connections.
     */
    @Provides
    @Singleton
    fun provideConnectionManager(
        okHttpClient: OkHttpClient
    ): ConnectionManager {
        return ConnectionManager(okHttpClient)
    }

    /**
     * Provides ToolRegistry for managing MCP tools.
     */
    @Provides
    @Singleton
    fun provideToolRegistry(): ToolRegistry {
        return ToolRegistry()
    }

    /**
     * Provides LocalMCPServer for local MCP tools.
     */
    @Provides
    @Singleton
    fun provideLocalMCPServer(
        @ApplicationContext context: Context
    ): LocalMCPServer {
        return LocalMCPServer(context)
    }

    /**
     * Provides MCPManager for high-level MCP operations.
     */
    @Provides
    @Singleton
    fun provideMCPManager(
        connectionManager: ConnectionManager,
        toolRegistry: ToolRegistry,
        localMCPServer: LocalMCPServer,
        okHttpClient: OkHttpClient
    ): MCPManager {
        return MCPManager(connectionManager, toolRegistry, localMCPServer, okHttpClient)
    }
}
