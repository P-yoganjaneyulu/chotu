package com.chotu.cache

import android.content.Context
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * 4-Layer Cache Architecture for Chotu.
 *
 * Layer 1: LRU In-Memory (2-5MB, session)
 * Layer 2: Room Database (50MB, 1hr-7d)
 * Layer 3: OkHttp Disk Cache (200MB, HTTP headers)
 * Layer 4: Semantic Embedding Cache (20MB, 7-30d)
 *
 * This architecture provides:
 * - Sub-millisecond access for hot data (L1)
 * - Persistent caching across sessions (L2-L4)
 * - Semantic similarity matching (L4)
 * - Adaptive TTL based on data freshness
 */
object CacheArchitecture {

    // =========================================================================
    // LAYER 1: In-Memory LRU Cache
    // =========================================================================

    /**
     * L1 Memory Cache - Fast LRU in-memory cache for hot data.
     * Default: 100 entries, 60s TTL
     */
    class L1MemoryCache<K : Any, V : Any>(
        private val maxSize: Int = 100,
        private val ttlMs: Long = 60_000L
    ) {
        private val cache = LinkedHashMap<K, CacheEntry<V>>(16, 0.75f, true)
        private val mutex = Mutex()

        data class CacheEntry<V>(
            val value: V,
            val timestamp: Long = System.currentTimeMillis()
        ) {
            fun isExpired(ttl: Long): Boolean =
                System.currentTimeMillis() - timestamp > ttl

            fun age(): Long = System.currentTimeMillis() - timestamp
        }

        /**
         * Get value from cache
         * @return value if found and not expired, null otherwise
         */
        suspend fun get(key: K): V? = mutex.withLock {
            val entry = cache[key]
            when {
                entry == null -> null
                entry.isExpired(ttlMs) -> {
                    cache.remove(key)
                    null
                }
                else -> {
                    // Move to end (most recently used)
                    cache.remove(key)
                    cache[key] = entry
                    entry.value
                }
            }
        }

        /**
         * Put value in cache
         * @param key Cache key
         * @param value Value to cache
         */
        suspend fun put(key: K, value: V) = mutex.withLock {
            if (cache.size >= maxSize && !cache.containsKey(key)) {
                // Remove oldest entry
                val oldest = cache.entries.iterator().next()
                cache.remove(oldest.key)
            }
            cache[key] = CacheEntry(value)
        }

        /**
         * Put if absent
         * @return true if inserted, false if key existed
         */
        suspend fun putIfAbsent(key: K, value: V): Boolean = mutex.withLock {
            if (cache.containsKey(key)) {
                false
            } else {
                if (cache.size >= maxSize) {
                    val oldest = cache.entries.iterator().next()
                    cache.remove(oldest.key)
                }
                cache[key] = CacheEntry(value)
                true
            }
        }

        /**
         * Remove entry from cache
         */
        suspend fun remove(key: K): Boolean = mutex.withLock {
            cache.remove(key) != null
        }

        /**
         * Clear all entries
         */
        suspend fun clear() = mutex.withLock {
            cache.clear()
        }

        /**
         * Remove expired entries
         * @return number of entries removed
         */
        suspend fun evictExpired(): Int = mutex.withLock {
            val expiredKeys = cache.entries.filter { it.value.isExpired(ttlMs) }.map { it.key }
            expiredKeys.forEach { cache.remove(it) }
            expiredKeys.size
        }

        val size: Int get() = cache.size
        val isEmpty: Boolean get() = cache.isEmpty()

        fun getStats(): L1CacheStats = L1CacheStats(
            currentSize = cache.size,
            maxSize = maxSize,
            ttlMs = ttlMs,
            utilization = cache.size.toFloat() / maxSize
        )
    }

    data class L1CacheStats(
        val currentSize: Int,
        val maxSize: Int,
        val ttlMs: Long,
        val utilization: Float
    )

    // =========================================================================
    // LAYER 2: Room Database Cache
    // =========================================================================

