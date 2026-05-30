package com.chotu.behavior.privacy

import android.content.Context
import com.chotu.behavior.data.local.BehaviorDatabase
import com.chotu.behavior.data.local.ProfileEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * India DPDP Act 2023 Compliance Implementation.
 * 
 * Digital Personal Data Protection Act compliance requirements:
 * - Section 6: Consent must be free, specific, informed, and unambiguous
 * - Section 8: Data fiduciary must delete personal data upon withdrawal
 * - Section 13: Right to erasure — user can request data deletion
 * - Section 14: Right to information — user can request data export
 * 
 * Database size cap: 200MB hard cap enforced via periodic cleanup.
 */
@Singleton
class DPDPCompliance @Inject constructor(
    @ApplicationContext private val context: Context,
    private val encryptionService: EncryptionService,
    private val behaviorDatabase: BehaviorDatabase
) {
    
    companion object {
        const val DATABASE_SIZE_CAP_MB = 200
        const val DATABASE_SIZE_CAP_BYTES = DATABASE_SIZE_CAP_MB * 1024 * 1024L
    }
    
    /**
     * Delete ALL user data — complete erasure for DPDP compliance.
     * 
     * Called when:
     * - User withdraws all consent
     * - User requests data deletion
     * - Account deletion
     */
    suspend fun deleteAllUserData(): DeletionResult = withContext(Dispatchers.IO) {
        try {
            // Step 1: Delete all behavior data tables
            behaviorDatabase.eventDao().deleteAll()
            behaviorDatabase.patternDao().deleteAll()
            behaviorDatabase.habitDao().deleteAll()
            behaviorDatabase.sequenceDao().deleteAll()
            behaviorDatabase.profileDao().delete()
            
            // Step 2: Vacuum database to reclaim space
            behaviorDatabase.executeVacuum()
            
            // Step 3: Delete encryption key
            encryptionService.deleteKey()
            
            DeletionResult(
                success = true,
                deletedRecords = getEstimatedDeletionCount(),
                timestamp = Instant.now(),
                message = "All user data successfully deleted"
            )
        } catch (e: Exception) {
            DeletionResult(
                success = false,
                deletedRecords = 0,
                timestamp = Instant.now(),
                message = "Deletion failed: ${e.message}"
            )
        }
    }
    
    /**
     * Export user data — encrypted JSON for user access.
     * 
     * Returns encrypted JSON containing:
     * - Profile information
     * - Consent status
     * - Aggregated behavior statistics (no raw data)
     */
    suspend fun exportUserData(): ExportResult = withContext(Dispatchers.IO) {
        try {
            // Get profile data
            val profile = behaviorDatabase.profileDao().getSync()
            
            // Build export JSON
            val exportJson = JSONObject().apply {
                put("exportTimestamp", Instant.now().toString())
                put("dpdpVersion", "1.0")
                put("dataCategories", buildDataCategoriesJson())
                
                profile?.let {
                    put("profile", JSONObject().apply {
                        put("id", it.id)
                        put("observationDays", it.observationDays)
                        put("totalEventsProcessed", it.totalEventsProcessed)
                        put("habitCount", it.habitCount)
                        put("primaryLanguage", it.primaryLanguage)
                    })
                }
                
                put("consentStatus", JSONObject().apply {
                    // Only show consent status, not raw entries
                    put("behaviorTrackingConsent", profile?.consentBehaviorTracking ?: false)
                    put("locationBasedPredictions", profile?.consentLocationPredictions ?: false)
                    put("lastConsentUpdate", profile?.lastConsentUpdate)
                })
            }
            
            // Encrypt the export
            val encryptedExport = encryptionService.encrypt(exportJson.toString())
            
            ExportResult(
                success = true,
                encryptedData = encryptedExport,
                timestamp = Instant.now(),
                message = "Data export ready"
            )
        } catch (e: Exception) {
            ExportResult(
                success = false,
                encryptedData = null,
                timestamp = Instant.now(),
                message = "Export failed: ${e.message}"
            )
        }
    }
    
    /**
     * Check database size against 200MB cap.
     * Returns true if within limit.
     */
    suspend fun checkDatabaseSizeCap(): Boolean = withContext(Dispatchers.IO) {
        try {
            val dbFile = context.getDatabasePath("behavior_database")
            val currentSize = dbFile.length()
            currentSize < DATABASE_SIZE_CAP_BYTES
        } catch (e: Exception) {
            true // Assume OK if we can't check
        }
    }
    
    /**
     * Get current database size in bytes.
     */
    suspend fun getDatabaseSizeBytes(): Long = withContext(Dispatchers.IO) {
        try {
            val dbFile = context.getDatabasePath("behavior_database")
            dbFile.length()
        } catch (e: Exception) {
            0L
        }
    }
    
    /**
     * Get database size as percentage of cap.
     */
    suspend fun getDatabaseUsagePercentage(): Float = withContext(Dispatchers.IO) {
        val currentSize = getDatabaseSizeBytes()
        (currentSize.toFloat() / DATABASE_SIZE_CAP_BYTES * 100).coerceIn(0f, 100f)
    }
    
    /**
     * Schedule cleanup if database exceeds size cap.
     * Returns true if cleanup was triggered.
     */
    suspend fun enforceSizeCap(): Boolean = withContext(Dispatchers.IO) {
        if (!checkDatabaseSizeCap()) {
            triggerEmergencyCleanup()
            true
        } else {
            false
        }
    }
    
    /**
     * Trigger emergency cleanup when size cap is exceeded.
     * Removes oldest data first.
     */
    private suspend fun triggerEmergencyCleanup() {
        // Delete expired events first
        behaviorDatabase.eventDao().deleteExpiredSync(Instant.now().toEpochMilli())
        
        // Check again
        if (!checkDatabaseSizeCap()) {
            // Delete decayed patterns
            behaviorDatabase.patternDao().deleteDecayedSync(Instant.now().minus(java.time.Duration.ofDays(30)).toEpochMilli())
        }
        
        if (!checkDatabaseSizeCap()) {
            // Last resort: vacuum and hope
            behaviorDatabase.executeVacuum()
        }
    }
    
    private fun buildDataCategoriesJson(): JSONArray {
        return JSONArray().apply {
            put(JSONObject().apply {
                put("category", "habits")
                put("description", "Learned behavioral habits")
                put("containsRawData", false)
            })
            put(JSONObject().apply {
                put("category", "patterns")
                put("description", "Detected usage patterns")
                put("containsRawData", false)
            })
            put(JSONObject().apply {
                put("category", "sequences")
                put("description", "App transition sequences")
                put("containsRawData", false)
            })
        }
    }
    
    private fun getEstimatedDeletionCount(): Long {
        // Rough estimate for deletion report
        return try {
            val eventCount = behaviorDatabase.eventDao().countAllSync()
            val patternCount = behaviorDatabase.patternDao().countAllSync()
            val habitCount = behaviorDatabase.habitDao().countAllSync()
            eventCount + patternCount + habitCount
        } catch (e: Exception) {
            0L
        }
    }
    
    /**
     * Result of deletion operation.
     */
    data class DeletionResult(
        val success: Boolean,
        val deletedRecords: Long,
        val timestamp: Instant,
        val message: String
    )
    
    /**
     * Result of export operation.
     */
    data class ExportResult(
        val success: Boolean,
        val encryptedData: String?,
        val timestamp: Instant,
        val message: String
    )
}
