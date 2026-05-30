package com.chotu.core.memory

import com.chotu.core.Constants
import com.chotu.core.state.ScreenContext
import com.chotu.core.state.Task
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Working memory for active task state.
 * FIX Issue: Added max entries with LRU eviction per enhancement_plan.
 * 
 * Uses LinkedHashMap with access-order for LRU eviction.
 * OOM risk mitigated by configurable max entries.
 */
@Singleton
class WorkingMemory @Inject constructor(
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES
) {
    companion object {
        const val DEFAULT_MAX_ENTRIES = 100
        private const val LRU_LOAD_FACTOR = 0.75f
    }

    // FIX Issue: LRU cache using LinkedHashMap with access-order
    // accessOrder=true ensures get() calls reorder entries (LRU behavior)
    private val lruCache = object : LinkedHashMap<String, Any>(maxEntries.coerceAtLeast(16), LRU_LOAD_FACTOR, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Any>?): Boolean {
            return size > maxEntries
        }
    }

    // FIX Issue #6: Use Mutex instead of @Synchronized for coroutine-safe synchronization
    private val mutex = Mutex()

    @Volatile
    private var _currentTask: Task? = null

    @Volatile
    private var _activePlan: List<String> = emptyList()

    @Volatile
    private var _currentStepIndex: Int = 0

    @Volatile
    private var _stepResults: ArrayDeque<StepResult> = ArrayDeque(Constants.MAX_TASK_STEPS)

    @Volatile
    private var _liveScreenState: ScreenContext = ScreenContext()

    /**
     * Store value in LRU cache with automatic eviction.
     * If cache exceeds max entries, oldest entry is removed.
     */
    suspend fun put(key: String, value: Any) = mutex.withLock {
        lruCache[key] = value
        evictIfNeeded()
    }

    /**
     * Retrieve value from LRU cache.
     * Accessing an entry moves it to the most recently used position.
     */
    suspend fun get(key: String): Any? = mutex.withLock {
        lruCache[key]
    }

    /**
     * Remove entry from cache.
     */
    suspend fun remove(key: String) = mutex.withLock {
        lruCache.remove(key)
    }

    /**
     * Check if key exists in cache.
     */
    suspend fun contains(key: String): Boolean = mutex.withLock {
        lruCache.containsKey(key)
    }

    /**
     * Get current cache size.
     */
    suspend fun size(): Int = mutex.withLock {
        lruCache.size
    }

    /**
     * Get all cache keys.
     */
    suspend fun keys(): Set<String> = mutex.withLock {
        lruCache.keys.toSet()
    }

    /**
     * Clear the LRU cache.
     */
    suspend fun clearCache() = mutex.withLock {
        lruCache.clear()
    }

    /**
     * Evict oldest entry if cache exceeds max size.
     * Called after each put() operation.
     */
    private fun evictIfNeeded() {
        while (lruCache.size > maxEntries) {
            val eldest = lruCache.entries.firstOrNull()
            if (eldest != null) {
                android.util.Log.v("WorkingMemory", "LRU evicting: ${eldest.key}")
                lruCache.remove(eldest.key)
            }
        }
    }

    suspend fun getCurrentTask(): Task? = mutex.withLock { _currentTask }

    suspend fun setCurrentTask(task: Task?) {
        mutex.withLock { _currentTask = task }
    }

    suspend fun getActivePlan(): List<String> = mutex.withLock { _activePlan.toList() }

    suspend fun setActivePlan(plan: List<String>) {
        mutex.withLock { _activePlan = plan }
    }

    suspend fun getCurrentStepIndex(): Int = mutex.withLock { _currentStepIndex }

    suspend fun setCurrentStepIndex(index: Int) {
        mutex.withLock { _currentStepIndex = index }
    }

    suspend fun getStepResults(): List<StepResult> = mutex.withLock { _stepResults.toList() }

    suspend fun addStepResult(result: StepResult) {
        mutex.withLock {
            if (_stepResults.size >= Constants.MAX_TASK_STEPS) _stepResults.removeFirst()
            _stepResults.addLast(result)
        }
    }

    suspend fun getLiveScreenState(): ScreenContext = mutex.withLock { _liveScreenState }

    suspend fun setLiveScreenState(state: ScreenContext) {
        mutex.withLock { _liveScreenState = state }
    }

    suspend fun clear() {
        mutex.withLock {
            _currentTask = null
            _activePlan = emptyList()
            _currentStepIndex = 0
            _stepResults.clear()
            _liveScreenState = ScreenContext()
            lruCache.clear()
        }
    }

    /**
     * Get cache statistics for monitoring.
     */
    fun getCacheStats(): CacheStats = CacheStats(
        maxEntries = maxEntries,
        currentSize = lruCache.size,
        oldestKey = lruCache.entries.firstOrNull()?.key,
        newestKey = lruCache.entries.lastOrNull()?.key
    )
}

data class CacheStats(
    val maxEntries: Int,
    val currentSize: Int,
    val oldestKey: String?,
    val newestKey: String?
) {
    val usagePercent: Float
        get() = if (maxEntries > 0) (currentSize.toFloat() / maxEntries) * 100f else 0f
}

data class StepResult(
    val stepIndex: Int,
    val description: String,
    val success: Boolean,
    val durationMs: Long,
    val errorReason: String? = null
)