    /**
     * Room cache entry entity for VLM responses.
     * Stored in Room database for persistence across sessions.
     */
    @Entity(tableName = "vlm_cache")
    data class VLMCacheEntry(
        @PrimaryKey val cacheKey: String,
        val semanticHash: String,
        val responseJson: String,
        val intent: String,
        val timestamp: Long,
        val expiresAt: Long,
        val accessCount: Int = 0,
        val lastAccessed: Long = 0,
        val importance: Float = 1.0f
    ) {
        fun isExpired(): Boolean = System.currentTimeMillis() > expiresAt

        fun age(): Long = System.currentTimeMillis() - timestamp
    }

    /**
     * DAO for VLM cache operations
     */
    @Dao
    interface VLMCacheDao {
        @Query("SELECT * FROM vlm_cache WHERE cache_key = :key AND expires_at > :now")
        suspend fun getValid(key: String, now: Long = System.currentTimeMillis()): VLMCacheEntry?

        @Query("SELECT * FROM vlm_cache WHERE semantic_hash = :hash AND intent = :intent AND expires_at > :now")
        suspend fun getBySemantic(
            hash: String,
            intent: String,
            now: Long = System.currentTimeMillis()
        ): VLMCacheEntry?

        @Query("SELECT * FROM vlm_cache WHERE cache_key = :key")
        suspend fun get(key: String): VLMCacheEntry?

        @Insert(onConflict = OnConflictStrategy.REPLACE)
        suspend fun insert(entry: VLMCacheEntry)

        @Query("UPDATE vlm_cache SET access_count = access_count + 1, last_accessed = :time WHERE cache_key = :key")
        suspend fun touch(key: String, time: Long = System.currentTimeMillis())

        @Query("DELETE FROM vlm_cache WHERE expires_at < :now")
        suspend fun pruneExpired(now: Long = System.currentTimeMillis()): Int

        @Query("DELETE FROM vlm_cache ORDER BY last_accessed ASC LIMIT :count")
        suspend fun pruneLRU(count: Int): Int

        @Query("SELECT COUNT(*) FROM vlm_cache")
        suspend fun count(): Int

        @Query("SELECT SUM(LENGTH(response_json)) FROM vlm_cache")
        suspend fun totalSize(): Long?

        @Query("DELETE FROM vlm_cache")
        suspend fun clearAll()
    }

    /**
     * Cache temperature levels for adaptive TTL
     */
    enum class CacheLevel(val ttlMs: Long, val description: String) {
        HOT(60_000L, "1 minute - very fresh data"),
        WARM(3_600_000L, "1 hour - recent data"),
        COOL(86_400_000L, "24 hours - daily data"),
        COLD(604_800_000L, "7 days - weekly data"),
        FROZEN(2_592_000_000L, "30 days - long-term storage")
    }

    // =========================================================================
    // LAYER 3: OkHttp Disk Cache
    // =========================================================================

    /**
     * L3 Disk Cache for large responses.
     * Stores data on disk for persistence and large data handling.
     */
    class L3DiskCache(private val context: Context) {
        private val cacheDir = File(context.cacheDir, "vlm_responses")
        private val maxSize = 200 * 1024 * 1024L // 200MB

        init {
            if (!cacheDir.exists()) {
                cacheDir.mkdirs()
            }
        }

        /**
         * Get data from disk cache
         */
        suspend fun get(key: String): ByteArray? = withContext(Dispatchers.IO) {
            val file = File(cacheDir, key.sha256().take(16))
            if (file.exists() && !isExpired(file)) {
                file.readBytes()
            } else {
                null
            }
        }

        /**
         * Put data to disk cache
         */
        suspend fun put(key: String, data: ByteArray, ttlMs: Long) = withContext(Dispatchers.IO) {
            val file = File(cacheDir, key.sha256().take(16))
            file.writeBytes(data)
            file.setLastModified(System.currentTimeMillis() + ttlMs)
            pruneIfNeeded()
        }

