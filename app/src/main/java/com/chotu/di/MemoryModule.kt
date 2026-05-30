package com.chotu.di

import android.content.Context
import android.util.Base64
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.chotu.core.memory.ChotuDatabase
import com.chotu.core.memory.EpisodicDao
import com.chotu.core.memory.EpisodicMemory
import com.chotu.core.memory.ExecutionLogDao
import com.chotu.core.memory.MemorySystem
import com.chotu.core.memory.SemanticDao
import com.chotu.core.memory.SemanticMemory
import com.chotu.core.memory.SkillDao
import com.chotu.core.memory.SkillMemory
import com.chotu.core.memory.WorkingMemory
import com.chotu.resilience.CircuitBreakerRegistry
import com.chotu.util.MemoryManager
// VLM cache removed - using Groq LLM instead
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import net.sqlcipher.database.SupportFactory
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileLock
import javax.inject.Singleton

/**
 * Memory module providing database, DAOs, and memory system components.
 * Handles all persistence layer dependencies for Chotu's memory architecture.
 */
@Module
@InstallIn(SingletonComponent::class)
object MemoryModule {

    // Migration from version 1 to 2 (add new tables/columns as needed)
    private val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(database: androidx.sqlite.db.SupportSQLiteDatabase) {
            // Add migrations here as schema evolves
        }
    }
    
    // Migration from version 2 to 3 (add vlm_cache table)
    private val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(database: androidx.sqlite.db.SupportSQLiteDatabase) {
            database.execSQL("""
                CREATE TABLE IF NOT EXISTS vlm_cache (
                    cache_key TEXT PRIMARY KEY,
                    screen_hash TEXT NOT NULL,
                    package_name TEXT NOT NULL,
                    activity_name TEXT NOT NULL,
                    query_type TEXT NOT NULL,
                    normalized_question TEXT NOT NULL,
                    original_question TEXT NOT NULL,
                    response_text TEXT NOT NULL,
                    response_json TEXT,
                    model_used TEXT NOT NULL,
                    created_at INTEGER NOT NULL,
                    last_accessed_at INTEGER NOT NULL,
                    expires_at INTEGER NOT NULL,
                    hit_count INTEGER NOT NULL DEFAULT 0,
                    is_sensitive INTEGER NOT NULL DEFAULT 0,
                    similarity_threshold REAL NOT NULL DEFAULT 0.85
                )
            """.trimIndent())
            
            // Create indices
            database.execSQL("CREATE INDEX IF NOT EXISTS index_vlm_cache_screen_hash ON vlm_cache(screen_hash)")
            database.execSQL("CREATE INDEX IF NOT EXISTS index_vlm_cache_query_type ON vlm_cache(query_type)")
            database.execSQL("CREATE INDEX IF NOT EXISTS index_vlm_cache_expires_at ON vlm_cache(expires_at)")
        }
    }

    @Provides
    @Singleton
    fun provideChotuDatabase(@ApplicationContext context: Context): ChotuDatabase {
        val key = getOrCreateDatabaseKey(context)
        val factory = SupportFactory(key)

        val callback = object : RoomDatabase.Callback() {
            override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                super.onCreate(db)
                db.execSQL("PRAGMA journal_mode=WAL")
                db.execSQL("PRAGMA foreign_keys=ON")
            }

            override fun onOpen(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                super.onOpen(db)
                try {
                    val cursor = db.query("PRAGMA integrity_check")
                    if (cursor.moveToFirst()) {
                        val result = cursor.getString(0)
                        if (result != "ok") {
                            android.util.Log.e("ChotuDatabase", "Database integrity check failed: $result")
                        }
                    }
                    cursor.close()
                } catch (e: Exception) {
                    android.util.Log.e("ChotuDatabase", "Error running integrity check", e)
                }
                db.execSQL("PRAGMA busy_timeout=5000")
            }
        }

        return Room.databaseBuilder(
            context,
            ChotuDatabase::class.java,
            "chotu.db"
        )
            .openHelperFactory(factory)
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
            .addCallback(callback)
            .build()
    }

    @Provides
    fun provideEpisodicDao(db: ChotuDatabase): EpisodicDao = db.episodicDao()

    @Provides
    fun provideSemanticDao(db: ChotuDatabase): SemanticDao = db.semanticDao()

    @Provides
    fun provideSkillDao(db: ChotuDatabase): SkillDao = db.skillDao()

    @Provides
    fun provideExecutionLogDao(db: ChotuDatabase): ExecutionLogDao = db.executionLogDao()

    @Provides
    @Singleton
    fun provideEpisodicMemory(episodicDao: EpisodicDao, executionLogDao: ExecutionLogDao): EpisodicMemory =
        EpisodicMemory(episodicDao, executionLogDao)

    @Provides
    @Singleton
    fun provideSemanticMemory(dao: SemanticDao): SemanticMemory = SemanticMemory(dao)

    @Provides
    @Singleton
    fun provideSkillMemory(dao: SkillDao): SkillMemory = SkillMemory(dao)

    @Provides
    @Singleton
    fun provideWorkingMemory(): WorkingMemory = WorkingMemory(
        maxEntries = 100  // Configurable, defaults to 100
    )

    @Provides
    @Singleton
    fun provideMemorySystem(
        working: WorkingMemory,
        episodic: EpisodicMemory,
        semantic: SemanticMemory,
        skill: SkillMemory
    ): MemorySystem = MemorySystem(working, episodic, semantic, skill)

    @Provides
    @Singleton
    fun provideMemoryManager(
        @ApplicationContext context: Context,
        episodicMemory: EpisodicMemory
    ): MemoryManager = MemoryManager(context, episodicMemory)

    // VLM Cache Providers removed - using Groq LLM instead

    private fun getOrCreateDatabaseKey(context: Context): ByteArray {
        val lockFile = File(context.filesDir, "chotu_db_key.lock")
        val prefsFile = File(context.filesDir, "chotu_secure.xml")

        RandomAccessFile(lockFile, "rw").use { raf ->
            val lock: FileLock = raf.channel.lock()
            try {
                if (prefsFile.exists()) {
                    val prefsContent = prefsFile.readText()
                    val keyMatch = Regex("""db_key="([^"]+)"""").find(prefsContent)
                    if (keyMatch != null) {
                        return Base64.decode(keyMatch.groupValues[1], Base64.DEFAULT)
                    }
                }

                val key = ByteArray(32)
                java.security.SecureRandom().nextBytes(key)

                val masterKey = MasterKey.Builder(context)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build()

                val encryptedPrefs = EncryptedSharedPreferences.create(
                    context,
                    "chotu_encrypted_db",
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
                )

                encryptedPrefs.edit()
                    .putString("db_key", Base64.encodeToString(key, Base64.DEFAULT))
                    .apply()

                return key
            } finally {
                lock.release()
            }
        }
    }
}
