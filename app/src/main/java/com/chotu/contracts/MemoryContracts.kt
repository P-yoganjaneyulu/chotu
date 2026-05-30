package com.chotu.contracts

/**
 * Interface abstractions for memory system.
 * Defines the contract between memory components for clean architecture.
 */

// ============================================================================
// MEMORY SYSTEM CONTRACTS
// ============================================================================

/**
 * Main memory system interface.
 * Coordinates all memory components.
 */
interface MemorySystem {
    /**
     * Store information in memory
     */
    suspend fun <T : Any> store(key: MemoryKey, value: T, ttlMs: Long? = null): MemoryResult

    /**
     * Retrieve information from memory
     */
    suspend fun <T : Any> retrieve(key: MemoryKey, type: Class<T>): MemoryRetrieveResult<T>

    /**
     * Query memory with semantic search
     */
    suspend fun query(query: String): List<MemoryEntry>

    /**
     * Clear specific memory type
     */
    suspend fun clear(type: MemoryType): MemoryResult

    /**
     * Get memory statistics
     */
    fun getStats(): MemoryStats
}

/**
 * Memory key for storage
 */
data class MemoryKey(
    val type: MemoryType,
    val namespace: String,
    val identifier: String
) {
    fun toStringKey(): String = "${type.name}:$namespace:$identifier"
}

/**
 * Memory types available
 */
enum class MemoryType {
    WORKING,      // Short-term, session-scoped
    EPISODIC,     // Events and experiences
    SEMANTIC,     // Facts and knowledge
    SKILL         // Learned skills and procedures
}

/**
 * Single memory entry
 */
data class MemoryEntry(
    val key: MemoryKey,
    val content: Any,
    val timestamp: Long,
    val accessCount: Int,
    val importance: Float
)

// ============================================================================
// WORKING MEMORY CONTRACT
// ============================================================================

/**
 * Working memory interface.
 * Manages short-term, session-scoped information.
 */
interface WorkingMemory {
    /**
     * Store in working memory
     */
    suspend fun put(key: String, value: Any): MemoryResult

    /**
     * Get from working memory
     */
    suspend fun get(key: String): Any?

    /**
     * Get all keys
     */
    suspend fun keys(): Set<String>

    /**
     * Remove from working memory
     */
    suspend fun remove(key: String): MemoryResult

    /**
     * Clear all working memory
     */
    suspend fun clear(): MemoryResult

    /**
     * Check if key exists
     */
    suspend fun contains(key: String): Boolean

    /**
     * Get recent items (for context)
     */
    suspend fun getRecent(count: Int): List<Pair<String, Any>>

    /**
     * Update access time for LRU
     */
    suspend fun touch(key: String)
}

// ============================================================================
// EPISODIC MEMORY CONTRACT
// ============================================================================

/**
 * Episodic memory interface.
 * Stores events and experiences.
 */
interface EpisodicMemory {
    /**
     * Record an episode (event)
     */
    suspend fun recordEpisode(episode: Episode): MemoryResult

    /**
     * Get episode by ID
     */
    suspend fun getEpisode(id: String): Episode?

    /**
     * Get episodes by time range
     */
    suspend fun getEpisodes(startTime: Long, endTime: Long): List<Episode>

    /**
     * Get episodes related to context
     */
    suspend fun getRelatedEpisodes(context: String, limit: Int = 10): List<Episode>

    /**
     * Delete old episodes
     */
    suspend fun prune(maxAgeMs: Long): Int

    /**
     * Search episodes
     */
    suspend fun search(query: String): List<Episode>
}

/**
 * Single episode/event
 */
data class Episode(
    val id: String,
    val type: EpisodeType,
    val summary: String,
    val details: Map<String, Any>,
    val timestamp: Long,
    val duration: Long? = null,
    val success: Boolean? = null,
    val tags: Set<String> = emptySet()
)

enum class EpisodeType {
    COMMAND_EXECUTED,
    USER_INTERACTION,
    APP_USED,
    ERROR_OCCURRED,
    CONTEXT_SWITCH,
    LEARNING_EVENT
}

// ============================================================================
// SEMANTIC MEMORY CONTRACT
// ============================================================================

/**
 * Semantic memory interface.
 * Stores facts, knowledge, and learned concepts.
 */
interface SemanticMemory {
    /**
     * Store fact/knowledge
     */
    suspend fun storeFact(fact: Fact): MemoryResult

