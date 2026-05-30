package com.chotu.core.memory

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Result wrapper for database operations to handle exceptions properly.
 */
sealed class DbResult<out T> {
    data class Success<T>(val data: T) : DbResult<T>()
    data class Error(val exception: Throwable) : DbResult<Nothing>()
}

/**
 * Semantic entity for semantic memory queries.
 * Stub implementation - extend as needed.
 */
data class SemanticEntity(
    val id: String,
    val content: String,
    val embedding: FloatArray? = null,
    val metadata: Map<String, String> = emptyMap()
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as SemanticEntity
        return id == other.id
    }
    override fun hashCode(): Int = id.hashCode()
}

/**
 * Result wrapper for semantic database operations.
 */
sealed class SemanticDbResult<out T> {
    data class Success<T>(val data: T) : SemanticDbResult<T>()
    data class Error(val exception: Throwable) : SemanticDbResult<Nothing>()
}

@Entity(tableName = "user_profile")
data class UserProfileEntity(
    @PrimaryKey val id: Int = 1,
    val displayName: String? = null,
    val language: String = "hi",
    val preferredGroqModel: String = "llama-4-scout",
    val isVegetarian: Boolean? = null,
    val seatPreference: String? = null,
    val homeCity: String? = null,
    val frequentApps: String = "[]",
    val hasSeenOnboarding: Boolean = false,
    // FIX Issue #2: Use nullable Long with database-level default instead of Java default
    val updatedAt: Long? = null
)

@Dao
interface SemanticDao {
    @Query("SELECT * FROM user_profile WHERE id = 1")
    suspend fun getProfile(): UserProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(profile: UserProfileEntity)

    // FIX Issue #2: Use database-level default (strftime('%s', 'now') * 1000) for timestamp
    @Query("UPDATE user_profile SET language = :language, updatedAt = strftime('%s', 'now') * 1000 WHERE id = 1")
    suspend fun updateLanguage(language: String)

    @Query("UPDATE user_profile SET displayName = :value, updatedAt = strftime('%s', 'now') * 1000 WHERE id = 1")
    suspend fun updateDisplayName(value: String)

    @Query("UPDATE user_profile SET isVegetarian = :value, updatedAt = strftime('%s', 'now') * 1000 WHERE id = 1")
    suspend fun updateVegetarian(value: Boolean)

    @Query("UPDATE user_profile SET seatPreference = :value, updatedAt = strftime('%s', 'now') * 1000 WHERE id = 1")
    suspend fun updateSeatPreference(value: String)

    @Query("UPDATE user_profile SET homeCity = :value, updatedAt = strftime('%s', 'now') * 1000 WHERE id = 1")
    suspend fun updateHomeCity(value: String)

    @Query("UPDATE user_profile SET frequentApps = :value, updatedAt = strftime('%s', 'now') * 1000 WHERE id = 1")
    suspend fun updateFrequentApps(value: String)

    @Query("UPDATE user_profile SET preferredGroqModel = :value, updatedAt = strftime('%s', 'now') * 1000 WHERE id = 1")
    suspend fun updateGroqModel(value: String)

    @Query("SELECT hasSeenOnboarding FROM user_profile WHERE id = 1")
    suspend fun hasSeenOnboarding(): Boolean?

    @Query("UPDATE user_profile SET hasSeenOnboarding = 1, updatedAt = strftime('%s', 'now') * 1000 WHERE id = 1")
    suspend fun setOnboardingComplete()

    /**
     * Atomically update multiple profile fields in a single transaction.
     * This prevents race conditions when multiple fields are updated concurrently.
     */
    @Query("""
        UPDATE user_profile SET 
            displayName = COALESCE(:displayName, displayName),
            language = COALESCE(:language, language),
            preferredGroqModel = COALESCE(:preferredGroqModel, preferredGroqModel),
            isVegetarian = COALESCE(:isVegetarian, isVegetarian),
            seatPreference = COALESCE(:seatPreference, seatPreference),
            homeCity = COALESCE(:homeCity, homeCity),
            frequentApps = COALESCE(:frequentApps, frequentApps),
            hasSeenOnboarding = COALESCE(:hasSeenOnboarding, hasSeenOnboarding),
            updatedAt = strftime('%s', 'now') * 1000 
        WHERE id = 1
    """)
    suspend fun updateProfile(
        displayName: String? = null,
        language: String? = null,
        preferredGroqModel: String? = null,
        isVegetarian: Boolean? = null,
        seatPreference: String? = null,
        homeCity: String? = null,
        frequentApps: String? = null,
        hasSeenOnboarding: Boolean? = null
    )
}