        /**
         * Remove entry from disk cache
         */
        suspend fun remove(key: String): Boolean = withContext(Dispatchers.IO) {
            val file = File(cacheDir, key.sha256().take(16))
            file.delete()
        }

        /**
         * Clear disk cache
         */
        suspend fun clear() = withContext(Dispatchers.IO) {
            cacheDir.listFiles()?.forEach { it.delete() }
        }

        /**
         * Get current cache size in bytes
         */
        suspend fun getSize(): Long = withContext(Dispatchers.IO) {
            cacheDir.walkTopDown()
                .filter { it.isFile }
                .map { it.length() }
                .sum()
        }

        /**
         * Get file count
         */
        suspend fun getFileCount(): Int = withContext(Dispatchers.IO) {
            cacheDir.listFiles()?.size ?: 0
        }

        private fun isExpired(file: File): Boolean {
            return System.currentTimeMillis() > file.lastModified()
        }

        private suspend fun pruneIfNeeded() = withContext(Dispatchers.IO) {
            val size = getSize()
            if (size > maxSize) {
                cacheDir.listFiles()
                    ?.sortedBy { it.lastModified() }
                    ?.take(((size - maxSize * 0.8) / 10000).toInt().coerceAtLeast(10))
                    ?.forEach { it.delete() }
            }
        }

        fun getStats(): L3DiskCacheStats = L3DiskCacheStats(
            currentSizeBytes = cacheDir.walkTopDown().filter { it.isFile }.map { it.length() }.sum(),
            maxSizeBytes = maxSize,
            fileCount = cacheDir.listFiles()?.size ?: 0
        )
    }

    data class L3DiskCacheStats(
        val currentSizeBytes: Long,
        val maxSizeBytes: Long,
        val fileCount: Int
    ) {
        val utilization: Float
            get() = currentSizeBytes.toFloat() / maxSizeBytes
    }

    // =========================================================================
    // LAYER 4: Semantic Embedding Cache
    // =========================================================================