    /**
     * Get fact by key
     */
    suspend fun getFact(key: String): Fact?

    /**
     * Query knowledge base
     */
    suspend fun queryKnowledge(query: String): List<Fact>

    /**
     * Update fact confidence
     */
    suspend fun updateConfidence(key: String, confidence: Float): MemoryResult

    /**
     * Get facts by category
     */
    suspend fun getFactsByCategory(category: String): List<Fact>

    /**
     * Learn from interaction
     */
    suspend fun learn(observation: Observation): MemoryResult
}

/**
 * Single fact/knowledge entry
 */
data class Fact(
    val key: String,
    val statement: String,
    val category: String,
    val confidence: Float,
    val source: String? = null,
    val timestamp: Long = System.currentTimeMillis(),
    val lastVerified: Long = System.currentTimeMillis()
)

/**
 * Learning observation
 */
data class Observation(
    val context: String,
    val outcome: String,
    val success: Boolean,
    val timestamp: Long = System.currentTimeMillis()
)

// ============================================================================
// SKILL MEMORY CONTRACT
// ============================================================================

/**
 * Skill memory interface.
 * Stores learned skills and procedures.
 */
interface SkillMemory {
    /**
     * Store learned skill/procedure
     */
    suspend fun storeSkill(skill: LearnedSkill): MemoryResult

    /**
     * Get skill by identifier
     */
    suspend fun getSkill(id: String): LearnedSkill?

    /**
     * Get skills by category
     */
    suspend fun getSkillsByCategory(category: String): List<LearnedSkill>

    /**
     * Update skill proficiency
     */
    suspend fun updateProficiency(id: String, success: Boolean): MemoryResult

    /**
     * Get frequently used skills
     */
    suspend fun getFrequentSkills(limit: Int = 10): List<LearnedSkill>

    /**
     * Get recently improved skills
     */
    suspend fun getRecentlyImprovedSkills(): List<LearnedSkill>
}

/**
 * Learned skill/procedure
 */
data class LearnedSkill(
    val id: String,
    val name: String,
    val category: String,
    val steps: List<SkillStep>,
    val successRate: Float,
    val totalAttempts: Int,
    val averageDurationMs: Long,
    val lastUsed: Long,
    val proficiency: ProficiencyLevel,
    val adaptationHistory: List<AdaptationRecord> = emptyList()
)

data class SkillStep(
    val order: Int,
    val description: String,
    val successRate: Float
)

enum class ProficiencyLevel {
    NOVICE,
    LEARNING,
    COMPETENT,
    PROFICIENT,
    EXPERT
}

data class AdaptationRecord(
    val timestamp: Long,
    val change: String,
    val reason: String
)

// ============================================================================
// RESULT TYPES
// ============================================================================

/**
 * Generic memory operation result
 */
sealed class MemoryResult {
    data class Success(val affectedEntries: Int = 1) : MemoryResult()
    data class Partial(val message: String, val partialData: Any? = null) : MemoryResult()
    data class Failure(val error: String, val recoverable: Boolean = true) : MemoryResult()
}

/**
 * Generic memory retrieve result with type safety
 */
sealed class MemoryRetrieveResult<T> {
    data class Found<T>(val value: T, val age: Long) : MemoryRetrieveResult<T>()
    data object NotFound : MemoryRetrieveResult<Nothing>()
    data class Expired<T>(val key: String) : MemoryRetrieveResult<Nothing>()
    data class Error<T>(val message: String) : MemoryRetrieveResult<Nothing>()
}

/**
 * Memory statistics
 */
data class MemoryStats(
    val workingMemorySize: Int,
    val episodicMemoryCount: Int,
    val semanticMemoryCount: Int,
    val skillMemoryCount: Int,
    val totalSizeBytes: Long,
    val oldestEntry: Long?,
    val newestEntry: Long?
)

// ============================================================================
// MEMORY FACTORY
// ============================================================================

/**
 * Factory for creating memory components.
 * Implementations can provide different storage backends.
 */
interface MemoryFactory {
    fun createWorkingMemory(): WorkingMemory
    fun createEpisodicMemory(): EpisodicMemory
    fun createSemanticMemory(): SemanticMemory
    fun createSkillMemory(): SkillMemory
    fun createMemorySystem(): MemorySystem
}