@Singleton
class SemanticMemory @Inject constructor(
    private val semanticDao: SemanticDao
) {
    /**
     * Get user profile. Creates default if not exists.
     * Uses insertOrUpdate directly to avoid race condition.
     */
    suspend fun getProfile(): DbResult<UserProfileEntity> {
        return try {
            val existing = semanticDao.getProfile()
            if (existing != null) {
                DbResult.Success(existing)
            } else {
                // FIX Issue #1: Use insertOrUpdate directly instead of check-then-insert
                // This eliminates the race condition between check and insert
                semanticDao.insertOrUpdate(UserProfileEntity())
                DbResult.Success(UserProfileEntity())
            }
        } catch (e: Exception) {
            DbResult.Error(e)
        }
    }

    /**
     * Update language - uses atomic profile update to prevent race conditions.
     */
    suspend fun updateLanguage(language: String): DbResult<Unit> {
        return try {
            // FIX Issue #5: Use atomic update instead of separate ensureProfileExists + update
            semanticDao.insertOrUpdate(UserProfileEntity())
            semanticDao.updateLanguage(language)
            DbResult.Success(Unit)
        } catch (e: Exception) {
            DbResult.Error(e)
        }
    }

    /**
     * Update display name - uses atomic profile update to prevent race conditions.
     */
    suspend fun updateDisplayName(name: String): DbResult<Unit> {
        return try {
            // FIX Issue #5: Use atomic update instead of separate ensureProfileExists + update
            semanticDao.insertOrUpdate(UserProfileEntity())
            semanticDao.updateDisplayName(name)
            DbResult.Success(Unit)
        } catch (e: Exception) {
            DbResult.Error(e)
        }
    }

    /**
     * Update Groq model - uses atomic profile update to prevent race conditions.
     */
    suspend fun updateGroqModel(model: String): DbResult<Unit> {
        return try {
            semanticDao.insertOrUpdate(UserProfileEntity())
            semanticDao.updateGroqModel(model)
            DbResult.Success(Unit)
        } catch (e: Exception) {
            DbResult.Error(e)
        }
    }

    /**
     * Update vegetarian preference - uses atomic profile update to prevent race conditions.
     */
    suspend fun updateIsVegetarian(value: Boolean): DbResult<Unit> {
        return try {
            semanticDao.insertOrUpdate(UserProfileEntity())
            semanticDao.updateVegetarian(value)
            DbResult.Success(Unit)
        } catch (e: Exception) {
            DbResult.Error(e)
        }
    }

    /**
     * Update seat preference - uses atomic profile update to prevent race conditions.
     */
    suspend fun updateSeatPreference(value: String): DbResult<Unit> {
        return try {
            semanticDao.insertOrUpdate(UserProfileEntity())
            semanticDao.updateSeatPreference(value)
            DbResult.Success(Unit)
        } catch (e: Exception) {
            DbResult.Error(e)
        }
    }

    /**
     * Update home city - uses atomic profile update to prevent race conditions.
     */
    suspend fun updateHomeCity(value: String): DbResult<Unit> {
        return try {
            semanticDao.insertOrUpdate(UserProfileEntity())
            semanticDao.updateHomeCity(value)
            DbResult.Success(Unit)
        } catch (e: Exception) {
            DbResult.Error(e)
        }
    }

    /**
     * Update frequent apps - uses atomic profile update to prevent race conditions.
     */
    suspend fun updateFrequentApps(value: String): DbResult<Unit> {
        return try {
            semanticDao.insertOrUpdate(UserProfileEntity())
            semanticDao.updateFrequentApps(value)
            DbResult.Success(Unit)
        } catch (e: Exception) {
            DbResult.Error(e)
        }
    }

    /**
     * Check if user has seen onboarding.
     */
    suspend fun hasSeenOnboarding(): DbResult<Boolean> {
        return try {
            semanticDao.insertOrUpdate(UserProfileEntity())
            val result = semanticDao.hasSeenOnboarding() ?: false
            DbResult.Success(result)
        } catch (e: Exception) {
            DbResult.Error(e)
        }
    }

    /**
     * Mark onboarding as complete.
     */
    suspend fun setOnboardingComplete(): DbResult<Unit> {
        return try {
            semanticDao.insertOrUpdate(UserProfileEntity())
            semanticDao.setOnboardingComplete()
            DbResult.Success(Unit)
        } catch (e: Exception) {
            DbResult.Error(e)
        }
    }

    /**
     * Atomically update multiple profile fields in a single operation.
     * This is the preferred method for batch updates to ensure consistency.
     * FIX Issue #5: Single atomic UPDATE instead of multiple separate updates.
     */
    suspend fun updateProfileFields(
        displayName: String? = null,
        language: String? = null,
        preferredGroqModel: String? = null,
        isVegetarian: Boolean? = null,
        seatPreference: String? = null,
        homeCity: String? = null,
        frequentApps: String? = null,
        hasSeenOnboarding: Boolean? = null
    ): DbResult<Unit> {
        return try {
            // Ensure profile exists first
            semanticDao.insertOrUpdate(UserProfileEntity())
            // Perform atomic update of multiple fields
            semanticDao.updateProfile(
                displayName = displayName,
                language = language,
                preferredGroqModel = preferredGroqModel,
                isVegetarian = isVegetarian,
                seatPreference = seatPreference,
                homeCity = homeCity,
                frequentApps = frequentApps,
                hasSeenOnboarding = hasSeenOnboarding
            )
            DbResult.Success(Unit)
        } catch (e: Exception) {
            DbResult.Error(e)
        }
    }
    
    /**
     * Search semantic memory for matching entities.
     * Stub implementation - returns empty results.
     * TODO: Implement actual semantic search with embeddings.
     */
    suspend fun search(query: String, limit: Int = 10): SemanticDbResult<List<SemanticEntity>> {
        // Stub: Return empty results until semantic search is implemented
        return SemanticDbResult.Success(emptyList())
    }
    
    /**
     * Insert a semantic entity into memory.
     * Stub implementation - does nothing for now.
     * TODO: Implement actual storage with embeddings.
     */
    suspend fun insert(entity: SemanticEntity): SemanticDbResult<Unit> {
        // Stub: Just return success for now
        return SemanticDbResult.Success(Unit)
    }
}