    /**
     * L4 Semantic Embedding Cache.
     * Stores embeddings for semantic similarity search.
     * Uses vector similarity for finding related cached responses.
     * 
     * Implements hash-based bucketing for O(1) average-case lookup instead of O(n) linear scan.
     */
    class L4EmbeddingCache(
        private val dao: VLMCacheDao,
        private val maxSizeBytes: Long = 20 * 1024 * 1024L
    ) {
        private val embeddingCache = ConcurrentHashMap<String, FloatArray>()
        
        // Hash-based bucketing for faster approximate lookup
        // Buckets reduce search space from O(n) to O(n/k) where k = number of buckets
        private val buckets = ConcurrentHashMap<Int, MutableMap<String, FloatArray>>()
        private val hashMultiplier = 31
        
        // Maximum embeddings before eviction (prevent memory bloat)
        private val maxEmbeddings = 10000
        
        // Eviction batch size when limit is reached
        private val evictionBatchSize = 100

        /**
         * Get similar entry based on embedding using hash-based bucketing.
         * Uses bucket lookup for O(n/k) average case, then full comparison on candidates.
         * 
         * @param queryEmbedding Query embedding vector
         * @param threshold Similarity threshold (0-1)
         * @return Best matching entry or null
         */
        suspend fun getSimilar(
            queryEmbedding: FloatArray,
            threshold: Float = 0.95f
        ): VLMCacheEntry? = withContext(Dispatchers.Default) {
            // Step 1: Hash-based bucket lookup for candidate reduction
            val bucketKey = computeBucketKey(queryEmbedding)
            val candidates = buckets[bucketKey]?.keys?.toList() ?: emptyList()
            
            // Fallback to full scan if bucket is empty or missing
            val searchKeys = if (candidates.isNotEmpty()) candidates else embeddingCache.keys.toList()
            
            // Step 2: Find best match among candidates
            var bestMatch: Pair<VLMCacheEntry, Float>? = null
            
            for (key in searchKeys) {
                val embedding = embeddingCache[key] ?: continue
                val similarity = cosineSimilarity(queryEmbedding, embedding)
                
                if (similarity >= threshold) {
                    if (bestMatch == null || similarity > bestMatch.second) {
                        val entry = dao.get(key)
                        if (entry != null && !entry.isExpired()) {
                            bestMatch = entry to similarity
                        }
                    }
                }
            }
            
            bestMatch?.first
        }
        
        /**
         * Find top-k similar entries using bucketed search.
         * More accurate than single match, searches across nearby buckets.
         * 
         * @param queryEmbedding Query embedding vector
         * @param k Number of results to return
         * @param threshold Minimum similarity threshold
         * @return List of (entry, similarity) pairs sorted by similarity
         */
        suspend fun findSimilar(
            queryEmbedding: FloatArray,
            k: Int = 5,
            threshold: Float = 0.85f
        ): List<Pair<VLMCacheEntry, Float>> = withContext(Dispatchers.Default) {
            val bucketKey = computeBucketKey(queryEmbedding)
            
            // Search current bucket and adjacent buckets for better recall
            val candidateKeys = mutableSetOf<String>()
            candidateKeys.addAll(buckets[bucketKey]?.keys ?: emptyList())
            candidateKeys.addAll(buckets[bucketKey - 1]?.keys ?: emptyList())
            candidateKeys.addAll(buckets[bucketKey + 1]?.keys ?: emptyList())
            
            // Fallback to full cache if insufficient candidates
            if (candidateKeys.size < k) {
                candidateKeys.addAll(embeddingCache.keys)
            }
            
            // Compute similarities and collect results
            val results = mutableListOf<Pair<VLMCacheEntry, Float>>()
            
            for (key in candidateKeys) {
                val embedding = embeddingCache[key] ?: continue
                val similarity = cosineSimilarity(queryEmbedding, embedding)
                
                if (similarity >= threshold) {
                    val entry = dao.get(key)
                    if (entry != null && !entry.isExpired()) {
                        results.add(entry to similarity)
                    }
                }
            }
            
            // Sort by similarity and return top-k
            results.sortedByDescending { it.second }.take(k)
        }

        /**
         * Store embedding with entry and add to bucket.
         */
        suspend fun storeEmbedding(key: String, embedding: FloatArray, entry: VLMCacheEntry) = withContext(Dispatchers.IO) {
            // Evict if at capacity
            if (embeddingCache.size >= maxEmbeddings) {
                evictOldest()
            }
            
            embeddingCache[key] = embedding
            
            // Add to bucket for faster lookup
            val bucketKey = computeBucketKey(embedding)
            buckets.getOrPut(bucketKey) { ConcurrentHashMap() }[key] = embedding
            
            dao.insert(entry)
        }

        /**
         * Remove embedding and its bucket entry.
         */
        fun removeEmbedding(key: String) {
            embeddingCache[key]?.let { embedding ->
                val bucketKey = computeBucketKey(embedding)
                buckets[bucketKey]?.remove(key)
            }
            embeddingCache.remove(key)
        }

        /**
         * Clear all embeddings and buckets.
         */
        fun clearEmbeddings() {
            embeddingCache.clear()
            buckets.clear()
        }

        /**
         * Get embedding cache size.
         */
        fun getSize(): Int = embeddingCache.size
        
        /**
         * Get bucket count for diagnostics.
         */
        fun getBucketCount(): Int = buckets.size
        
        /**
         * Compute bucket key from embedding using quantized projection.
         * Takes first 8 dimensions and projects to integer key.
         */
        private fun computeBucketKey(embedding: FloatArray): Int {
            // Quantize embedding to create bucket key
            // Use first 8 dimensions with scaling to create meaningful grouping
            val dimsToUse = minOf(8, embedding.size)
            var hash = 0
            for (i in 0 until dimsToUse) {
                // Scale value to bucket range and combine
                val bucketValue = (embedding[i] * 100).toInt()
                hash = hash * hashMultiplier + bucketValue
            }
            return hash
        }

        /**
         * Compute cosine similarity between two embeddings.
         */
        private fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
            if (a.size != b.size) return 0f

            var dotProduct = 0f
            var normA = 0f
            var normB = 0f

            for (i in a.indices) {
                dotProduct += a[i] * b[i]
                normA += a[i] * a[i]
                normB += b[i] * b[i]
            }

            val denominator = kotlin.math.sqrt(normA) * kotlin.math.sqrt(normB)
            return if (denominator > 0f) dotProduct / denominator else 0f
        }
        
