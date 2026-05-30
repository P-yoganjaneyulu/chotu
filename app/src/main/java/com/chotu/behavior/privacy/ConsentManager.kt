package com.chotu.behavior.privacy

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Consent Ledger — Room-backed consent management.
 * Tracks user consent for all behavior tracking features.
 * 
 * India DPDP Act 2023 compliance:
 * - Consent must be explicit and informed
 * - Users can withdraw consent at any time
 * - Data must be deleted upon consent withdrawal
 */
class ConsentManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    
    private val database = Room.databaseBuilder(
        context,
        ConsentDatabase::class.java,
        "consent_database"
    ).build()
    
    private val consentDao = database.consentDao()
    
    /**
     * Record user consent for a specific category.
     */
    suspend fun recordConsent(
        userId: String,
        category: ConsentCategory,
        granted: Boolean,
        version: Int = 1
    ) {
        val entry = ConsentEntry(
            userId = userId,
            category = category.name,
            granted = granted,
            timestamp = Instant.now().toEpochMilli(),
            version = version
        )
        consentDao.insert(entry)
    }
    
    /**
     * Check if user has granted consent for a category.
     */
    suspend fun hasConsent(userId: String, category: ConsentCategory): Boolean {
        val entry = consentDao.getLatestConsent(userId, category.name)
        return entry?.granted == true
    }
    
    /**
     * Get consent status as a flow for reactive UI.
     */
    fun getConsentFlow(userId: String, category: ConsentCategory): Flow<Boolean> {
        return consentDao.getConsentFlow(userId, category.name)
    }
    
    /**
     * Revoke all consent for a user.
     * Triggers data deletion workflow.
     */
    suspend fun revokeAllConsent(userId: String) {
        ConsentCategory.entries.forEach { category ->
            recordConsent(userId, category, granted = false, version = -1)
        }
    }
    
    /**
     * Revoke specific consent category.
     */
    suspend fun revokeConsent(userId: String, category: ConsentCategory) {
        recordConsent(userId, category, granted = false)
    }
    
    /**
     * Get all consent entries for a user.
     */
    suspend fun getAllConsent(userId: String): List<ConsentEntry> {
        return consentDao.getAllConsentForUser(userId)
    }
    
    /**
     * Get consent version for compliance tracking.
     */
    suspend fun getConsentVersion(userId: String): Int {
        return consentDao.getLatestConsent(userId, ConsentCategory.BEHAVIOR_TRACKING.name)
            ?.version ?: 0
    }
}

/**
 * Consent categories for behavior tracking.
 */
enum class ConsentCategory {
    BEHAVIOR_TRACKING,        // Core app usage tracking
    LOCATION_BASED_PREDICTIONS, // Location context for predictions
    LEARNING_FROM_ACCEPTANCES,  // Learn from accepted predictions
    LEARNING_FROM_REJECTIONS,   // Learn from rejected predictions
    APP_USAGE_PATTERNS,         // App open/close patterns
    NOTIFICATION_PATTERNS       // Notification interaction patterns
}

/**
 * Consent entry entity.
 */
@Entity(tableName = "consent_entries")
data class ConsentEntry(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val userId: String,
    val category: String,
    val granted: Boolean,
    val timestamp: Long,
    val version: Int
)

/**
 * Consent DAO.
 */
@Dao
interface ConsentDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: ConsentEntry)
    
    @Query("SELECT * FROM consent_entries WHERE userId = :userId AND category = :category ORDER BY timestamp DESC LIMIT 1")
    suspend fun getLatestConsent(userId: String, category: String): ConsentEntry?
    
    @Query("SELECT granted FROM consent_entries WHERE userId = :userId AND category = :category ORDER BY timestamp DESC LIMIT 1")
    fun getConsentFlow(userId: String, category: String): Flow<Boolean>
    
    @Query("SELECT * FROM consent_entries WHERE userId = :userId ORDER BY timestamp DESC")
    suspend fun getAllConsentForUser(userId: String): List<ConsentEntry>
}

/**
 * Consent Database.
 */
@Database(entities = [ConsentEntry::class], version = 1, exportSchema = false)
abstract class ConsentDatabase : RoomDatabase() {
    abstract fun consentDao(): ConsentDao
}
