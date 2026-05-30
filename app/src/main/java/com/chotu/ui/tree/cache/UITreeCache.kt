package com.chotu.ui.tree.cache

import com.chotu.ui.tree.model.ParsedScreen
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * LRU cache for parsed screens with TTL support.
 * 
 * Features:
 * - Maximum 5 cached screens (by package)
 * - 5 second TTL for cache entries
 * - Automatic expiration handling
 * - Thread-safe operations
 */
@Singleton
class UITreeCache @Inject constructor() {
    
    private val cache = ConcurrentHashMap<String, CacheEntry>()
    
    /**
     * Gets a cached screen for the package if valid.
     *
     * @param packageName The package name to look up
     * @return Cached ParsedScreen or null if not found/expired
     */
    @Synchronized
    fun get(packageName: String): ParsedScreen? {
        val entry = cache[packageName] ?: return null
        
        // Check TTL
        if (isExpired(entry)) {
            cache.remove(packageName)
            return null
        }
        
        // Update access time (LRU)
        cache[packageName] = entry.copy(lastAccess = System.currentTimeMillis())
        return entry.screen
    }

    /**
     * Stores a screen in the cache.
     *
     * @param packageName The package name key
     * @param screen The parsed screen to cache
     */
    @Synchronized
    fun put(packageName: String, screen: ParsedScreen) {
        // Evict oldest entry if at capacity
        if (cache.size >= CacheConstants.MAX_SIZE) {
            evictOldest()
        }
        
        cache[packageName] = CacheEntry(
            screen = screen,
            timestamp = System.currentTimeMillis(),
            lastAccess = System.currentTimeMillis()
        )
    }

    /**
     * Invalidates the cache for a specific package.
     *
     * @param packageName The package to invalidate, or null for all
     */
    @Synchronized
    fun invalidate(packageName: String) {
        if (packageName != null) {
            cache.remove(packageName)
        } else {
            cache.clear()
        }
    }

    /**
     * Clears all cached entries.
     */
    @Synchronized
    fun clear() {
        cache.clear()
    }

    /**
     * Gets current cache statistics.
     */
    fun getStats(): CacheInfo {
        val now = System.currentTimeMillis()
        var expiredCount = 0
        
        cache.values.forEach { entry ->
            if (isExpired(entry)) expiredCount++
        }
        
        return CacheInfo(
            size = cache.size,
            maxSize = CacheConstants.MAX_SIZE,
            expiredEntries = expiredCount,
            ttlMs = CacheConstants.TTL_MS
        )
    }

    /**
     * Gets all cached package names.
     */
    fun getCachedPackages(): Set<String> = cache.keys.toSet()

    /**
     * Removes expired entries.
     */
    @Synchronized
    fun cleanupExpired() {
        val expired = cache.entries.filter { isExpired(it.value) }
        expired.forEach { cache.remove(it.key) }
    }

    /**
     * Checks if a cache entry has expired.
     */
    private fun isExpired(entry: CacheEntry): Boolean {
        return System.currentTimeMillis() - entry.timestamp > CacheConstants.TTL_MS
    }

    /**
     * Evicts the oldest accessed entry.
     */
    private fun evictOldest() {
        var oldest: Map.Entry<String, CacheEntry>? = null
        var oldestTime = Long.MAX_VALUE
        
        cache.entries.forEach { entry ->
            if (entry.value.lastAccess < oldestTime) {
                oldestTime = entry.value.lastAccess
                oldest = entry
            }
        }
        
        oldest?.let { cache.remove(it.key) }
    }

    /**
     * Cache entry with metadata.
     */
    private data class CacheEntry(
        val screen: ParsedScreen,
        val timestamp: Long,
        val lastAccess: Long
    )
}

/**
 * Cache statistics information.
 */
data class CacheInfo(
    val size: Int,
    val maxSize: Int,
    val expiredEntries: Int,
    val ttlMs: Long
) {
    val utilization: Float get() = size.toFloat() / maxSize
    val hasCapacity: Boolean get() = size < maxSize
}

/**
 * Constants for cache configuration.
 */
object CacheConstants {
    /** Maximum number of cached screens */
    const val MAX_SIZE = 5
    
    /** Time-to-live in milliseconds (5 seconds) */
    const val TTL_MS = 5000L
}