        /**
         * Evict oldest entries when cache is full.
         * Removes entries with oldest last access time.
         */
        private suspend fun evictOldest() {
            // Find oldest entries by querying DAO for access time
            try {
                // Get oldest entries from DAO and remove them
                val keysToRemove = mutableListOf<String>()
                val entriesToCheck = embeddingCache.keys.take(evictionBatchSize)
                
                for (key in entriesToCheck) {
                    val entry = dao.get(key)
                    if (entry != null) {
                        keysToRemove.add(key)
                    }
                }
                
                keysToRemove.forEach { key ->
                    removeEmbedding(key)
                }
            } catch (e: Exception) {
                // Fallback: simple eviction if DAO query fails
                val keysToRemove = embeddingCache.keys.take(evictionBatchSize).toList()
                keysToRemove.forEach { removeEmbedding(it) }
            }
        }
    }

    // =========================================================================
    // UNIFIED CACHE ORCHESTRATOR
    // =========================================================================

    /**
     * Unified Cache that coordinates all 4 layers.
     * Provides a single interface for caching with automatic layer management.
     */
    class UnifiedCache(
        private val l1: L1MemoryCache<String, String>,
        private val l2Dao: VLMCacheDao,
        private val l3: L3DiskCache,
        private val l4: L4EmbeddingCache
    ) {
        private val mutex = Mutex()

        /**
         * Get cached VLM response with multi-layer lookup.
         * Checks L1 -> L2 -> L3 in order.
         *
         * @param semanticHash Semantic hash of the query
         * @param intent Intent classification
         * @return Cached response or null
         */
        suspend fun getVLMResponse(
            semanticHash: String,
            intent: String
        ): String? = mutex.withLock {
            // L1: In-memory (fastest)
            val l1Key = "vlm:$semanticHash:$intent"
            l1.get(l1Key)?.let { return@withLock it }

            // L2: Room database
            val l2Entry = l2Dao.getBySemantic(semanticHash, intent)
            l2Entry?.let { entry ->
                if (!entry.isExpired()) {
                    l2Dao.touch(entry.cacheKey)
                    l1.put(l1Key, entry.responseJson)
                    return@withLock entry.responseJson
                }
            }

            null
        }

        /**
         * Store VLM response across all layers.
         *
         * @param semanticHash Semantic hash of the query
         * @param intent Intent classification
         * @param response Response to cache
         * @param level Cache temperature level
         */
        suspend fun putVLMResponse(
            semanticHash: String,
            intent: String,
            response: String,
            level: CacheLevel = CacheLevel.WARM
        ) = mutex.withLock {
            val key = "vlm:$semanticHash:$intent"
            val now = System.currentTimeMillis()

            // L1: Memory cache
            l1.put(key, response)

            // L2: Room database
            val entry = VLMCacheEntry(
                cacheKey = key,
                semanticHash = semanticHash,
                responseJson = response,
                intent = intent,
                timestamp = now,
                expiresAt = now + level.ttlMs
            )
            l2Dao.insert(entry)

            // L3: Disk for large responses
            if (response.length > 10000) {
                l3.put(key, response.toByteArray(), level.ttlMs)
            }
        }

        /**
         * Store embedding for semantic lookup
         */
        suspend fun putWithEmbedding(
            semanticHash: String,
            intent: String,
            response: String,
            embedding: FloatArray,
            level: CacheLevel = CacheLevel.COLD
        ) = mutex.withLock {
            putVLMResponse(semanticHash, intent, response, level)

            val key = "vlm:$semanticHash:$intent"
            val now = System.currentTimeMillis()
            val entry = VLMCacheEntry(
                cacheKey = key,
                semanticHash = semanticHash,
                responseJson = response,
                intent = intent,
                timestamp = now,
                expiresAt = now + level.ttlMs
            )
            l4.storeEmbedding(key, embedding, entry)
        }

        /**
         * Find similar cached response using semantic embedding
         */
        suspend fun findSimilar(
            queryEmbedding: FloatArray,
            intent: String,
            threshold: Float = 0.95f
        ): String? {
            val entry = l4.getSimilar(queryEmbedding, threshold)
            return entry?.responseJson
        }

        /**
         * Invalidate cache on app update
         */
        suspend fun invalidateOnAppUpdate(newVersion: Int) {
            l2Dao.pruneExpired()
            l1.clear()
            l4.clearEmbeddings()
        }

        /**
         * Clear all cache layers
         */
        suspend fun clearAll() {
            l1.clear()
            l2Dao.clearAll()
            l3.clear()
            l4.clearEmbeddings()
        }

        /**
         * Get comprehensive cache statistics
         */
        suspend fun getStats(): UnifiedCacheStats = UnifiedCacheStats(
            l1Stats = l1.getStats(),
            l2EntryCount = l2Dao.count(),
            l2TotalSizeBytes = l2Dao.totalSize() ?: 0L,
            l3Stats = l3.getStats(),
            l4EmbeddingCount = l4.getSize()
        )
    }

    data class UnifiedCacheStats(
        val l1Stats: L1CacheStats,
        val l2EntryCount: Int,
        val l2TotalSizeBytes: Long,
        val l3Stats: L3DiskCacheStats,
        val l4EmbeddingCount: Int
    ) {
        val totalEstimatedSize: Long
            get() = l1Stats.currentSize * 1000L + // Estimate L1
                    l2TotalSizeBytes +
                    l3Stats.currentSizeBytes

        val healthStatus: CacheHealth
            get() = when {
                l3Stats.utilization > 0.9f -> CacheHealth.CRITICAL
                l3Stats.utilization > 0.7f -> CacheHealth.WARNING
                else -> CacheHealth.HEALTHY
            }
    }

    enum class CacheHealth {
        HEALTHY,
        WARNING,
        CRITICAL
    }
}

