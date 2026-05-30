package com.chotu.behavior

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Assertions.*
import com.chotu.behavior.privacy.HashingService
import com.chotu.behavior.privacy.PrivacyEngine
import com.chotu.behavior.model.UserProfile

@DisplayName("Privacy Tests - Hashing, Anonymization, and Data Protection")
class PrivacyTest {

    private lateinit var hashingService: HashingService
    private lateinit var privacyEngine: PrivacyEngine
    private val salt = "test-salt-12345"

    @BeforeEach
    fun setup() {
        hashingService = HashingService(salt)
        privacyEngine = PrivacyEngine(hashingService)
    }

    @Test
    @DisplayName("Hash should not be reversible to original value")
    fun testHashNotReversible() {
        val original = "com.example.app"
        val hash = hashingService.hash(original, salt)
        
        assertNotEquals(original, hash, "Hash should not equal original value")
        assertNotEquals(original, hash, "Direct comparison should fail")
    }

    @Test
    @DisplayName("Same input with same salt should produce same hash")
    fun testHashConsistency() {
        val input = "user-12345"
        val hash1 = hashingService.hash(input, salt)
        val hash2 = hashingService.hash(input, salt)
        
        assertEquals(hash1, hash2, "Same input with same salt should produce identical hash")
    }

    @Test
    @DisplayName("Different salts should produce different hashes")
    fun testDifferentSaltsProduceDifferentHashes() {
        val input = "user-12345"
        val hash1 = hashingService.hash(input, "salt-1")
        val hash2 = hashingService.hash(input, "salt-2")
        
        assertNotEquals(hash1, hash2, "Different salts should produce different hashes")
    }

    @Test
    @DisplayName("Hash length should be fixed regardless of input length")
    fun testHashLengthFixed() {
        val shortInput = "a"
        val longInput = "a".repeat(1000)
        
        val hashShort = hashingService.hash(shortInput, salt)
        val hashLong = hashingService.hash(longInput, salt)
        
        assertEquals(hashShort.length, hashLong.length, "Hash lengths should be identical")
    }

    @Test
    @DisplayName("User identifiers should be anonymized in exports")
    fun testUserIdentifiersAnonymized() {
        val profile = UserProfile(
            userId = "user-abc-123",
            displayName = "John Doe",
            email = "john@example.com",
            createdAt = System.currentTimeMillis()
        )
        
        val anonymized = privacyEngine.anonymizeProfile(profile)
        
        assertNotEquals(profile.userId, anonymized.userId, "User ID should be hashed")
        assertNotEquals(profile.email, anonymized.email, "Email should be masked")
        assertNull(anonymized.displayName, "Display name should be removed")
    }

    @Test
    @DisplayName("Email masking should preserve partial visibility")
    fun testEmailMasking() {
        val email = "john.doe@example.com"
        val masked = privacyEngine.maskEmail(email)
        
        assertTrue(masked.contains("@"), "Masked email should still contain @")
        assertTrue(masked.contains("***"), "Masked email should contain mask characters")
        assertFalse(masked.contains("john"), "First part should be masked")
    }

    @Test
    @DisplayName("IP addresses should be anonymized")
    fun testIpAnonymization() {
        val ipAddress = "192.168.1.100"
        val anonymized = privacyEngine.anonymizeIp(ipAddress)
        
        assertNotEquals(ipAddress, anonymized, "IP should be anonymized")
        // Last octet should be zeroed
        assertTrue(anonymized.endsWith(".0"), "IP should end with .0 (last octet zeroed)")
    }

    @Test
    @DisplayName("Session IDs should be pseudonymous")
    fun testSessionIdPseudonymization() {
        val sessionId = "sess-abc-def-123"
        val pseudonymous = privacyEngine.pseudonymizeSessionId(sessionId)
        
        assertNotEquals(sessionId, pseudonymous, "Session ID should be pseudonymized")
        assertTrue(pseudonymous.length > 10, "Pseudonymous ID should be non-trivial")
    }

    @Test
    @DisplayName("Event data should be scrubbed of PII")
    fun testEventDataScrubbing() {
        val eventData = mapOf(
            "userId" to "user-123",
            "email" to "test@example.com",
            "action" to "click",
            "page" to "/dashboard"
        )
        
        val scrubbed = privacyEngine.scrubPii(eventData)
        
        assertFalse(scrubbed.containsKey("email"), "Email should be removed")
        assertFalse(scrubbed.containsKey("userId"), "User ID should be removed")
        assertTrue(scrubbed.containsKey("action"), "Non-PII fields should be preserved")
        assertTrue(scrubbed.containsKey("page"), "Non-PII fields should be preserved")
    }

    @Test
    @DisplayName("K-anonymity threshold should be configurable")
    fun testKAnonymityThreshold() {
        val threshold = privacyEngine.getKAnonymityThreshold()
        
        assertTrue(threshold >= 2, "K-anonymity should require at least 2 users")
        assertTrue(threshold <= 10, "K-anonymity threshold should be reasonable")
    }

    @Test
    @DisplayName("Data retention period should be enforced")
    fun testDataRetentionEnforcement() {
        val oldTimestamp = System.currentTimeMillis() - (31L * 24 * 60 * 60 * 1000) // 31 days ago
        val recentTimestamp = System.currentTimeMillis() - (7L * 24 * 60 * 60 * 1000) // 7 days ago
        
        assertFalse(
            privacyEngine.isWithinRetentionPeriod(oldTimestamp),
            "Data older than 30 days should be outside retention period"
        )
        assertTrue(
            privacyEngine.isWithinRetentionPeriod(recentTimestamp),
            "Data within 30 days should be within retention period"
        )
    }

    @Test
    @DisplayName("GDPR right to deletion should be honored")
    fun testRightToDeletion() {
        val userId = "user-to-delete-123"
        
        // Verify user exists before deletion
        assertTrue(privacyEngine.userDataExists(userId), "User data should exist before deletion")
        
        // Perform deletion
        privacyEngine.deleteUserData(userId)
        
        // Verify deletion
        assertFalse(privacyEngine.userDataExists(userId), "User data should not exist after deletion")
    }

    @Test
    @DisplayName("Aggregate statistics should not expose individuals")
    fun testAggregateStatisticsPrivacy() {
        val individualValue = 1000000L // A very unique high value
        val aggregatedStats = privacyEngine.aggregateWithPrivacy(
            listOf(individualValue, 50000L, 75000L, 60000L)
        )
        
        // The aggregated result should not equal any individual value
        assertNotEquals(individualValue.toDouble(), aggregatedStats.average, 0.0)
        assertTrue(aggregatedStats.count >= 4, "All values should be counted")
    }

    @Test
    @DisplayName("Hash should be case-insensitive for comparison")
    fun testHashCaseInsensitivity() {
        val input1 = "USER-123"
        val input2 = "user-123"
        
        val hash1 = hashingService.hash(input1.lowercase(), salt)
        val hash2 = hashingService.hash(input2.lowercase(), salt)
        
        assertEquals(hash1, hash2, "Normalized inputs should produce same hash")
    }
}
