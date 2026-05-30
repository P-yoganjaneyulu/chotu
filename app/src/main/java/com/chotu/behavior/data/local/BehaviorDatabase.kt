package com.chotu.behavior.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import net.sqlcipher.database.SupportFactory

/**
 * Room Database for Behavior Engine with SQLCipher encryption.
 * 
 * Uses SQLCipher for encrypted storage of sensitive behavioral data.
 * All app identifiers are hashed before storage.
 * 
 * Tables:
 * - abstracted_events: 24hr TTL raw events
 * - patterns: Pre-habit patterns
 * - habits: Promoted behavioral habits
 * - sequences: App chain patterns
 * - profiles: User behavior profile
 */
@Database(
    entities = [
        AbstractedEventEntity::class,
        PatternEntity::class,
        HabitEntity::class,
        SequenceEntity::class,
        ProfileEntity::class
    ],
    version = 1,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class BehaviorDatabase : RoomDatabase() {
    
    abstract fun eventDao(): EventDao
    abstract fun patternDao(): PatternDao
    abstract fun habitDao(): HabitDao
    abstract fun sequenceDao(): SequenceDao
    abstract fun profileDao(): ProfileDao
    
    /**
     * Execute VACUUM to reclaim database space.
     * Called after bulk deletions.
     */
    fun executeVacuum() {
        // Use openHelper from Room's SupportDatabase
        val db = openHelper.writableDatabase
        db.execSQL("VACUUM")
    }
    
    companion object {
        private const val DATABASE_NAME = "behavior_database"
        
        /**
         * Create database with SQLCipher encryption.
         * Uses Android Keystore for secure key management.
         */
        fun create(
            context: Context,
            passphrase: ByteArray
        ): BehaviorDatabase {
            val factory = SupportFactory(passphrase)
            
            return Room.databaseBuilder(
                context.applicationContext,
                BehaviorDatabase::class.java,
                DATABASE_NAME
            )
                .openHelperFactory(factory)
                .fallbackToDestructiveMigration()
                .build()
        }
        
        /**
         * Create database with default encryption.
         * Uses device-specific key derived from Android Keystore.
         */
        fun createDefault(context: Context): BehaviorDatabase {
            // Generate or retrieve device-specific key
            val passphrase = getOrCreateDatabaseKey(context)
            return create(context, passphrase)
        }
        
        /**
         * Get or create database encryption key.
         * Stored in Android Keystore for security.
         */
        private fun getOrCreateDatabaseKey(context: Context): ByteArray {
            val keyStore = java.security.KeyStore.getInstance("AndroidKeyStore")
            keyStore.load(null)
            
            val alias = "chotu_behavior_db_key"
            
            if (!keyStore.containsAlias(alias)) {
                val keyGenerator = javax.crypto.KeyGenerator.getInstance(
                    android.security.keystore.KeyProperties.KEY_ALGORITHM_AES,
                    "AndroidKeyStore"
                )
                
                val keySpec = android.security.keystore.KeyGenParameterSpec.Builder(
                    alias,
                    android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or
                            android.security.keystore.KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .setUserAuthenticationRequired(false)
                    .build()
                
                keyGenerator.init(keySpec)
                keyGenerator.generateKey()
            }
            
            val secretKey = keyStore.getKey(alias, null) as javax.crypto.SecretKey
            return secretKey.encoded ?: generateFallbackKey(context)
        }
        
        /**
         * Fallback key generation if Keystore key extraction fails.
         */
        private fun generateFallbackKey(context: Context): ByteArray {
            val prefs = context.getSharedPreferences("behavior_db_prefs", Context.MODE_PRIVATE)
            val existingKey = prefs.getString("db_key", null)
            
            if (existingKey != null) {
                return android.util.Base64.decode(existingKey, android.util.Base64.NO_WRAP)
            }
            
            val key = ByteArray(32)
            java.security.SecureRandom().nextBytes(key)
            
            prefs.edit()
                .putString("db_key", android.util.Base64.encodeToString(key, android.util.Base64.NO_WRAP))
                .apply()
            
            return key
        }
    }
}
