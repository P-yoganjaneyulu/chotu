package com.chotu.behavior.di

import android.content.Context
import com.chotu.behavior.algorithm.ConfidenceScorer
import com.chotu.behavior.algorithm.DecayFunction
import com.chotu.behavior.algorithm.EventClusterer
import com.chotu.behavior.algorithm.PatternPromotionEngine
import com.chotu.behavior.algorithm.SequenceMiner
import com.chotu.behavior.algorithm.TemporalPatternDetector
import com.chotu.behavior.BehaviorEngineController
import com.chotu.behavior.coldstart.ColdStartStrategy
import com.chotu.behavior.worker.BehaviorWorkManager
import com.chotu.behavior.data.local.BehaviorDatabase
import com.chotu.behavior.data.local.EventDao
import com.chotu.behavior.data.local.HabitDao
import com.chotu.behavior.data.local.PatternDao
import com.chotu.behavior.data.local.ProfileDao
import com.chotu.behavior.data.local.SequenceDao
import com.chotu.behavior.data.repository.EventRepository
import com.chotu.behavior.data.repository.HabitRepository
import com.chotu.behavior.data.repository.PatternRepository
import com.chotu.behavior.data.repository.ProfileRepository
import com.chotu.behavior.data.repository.SequenceRepository
import com.chotu.behavior.engine.EnsembleScorer
import com.chotu.behavior.engine.HabitBasedPredictor
import com.chotu.behavior.engine.PredictionEngine
import com.chotu.behavior.engine.RuleBasedPredictor
import com.chotu.behavior.engine.SequencePredictor
import com.chotu.behavior.integration.VLMContextEnricher
import com.chotu.behavior.privacy.ConsentManager
import com.chotu.behavior.privacy.DPDPCompliance
import com.chotu.behavior.privacy.EncryptionService
import com.chotu.behavior.privacy.HashingService
import com.chotu.behavior.BehaviorExecutor
import com.chotu.behavior.SkillBulkhead
import com.chotu.behavior.service.EventAbstractionService
import com.chotu.behavior.service.ExplicitBehaviorHandler
import com.chotu.behavior.service.SignalFilter
import com.chotu.behavior.signal.AccessibilitySignalSource
import com.chotu.behavior.weight.ThompsonSamplingWeightManager
import com.chotu.behavior.weight.WeightedPredictionScorer
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Named
import javax.inject.Singleton

/**
 * Hilt DI Module for Behavior Engine.
 * Provides all singleton dependencies.
 */
@Module
@InstallIn(SingletonComponent::class)
object BehaviorEngineModule {
    
    // ==================== Privacy Services ====================
    
    @Provides
    @Singleton
    fun provideEncryptionService(): EncryptionService {
        return EncryptionService()
    }
    
    @Provides
    @Singleton
    fun provideHashingService(): HashingService {
        return HashingService()
    }
    
    @Provides
    @Singleton
    fun provideConsentManager(
        @ApplicationContext context: Context
    ): ConsentManager {
        return ConsentManager(context)
    }
    
    // ==================== Database ====================
    
    @Provides
    @Singleton
    @Named("behavior_database")
    fun provideBehaviorDatabase(
        @ApplicationContext context: Context
    ): BehaviorDatabase {
        return BehaviorDatabase.createDefault(context)
    }
    
    // ==================== DAOs ====================
    
    @Provides
    @Singleton
    fun provideEventDao(
        @Named("behavior_database") database: BehaviorDatabase
    ): EventDao {
        return database.eventDao()
    }
    
    @Provides
    @Singleton
    fun providePatternDao(
        @Named("behavior_database") database: BehaviorDatabase
    ): PatternDao {
        return database.patternDao()
    }
    
    @Provides
    @Singleton
    fun provideHabitDao(
        @Named("behavior_database") database: BehaviorDatabase
    ): HabitDao {
        return database.habitDao()
    }
    
    @Provides
    @Singleton
    fun provideSequenceDao(
        @Named("behavior_database") database: BehaviorDatabase
    ): SequenceDao {
        return database.sequenceDao()
    }
    
    @Provides
    @Singleton
    fun provideProfileDao(
        @Named("behavior_database") database: BehaviorDatabase
    ): ProfileDao {
        return database.profileDao()
    }
    
    // ==================== Repositories ====================
    
    @Provides
    @Singleton
    fun provideEventRepository(
        eventDao: EventDao
    ): EventRepository {
        return EventRepository(eventDao)
    }
    
    @Provides
    @Singleton
    fun providePatternRepository(
        patternDao: PatternDao
    ): PatternRepository {
        return PatternRepository(patternDao)
    }
    
    @Provides
    @Singleton
    fun provideHabitRepository(
        habitDao: HabitDao
    ): HabitRepository {
        return HabitRepository(habitDao)
    }
    
    @Provides
    @Singleton
    fun provideProfileRepository(
        profileDao: ProfileDao
    ): ProfileRepository {
        return ProfileRepository(profileDao)
    }
    
    // ==================== Services ====================
    
    @Provides
    @Singleton
    fun provideSignalFilter(): SignalFilter {
        return SignalFilter()
    }
    
    @Provides
    @Singleton
    fun provideEventAbstractionService(
        hashingService: HashingService,
        encryptionService: EncryptionService
    ): EventAbstractionService {
        return EventAbstractionService(hashingService, encryptionService)
    }
    
    // ==================== DPDP Compliance ====================
    
