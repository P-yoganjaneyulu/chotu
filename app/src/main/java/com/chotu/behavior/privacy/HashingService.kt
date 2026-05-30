package com.chotu.behavior.privacy

import android.util.Base64
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import java.security.MessageDigest

/**
 * HMAC-SHA256 hashing service for secure identifier storage.
 * All raw identifiers are hashed before storage.
 */
class HashingService {
    
    companion object {
        private const val HMAC_ALGORITHM = "HmacSHA256"
        private const val SHA256_ALGORITHM = "SHA-256"
        private const val SALT_SIZE = 32
        private const val HASH_LENGTH = 16
    }
    
    private val secureRandom = SecureRandom()
    
    /**
     * Generate cryptographically secure random salt.
     */
    fun generateSalt(): ByteArray {
        val salt = ByteArray(SALT_SIZE)
        secureRandom.nextBytes(salt)
        return salt
    }
    
    /**
     * HMAC-SHA256 hash for app package names.
     * Uses device-specific salt for uniqueness.
     * 
     * @param value The package name or other identifier to hash
     * @param salt The HMAC key (stored securely)
     * @return Base64-encoded hash (truncated to 16 chars)
     */
    fun hmacHash(value: String, salt: ByteArray): String {
        val mac = Mac.getInstance(HMAC_ALGORITHM)
        val keySpec = SecretKeySpec(salt, HMAC_ALGORITHM)
        mac.init(keySpec)
        val hash = mac.doFinal(value.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(hash, Base64.NO_WRAP).take(HASH_LENGTH)
    }
    
    /**
     * SHA-256 hash with salt for contact names and other identifiers.
     * 
     * @param value The value to hash
     * @param salt The user-specific salt
     * @return Base64-encoded hash (truncated to 16 chars)
     */
    fun sha256Hash(value: String, salt: ByteArray): String {
        val digest = MessageDigest.getInstance(SHA256_ALGORITHM)
        digest.update(salt)
        val hash = digest.digest(value.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(hash, Base64.NO_WRAP).take(HASH_LENGTH)
    }
    
    /**
     * Quick hash for deduplication keys.
     * Uses truncated SHA-256 for speed.
     */
    fun quickHash(value: String): String {
        val digest = MessageDigest.getInstance(SHA256_ALGORITHM)
        val hash = digest.digest(value.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(hash, Base64.NO_WRAP).take(8)
    }
    
    /**
     * Hash salt to string for storage.
     */
    fun saltToString(salt: ByteArray): String {
        return Base64.encodeToString(salt, Base64.NO_WRAP)
    }
    
    /**
     * String to salt for retrieval.
     */
    fun stringToSalt(saltString: String): ByteArray {
        return Base64.decode(saltString, Base64.NO_WRAP)
    }
}
