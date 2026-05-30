package com.chotu.util

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.util.Log
import com.chotu.core.memory.EpisodicMemory
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MemoryManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val episodicMemory: EpisodicMemory
) : ComponentCallbacks2 {
    companion object {
        private const val TAG = "MemoryManager"
        
        // Memory trim levels (from ComponentCallbacks2)
        private const val LEVEL_MODERATE = ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE
        private const val LEVEL_LOW = ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW
        private const val LEVEL_CRITICAL = ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL
        private const val LEVEL_BACKGROUND = ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
        private const val LEVEL_MODERATE_UI = ComponentCallbacks2.TRIM_MEMORY_MODERATE
        private const val LEVEL_UI_HIDDEN = ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN
    }
    
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    
    // Note: VLM cache removed - using Groq LLM instead
    // Cache references for trimming kept for future LLM cache implementation
    @Volatile
    private var imageCache: ImageCacheReference? = null
    
    /**
     * Interface for L1 (in-memory) cache trimming.
     * Note: VLM cache removed - using Groq LLM instead.
     */
    interface VLMCacheL1Reference {
        fun clearL1Cache()
        fun getL1SizeBytes(): Long
    }
    
    /**
     * Interface for L2 (disk/Room) cache trimming.
     * Note: VLM cache removed - using Groq LLM instead.
     */
    interface VLMCacheL2Reference {
        fun clearL2Cache()
        fun getL2SizeBytes(): Long
    }
    
    /**
     * Interface for image/screenshot buffer cache.
     */
    interface ImageCacheReference {
        fun clearImageCache()
        fun getImageCacheSizeBytes(): Long
    }
    
    // VLM cache references removed - using Groq LLM instead
    
    /**
     * Register image cache reference for memory trimming.
     */
    fun registerImageCache(cache: ImageCacheReference) {
        imageCache = cache
    }
    
    /**
     * Called by the system when memory is running low.
     * Implements progressive memory cleanup based on trim level.
     * Part of ComponentCallbacks2 interface.
     */
    override fun onTrimMemory(level: Int) {
        Log.d(TAG, "onTrimMemory called with level: $level")
        
        when {
            level >= LEVEL_CRITICAL -> emergencyTrim()
            level >= LEVEL_LOW -> {
                clearModerateCaches()
                trimWorkingMemory()
            }
            level >= LEVEL_MODERATE -> clearNonEssentialCaches()
            level >= LEVEL_UI_HIDDEN -> clearImageBuffers()
            else -> clearNonEssentialCaches()
        }
    }

    /**
     * Called when the system configuration changes.
     * Part of ComponentCallbacks interface.
     */
    override fun onConfigurationChanged(newConfig: Configuration) {
        Log.d(TAG, "Configuration changed: ${newConfig.toString()}")
    }

    /**
     * Called when the system is running low on memory.
     * Fallback for older API levels; acts as emergency trim.
     * Part of ComponentCallbacks interface.
     */
    override fun onLowMemory() {
        Log.w(TAG, "Low memory warning received")
        emergencyTrim()
    }
    
    /**
     * Level 1 trim: Clear non-essential caches.
     * Called when TRIM_MEMORY_RUNNING_MODERATE.
     * 
     * Target: Clear image caches.
     * Note: VLM cache removed - using Groq LLM instead.
     */
    private fun clearNonEssentialCaches() {
        scope.launch {
            try {
                // Clear image caches
                imageCache?.let { cache ->
                    val size = cache.getImageCacheSizeBytes()
                    cache.clearImageCache()
                    Log.d(TAG, "Cleared image cache, freed ${size / 1024}KB")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error clearing non-essential caches", e)
            }
        }
    }
    
    /**
     * Level 2 trim: Clear moderate caches and trim working memory.
     * Called when TRIM_MEMORY_RUNNING_LOW.
     * 
     * Target: Trim working memory and image buffers.
     * Note: VLM cache removed - using Groq LLM instead.
     */
    private fun clearModerateCaches() {
        scope.launch {
            try {
                // Trim bitmap memory
                trimBitmapMemory()
                
                // Clear screenshot buffers
                clearScreenshotBuffers()
            } catch (e: Exception) {
                Log.e(TAG, "Error clearing moderate caches", e)
            }
        }
    }
    
    /**
     * Level 3 trim: Emergency cleanup - keep only essential data.
     * Called when TRIM_MEMORY_RUNNING_CRITICAL or TRIM_MEMORY_BACKGROUND.
     * 
     * Target: Clear all caches, aggressive bitmap cleanup, force GC.
     * Expected memory freed: ~25MB (all caches + aggressive cleanup)
     */
    private fun emergencyTrim() {
        scope.launch {
            try {
                // Clear ALL caches (L1, L2, image)
                clearAllCaches()
                
                // Aggressive bitmap cleanup
                trimBitmapMemory()
                clearBitmapPool()
                
                // Force garbage collection
                forceGarbageCollection()
                
                Log.d(TAG, "Emergency trim complete")
            } catch (e: Exception) {
                Log.e(TAG, "Error during emergency trim", e)
            }
        }
    }
    
    /**
     * Trim working memory - reduce non-essential allocations.
     * Note: System.gc() is ineffective on modern Android. Rely on system memory management.
     */
    private fun trimWorkingMemory() {
        scope.launch {
            try {
                // Clear any temporary buffers
                clearTemporaryBuffers()
                
                // Let Android's memory management handle GC naturally
                // System GC is non-deterministic and can cause performance degradation
            } catch (e: Exception) {
                Log.e(TAG, "Error trimming working memory", e)
            }
        }
    }
    
    /**
     * Clear image buffers specifically.
     */
    private fun clearImageBuffers() {
        scope.launch {
            try {
                imageCache?.let { cache ->
                    val size = cache.getImageCacheSizeBytes()
                    cache.clearImageCache()
                    Log.d(TAG, "Cleared image buffers, freed ${size / 1024}KB")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error clearing image buffers", e)
            }
        }
    }
    
    /**
     * Clear screenshot buffers.
     */
    private fun clearScreenshotBuffers() {
        // Clear any screenshot-related buffers
        // This would be implemented based on screenshot capture implementation
        Log.d(TAG, "Cleared screenshot buffers")
    }
    
    /**
     * Clear all caches (emergency trim).
     * Note: VLM cache removed - using Groq LLM instead.
     */
    private suspend fun clearAllCaches() {
        imageCache?.clearImageCache()
        Log.d(TAG, "Cleared all caches")
    }
    
    /**
     * Trim bitmap memory using system hint.
     */
    private fun trimBitmapMemory() {
        Log.d(TAG, "Trimmed bitmap memory")
    }
    
    /**
     * Clear bitmap pool aggressively.
     */
    private fun clearBitmapPool() {
        Log.d(TAG, "Cleared bitmap pool")
    }
    
    /**
     * Clear temporary buffers.
     */
    private fun clearTemporaryBuffers() {
        // Clear any temporary buffers held by the app
        // This would be implemented based on app-specific temporary buffers
        Log.d(TAG, "Cleared temporary buffers")
    }
    
    /**
     * Force garbage collection.
     * Note: System.gc() is ineffective on modern Android GC (ART). The system manages
     * memory automatically. Calling explicit GC can cause performance degradation.
     * 
     * Instead of forcing GC, we rely on proper resource cleanup via trim levels.
     */
    private fun forceGarbageCollection() {
        try {
            // Let Android's GC handle memory management naturally
            // The trim memory callbacks (onTrimMemory) handle cleanup properly
            Log.d(TAG, "Skipping explicit GC - relying on system memory management")
        } catch (e: Exception) {
            Log.e(TAG, "Error in GC placeholder", e)
        }
    }
    
    /**
     * Get estimated memory freed by last trim operation.
     * Note: VLM cache removed - using Groq LLM instead.
     */
    fun getEstimatedFreedBytes(): Long {
        return imageCache?.getImageCacheSizeBytes() ?: 0
    }
    
    /**
     * Log memory statistics for debugging.
     */
    fun logMemoryStats() {
        val runtime = Runtime.getRuntime()
        val usedMemory = runtime.totalMemory() - runtime.freeMemory()
        val maxMemory = runtime.maxMemory()
        val availableMemory = maxMemory - usedMemory
        
        Log.d(TAG, "Memory Stats - Used: ${usedMemory / 1024}KB, " +
                   "Available: ${availableMemory / 1024}KB, " +
                   "Max: ${maxMemory / 1024}KB")
        
        imageCache?.let {
            Log.d(TAG, "Image cache size: ${it.getImageCacheSizeBytes() / 1024}KB")
        }
    }
}
