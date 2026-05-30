package com.chotu.di

import android.content.Context
import com.chotu.core.eventbus.EventBus
import com.chotu.voice.AndroidTtsEngine
import com.chotu.voice.PreferencesManager
import com.chotu.voice.TtsEngine
import com.chotu.voice.VoiceManager
import com.chotu.voice.AudioConfig.CONNECT_TIMEOUT_SECONDS
import com.chotu.voice.AudioConfig.READ_TIMEOUT_SECONDS
import com.chotu.voice.AudioConfig.WRITE_TIMEOUT_SECONDS
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlin.annotation.AnnotationRetention

/**
 * Qualifier for VoiceManager coroutine scope.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class VoiceManagerScope

/**
 * Voice module providing TTS engine and voice management components.
 * Handles all voice output and preference management.
 * 
 * Architecture: Infrastructure Layer - provides execution contexts for domain classes.
 */
@Module
@InstallIn(SingletonComponent::class)
object VoiceModule {

    /**
     * Provides CoroutineScope for VoiceManager.
     * Uses IO dispatcher for network-bound voice operations.
     */
    @Provides
    @Singleton
    @VoiceManagerScope
    fun provideVoiceManagerScope(): CoroutineScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO
    )

    @Provides
    @Singleton
    fun providePreferencesManager(@ApplicationContext context: Context): PreferencesManager =
        PreferencesManager(context)

    @Provides
    @Singleton
    fun provideVoiceManager(
        @ApplicationContext context: Context,
        eventBus: EventBus,
        preferencesManager: PreferencesManager,
        @VoiceManagerScope scope: CoroutineScope
    ): VoiceManager = VoiceManager(context, eventBus, preferencesManager, scope)

    @Provides
    @Singleton
    fun provideAndroidTtsEngine(@ApplicationContext context: Context): AndroidTtsEngine =
        AndroidTtsEngine(context)

    @Provides
    @Singleton
    fun provideTtsEngine(androidTtsEngine: AndroidTtsEngine): TtsEngine = androidTtsEngine
}