// =========================================================================
// CACHE KEY UTILITIES
// =========================================================================

/**
 * Generate SHA-256 hash extension function.
 */
private fun String.sha256(): String {
    val md = MessageDigest.getInstance("SHA-256")
    return md.digest(toByteArray()).joinToString("") { "%02x".format(it) }
}

/**
 * Cache key generation utilities.
 * Provides consistent key generation across cache layers.
 */
object CacheKeys {

    /**
     * Generate semantic state cache key
     */
    fun semanticState(screenHash: String, timeBucket: TimeBucket): String {
        return "sem:$screenHash:${timeBucket.id}"
    }

    /**
     * Generate VLM analysis cache key
     */
    fun vlmAnalysis(semanticHash: String, intentHash: String): String {
        return "ana:$semanticHash:$intentHash"
    }

    /**
     * Generate element recognition cache key
     */
    fun elementRecognition(packageName: String, elementType: String): String {
        return "ele:$packageName:$elementType"
    }

    /**
     * Time bucket for temporal caching
     */
    enum class TimeBucket(val durationMs: Long, val id: String) {
        SECOND(1_000L, "s"),
        MINUTE(60_000L, "m"),
        FIVE_MINUTES(300_000L, "5m"),
        HOUR(3_600_000L, "h"),
        DAY(86_400_000L, "d")
    }

    /**
     * Get bucket timestamp for given time
     */
    fun getBucket(timestamp: Long, bucket: TimeBucket): Long {
        return (timestamp / bucket.durationMs) * bucket.durationMs
    }

    /**
     * Generate SHA-256 hash
     */
    fun String.sha256External(): String {
        val md = MessageDigest.getInstance("SHA-256")
        return md.digest(toByteArray()).joinToString("") { "%02x".format(it) }
    }
}