    @Provides
    @Singleton
    fun provideDPDPCompliance(
        @ApplicationContext context: Context,
        encryptionService: EncryptionService,
        @Named("behavior_database") database: BehaviorDatabase
    ): DPDPCompliance {
        return DPDPCompliance(context, encryptionService, database)
    }
    
    // ==================== Prediction Engine ====================
    
    @Provides
    @Singleton
    fun provideThompsonSamplingWeightManager(): ThompsonSamplingWeightManager {
        return ThompsonSamplingWeightManager()
    }
    
    @Provides
    @Singleton
    fun provideWeightedPredictionScorer(
        weightManager: ThompsonSamplingWeightManager
    ): WeightedPredictionScorer {
        return WeightedPredictionScorer(weightManager)
    }
    
    @Provides
    @Singleton
    fun provideSequencePredictor(
        sequenceDao: SequenceDao
    ): SequencePredictor {
        return SequencePredictor(sequenceDao)
    }
    
    @Provides
    @Singleton
    fun provideRuleBasedPredictor(
        coldStartStrategy: ColdStartStrategy,
        weightedScorer: WeightedPredictionScorer
    ): RuleBasedPredictor {
        return RuleBasedPredictor(coldStartStrategy, weightedScorer)
    }
    
    @Provides
    @Singleton
    fun provideHabitBasedPredictor(): HabitBasedPredictor {
        return HabitBasedPredictor()
    }
    
    @Provides
    @Singleton
    fun provideEnsembleScorer(
        weightedScorer: WeightedPredictionScorer
    ): EnsembleScorer {
        return EnsembleScorer(weightedScorer)
    }
    
    @Provides
    @Singleton
    fun providePredictionEngine(
        ruleBasedPredictor: RuleBasedPredictor,
        habitBasedPredictor: HabitBasedPredictor,
        sequencePredictor: SequencePredictor,
        ensembleScorer: EnsembleScorer
    ): PredictionEngine {
        return PredictionEngine(
            ruleBasedPredictor,
            habitBasedPredictor,
            sequencePredictor,
            ensembleScorer
        )
    }
    
    // ==================== Sequence Repository ====================
    
    @Provides
    @Singleton
    fun provideSequenceRepository(
        sequenceDao: SequenceDao
    ): SequenceRepository {
        return SequenceRepository(sequenceDao)
    }
    
    // ==================== Algorithm Classes ====================
    
    @Provides
    @Singleton
    fun provideEventClusterer(): EventClusterer {
        return EventClusterer()
    }
    
    @Provides
    @Singleton
    fun provideTemporalPatternDetector(): TemporalPatternDetector {
        return TemporalPatternDetector()
    }
    
    @Provides
    @Singleton
    fun provideSequenceMiner(): SequenceMiner {
        return SequenceMiner()
    }
    
    @Provides
    @Singleton
    fun provideConfidenceScorer(): ConfidenceScorer {
        return ConfidenceScorer()
    }
    
    @Provides
    @Singleton
    fun providePatternPromotionEngine(
        confidenceScorer: ConfidenceScorer
    ): PatternPromotionEngine {
        return PatternPromotionEngine(confidenceScorer)
    }
    
    // ==================== Database Instance for Workers ====================
    
    @Provides
    @Singleton
    fun provideBehaviorDatabaseInstance(
        @Named("behavior_database") database: BehaviorDatabase
    ): BehaviorDatabase {
        return database
    }
    
    // ==================== Behavior Engine Integration ====================
    
    @Provides
    @Singleton
    fun provideAccessibilitySignalSource(
        coreEventBus: com.chotu.core.eventbus.EventBus,
        signalFilter: SignalFilter,
        eventAbstractionService: EventAbstractionService
    ): AccessibilitySignalSource {
        return AccessibilitySignalSource(coreEventBus, signalFilter, eventAbstractionService)
    }
    
    @Provides
    @Singleton
    fun provideExplicitBehaviorHandler(
        habitRepository: HabitRepository
    ): ExplicitBehaviorHandler {
        return ExplicitBehaviorHandler(habitRepository)
    }
    
    @Provides
    @Singleton
    fun provideVLMContextEnricher(
        profileRepository: ProfileRepository,
        habitRepository: HabitRepository
    ): VLMContextEnricher {
        return VLMContextEnricher(profileRepository, habitRepository)
    }
    
    @Provides
    @Singleton
    fun provideBehaviorWorkManager(
        @ApplicationContext context: Context
    ): BehaviorWorkManager {
        return BehaviorWorkManager(context)
    }
    
    @Provides
    @Singleton
    fun provideBehaviorEngineController(
        @ApplicationContext context: Context,
        workManager: BehaviorWorkManager,
        signalSource: AccessibilitySignalSource
    ): BehaviorEngineController {
        return BehaviorEngineController(context, workManager, signalSource)
    }
    
    // ==================== Bulkhead & Executor ====================
    
    @Provides
    @Singleton
    fun provideSkillBulkhead(): SkillBulkhead {
        return SkillBulkhead(
            maxConcurrentExecutions = 3,
            maxQueuedExecutions = 10
        )
    }
    
    @Provides
    @Singleton
    fun provideBehaviorExecutor(
        predictionEngine: PredictionEngine,
        bulkhead: SkillBulkhead
    ): BehaviorExecutor {
        return BehaviorExecutor(predictionEngine, bulkhead)
    }
}
