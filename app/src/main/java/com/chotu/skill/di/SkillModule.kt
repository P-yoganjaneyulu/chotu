package com.chotu.skill.di

import android.content.Context
import com.chotu.core.eventbus.EventBus
import com.chotu.platform.AccessibilityController
import com.chotu.sensors.ScreenSensor
import com.chotu.skill.builtin.AlarmSkill
import com.chotu.skill.builtin.CalculatorSkill
import com.chotu.skill.builtin.ContactSkill
import com.chotu.skill.builtin.ReminderSkill
import com.chotu.skill.builtin.WeatherSkill
import com.chotu.skill.host.SkillRegistry
import com.chotu.voice.PreferencesManager
import dagger.Module
import dagger.Provides
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@javax.inject.Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class SkillHttpClient

/**
 * Skill module providing skill registry and built-in skills.
 * 
 * Architecture: Infrastructure Layer - provides OkHttpClient for skills that need network access.
 */
@Module
@dagger.hilt.InstallIn(SingletonComponent::class)
object SkillModule {

    /**
     * Provides OkHttpClient for skill network operations.
     */
    @Provides
    @Singleton
    @SkillHttpClient
    fun provideSkillOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    @Provides
    @Singleton
    fun provideSkillRegistry(
        eventBus: EventBus,
        preferencesManager: PreferencesManager
    ): SkillRegistry = SkillRegistry(eventBus, preferencesManager)

    @Provides
    fun provideCalculatorSkill(): CalculatorSkill = CalculatorSkill()

    @Provides
    fun provideReminderSkill(): ReminderSkill = ReminderSkill()

    @Provides
    fun provideWeatherSkill(
        httpClient: OkHttpClient
    ): WeatherSkill = WeatherSkill(httpClient)

    @Provides
    fun provideAlarmSkill(
        @ApplicationContext context: Context
    ): AlarmSkill = AlarmSkill(context)

    @Provides
    fun provideContactSkill(
        @ApplicationContext context: Context
    ): ContactSkill = ContactSkill(context)
}
