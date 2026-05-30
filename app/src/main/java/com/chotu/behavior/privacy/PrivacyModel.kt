package com.chotu.behavior.privacy

/**
 * Privacy Model for Chotu Behavior Engine.
 * 
 * Enforces data minimization principles.
 * All policies MUST be followed during implementation.
 * 
 * NEVER Stored (categories):
 * - raw_audio, voice_transcript, wake_word_audio, nlu_embeddings
 * - exact_gps_coordinates, street_address, location_history, geofence_data
 * - keystrokes, typed_text, search_queries
 * - raw_contact_names, contact_phone_numbers, contact_email_addresses
 * - notification_content, message_content, email_subject_body
 * - wifi_ssid, bluetooth_devices, connected_devices
 * 
 * ALWAYS Stored Encrypted/Hashed:
 * - App package names → HMAC-SHA256
 * - Display names → AES-256-GCM
 * - Contact names → SHA-256 with salt
 */
object PrivacyModel {
    
    /**
     * Data types managed by the privacy model.
     */
    enum class DataType {
        APP_PACKAGE_HASH,
        APP_DISPLAY_NAME,
        LOCATION_TYPE,
        CONTACT_HASH,
        PATTERN_CONFIDENCE,
        EVENT_TYPE,
        TIME_SLOT,
        APP_CATEGORY
    }
    
    /**
     * Storage policy for each data type.
     */
    data class StoragePolicy(
        val dataType: DataType,
        val hashed: Boolean,
        val encrypted: Boolean,
        val ttlDays: Int
    )
    
    /**
     * Storage policies — defines what we store and how.
     */
    val storagePolicies = mapOf(
        DataType.APP_PACKAGE_HASH to StoragePolicy(
            dataType = DataType.APP_PACKAGE_HASH,
            hashed = true,
            encrypted = false,
            ttlDays = 90
        ),
        DataType.APP_DISPLAY_NAME to StoragePolicy(
            dataType = DataType.APP_DISPLAY_NAME,
            hashed = false,
            encrypted = true,
            ttlDays = 365
        ),
        DataType.LOCATION_TYPE to StoragePolicy(
            dataType = DataType.LOCATION_TYPE,
            hashed = false,
            encrypted = false,
            ttlDays = 90
        ),
        DataType.CONTACT_HASH to StoragePolicy(
            dataType = DataType.CONTACT_HASH,
            hashed = true,
            encrypted = false,
            ttlDays = 90
        ),
        DataType.PATTERN_CONFIDENCE to StoragePolicy(
            dataType = DataType.PATTERN_CONFIDENCE,
            hashed = false,
            encrypted = false,
            ttlDays = 365
        )
    )
    
    /**
     * Data categories that must NEVER be stored.
     */
    object NeverStored {
        val audioCategories = listOf(
            "raw_audio",
            "voice_transcript",
            "wake_word_audio",
            "nlu_embeddings"
        )
        
        val locationCategories = listOf(
            "exact_gps_coordinates",
            "street_address",
            "location_history",
            "geofence_data"
        )
        
        val inputCategories = listOf(
            "keystrokes",
            "typed_text",
            "search_queries"
        )
        
        val contactCategories = listOf(
            "raw_contact_names",
            "contact_phone_numbers",
            "contact_email_addresses"
        )
        
        val contentCategories = listOf(
            "notification_content",
            "message_content",
            "email_subject_body"
        )
        
        val deviceCategories = listOf(
            "wifi_ssid",
            "bluetooth_devices",
            "connected_devices"
        )
        
        /**
         * Check if a data category should never be stored.
         */
        fun isNeverStored(category: String): Boolean {
            return audioCategories.contains(category) ||
                   locationCategories.contains(category) ||
                   inputCategories.contains(category) ||
                   contactCategories.contains(category) ||
                   contentCategories.contains(category) ||
                   deviceCategories.contains(category)
        }
    }
    
    /**
     * Privacy risk levels for UI display.
     */
    enum class PrivacyRiskLevel {
        ZERO_RISK,    // Aggregated/anonymized data
        LOW_RISK,      // Hashed identifiers
        MEDIUM_RISK,   // Encrypted but recoverable
        HIGH_RISK      // Personally identifiable
    }
    
    /**
     * Get privacy risk level for a data type.
     */
    fun getRiskLevel(dataType: DataType): PrivacyRiskLevel {
        return when (dataType) {
            DataType.APP_PACKAGE_HASH -> PrivacyRiskLevel.LOW_RISK
            DataType.APP_DISPLAY_NAME -> PrivacyRiskLevel.MEDIUM_RISK
            DataType.LOCATION_TYPE -> PrivacyRiskLevel.ZERO_RISK
            DataType.CONTACT_HASH -> PrivacyRiskLevel.LOW_RISK
            DataType.PATTERN_CONFIDENCE -> PrivacyRiskLevel.ZERO_RISK
            else -> PrivacyRiskLevel.LOW_RISK
        }
    }
}
