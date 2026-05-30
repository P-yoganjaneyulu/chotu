package com.chotu.di

import android.content.Context
import com.chotu.agent.*
import com.chotu.agent.adapter.ToolAdapter
import com.chotu.agent.executor.ToolExecutor
import com.chotu.agent.index.ToolSearchIndex
import com.chotu.agent.session.SessionManager
import com.chotu.voice.PreferencesManager
import com.chotu.voice.VoiceManager
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

/**
 * Agent module providing Hilt bindings for LLM-as-Router components.
 * 
 * Note: Classes with @Inject constructors are auto-provided by Hilt.
 * Only external dependencies like OkHttpClient need explicit @Provides.
 */
@Module
@InstallIn(SingletonComponent::class)
object AgentModule {

    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)  // FIX: Add request-level timeout
        .build()
}
