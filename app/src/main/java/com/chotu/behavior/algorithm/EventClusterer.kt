package com.chotu.behavior.algorithm

import com.chotu.behavior.domain.model.AbstractedEvent
import com.chotu.behavior.domain.model.Event
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Mini-Batch K-Means Event Clusterer.
 * 
 * Clusters AbstractedEvents based on normalized numeric features:
 * - EventType (ordinal encoded)
 * - TimeSlot (ordinal encoded)
 * - DayOfWeek (circular encoded: sin/cos)
 * - AppCategory (ordinal encoded)
 * - LocationType (ordinal encoded)
 * 
 * Configuration:
 * - Mini-batch size: 32 events
 * - K: starts at 5, auto-adjusts to max 15 based on data volume
 * - Max iterations: 100
 * - Convergence threshold: centroid shift < 0.001
 * - Memory budget: under 8MB
 */
class EventClusterer {
    
    companion object {
        private const val MINI_BATCH_SIZE = 32
        private const val INITIAL_K = 5
        private const val MAX_K = 15
        private const val MAX_ITERATIONS = 100
        private const val CONVERGENCE_THRESHOLD = 0.001f
        
        // Feature dimension count
        private const val FEATURE_DIMENSION = 10
        
        // Estimated memory per centroid (10 floats + metadata)
        private const val CENTROID_MEMORY_BYTES = 10 * 4 + 64
    }
    
    // Current centroids (k x featureDimension)
    private var centroids: List<FloatArray> = emptyList()
    private var k: Int = INITIAL_K
    
    // Statistics for adaptive K
    private var totalEventsProcessed = 0
    
    /**
     * Extract normalized feature vector from AbstractedEvent.
     * 
     * Features:
     * [0] eventType ordinal (normalized 0-1)
     * [1] timeSlot ordinal (normalized 0-1)
     * [2] hour sin component (circular encoding)
     * [3] hour cos component (circular encoding)
     * [4] dayOfWeek sin component (circular encoding)
     * [5] dayOfWeek cos component (circular encoding)
     * [6] appCategory ordinal (normalized 0-1)
     * [7] locationType ordinal (normalized 0-1)
     * [8] relativeDayIndex (normalized 0-1, assumes max 90 days)
     * [9] isUserInitiated (binary)
     */
    fun extractFeatures(event: AbstractedEvent): FloatArray {
        return FloatArray(FEATURE_DIMENSION) { index ->
            when (index) {
                0 -> event.eventType.ordinal / Event.EventType.entries.size.toFloat()
                1 -> event.timeSlot.ordinal / AbstractedEvent.TimeSlot.entries.size.toFloat()
                2 -> sinHourOfDay(event.timestamp)
                3 -> cosHourOfDay(event.timestamp)
                4 -> sinDayOfWeek(event.dayOfWeek)
                5 -> cosDayOfWeek(event.dayOfWeek)
                6 -> event.appCategory.ordinal / AbstractedEvent.AppCategory.entries.size.toFloat()
                7 -> event.locationType.ordinal / Event.LocationType.entries.size.toFloat()
                8 -> (event.relativeDayIndex.coerceIn(0, 90) / 90f)
                9 -> if (event.isUserInitiated) 1f else 0f
                else -> 0f
            }
        }
    }
    
    /**
     * Circular encoding for hour of day (0-23).
     * Maps to 24-hour circle where hour 23 is adjacent to hour 0.
     */
    private fun sinHourOfDay(timestamp: java.time.Instant): Float {
        val hour = timestamp.atZone(java.time.ZoneId.systemDefault()).hour
        val radians = (2 * PI * hour / 24).toFloat()
        return sin(radians).toFloat()
    }
    
    private fun cosHourOfDay(timestamp: java.time.Instant): Float {
        val hour = timestamp.atZone(java.time.ZoneId.systemDefault()).hour
        val radians = (2 * PI * hour / 24).toFloat()
        return cos(radians).toFloat()
    }
    
    /**
     * Circular encoding for day of week.
     * Monday (1) to Sunday (7) mapped to circle.
     */
    private fun sinDayOfWeek(dayOfWeek: java.time.DayOfWeek): Float {
        val radians = (2 * PI * dayOfWeek.value / 7).toFloat()
        return sin(radians).toFloat()
    }
    
    private fun cosDayOfWeek(dayOfWeek: java.time.DayOfWeek): Float {
        val radians = (2 * PI * dayOfWeek.value / 7).toFloat()
        return cos(radians).toFloat()
    }
    
    /**
     * Find nearest cluster centroid for given features.
     * Uses Euclidean distance on normalized features.
     */
    fun findNearestCluster(features: FloatArray, centroids: List<FloatArray>): Int {
        if (centroids.isEmpty()) return -1
        
        var minDistance = Float.MAX_VALUE
        var nearestIndex = 0
        
        for (i in centroids.indices) {
            val distance = euclideanDistance(features, centroids[i])
            if (distance < minDistance) {
                minDistance = distance
                nearestIndex = i
            }
        }
        
        return nearestIndex
    }
    
    /**
     * Euclidean distance between two feature vectors.
     */
    private fun euclideanDistance(a: FloatArray, b: FloatArray): Float {
        var sum = 0f
        for (i in a.indices) {
            val diff = a[i] - b[i]
            sum += diff * diff
        }
        return sqrt(sum)
    }
    
    /**
     * Incremental update of centroids with new events.
     * Uses mini-batch K-Means algorithm.
     * 
     * @param currentCentroids Existing centroids (empty for first run)
     * @param newEvents New events to process
     * @return Updated centroids
     */
    fun incrementalUpdate(
        currentCentroids: List<FloatArray>,
        newEvents: List<AbstractedEvent>
    ): List<FloatArray> {
        if (newEvents.isEmpty()) return currentCentroids
        
        // Extract features from new events
        val features = newEvents.map { extractFeatures(it) }
        
        // Adaptive K: adjust based on total events processed
        totalEventsProcessed += newEvents.size
        k = calculateOptimalK(totalEventsProcessed)
        
        // Initialize centroids if empty
        val workingCentroids = if (currentCentroids.isEmpty()) {
            initializeCentroids(features, k)
        } else {
            currentCentroids.toList()
        }
        
        // Run mini-batch iterations
        return miniBatchKMeans(features, workingCentroids, MINI_BATCH_SIZE)
    }
    
    /**
     * Calculate optimal K based on data volume.
     * More data allows for more clusters without overfitting.
     */
    private fun calculateOptimalK(totalEvents: Int): Int {
        return when {
            totalEvents < 100 -> INITIAL_K
            totalEvents < 500 -> 8
            totalEvents < 1000 -> 10
            totalEvents < 2000 -> 12
            else -> MAX_K
        }
    }
    
    /**
     * Initialize centroids using k-means++ initialization.
     * Selects initial centroids with probability proportional to distance squared.
     */
    private fun initializeCentroids(features: List<FloatArray>, k: Int): List<FloatArray> {
        if (features.isEmpty()) return emptyList()
        
        val centroids = mutableListOf<FloatArray>()
        
        // Pick first centroid randomly
        centroids.add(features.random().copyOf())
        
        // Pick remaining centroids with k-means++ probability
        while (centroids.size < k) {
            val distances = features.map { feature ->
                val minDist = centroids.map { euclideanDistance(feature, it) }.min()
                minDist ?: Float.MAX_VALUE
            }
            
            val totalDistance = distances.sum()
            if (totalDistance <= 0f) break
            
            // Weighted random selection
            var randomValue = Math.random().toFloat() * totalDistance
            for (i in features.indices) {
                randomValue -= distances[i]
                if (randomValue <= 0f) {
                    centroids.add(features[i].copyOf())
                    break
                }
            }
            
            // Fallback if we didn't select
            if (centroids.size < k && centroids.last().contentHashCode() == 
                (centroids.getOrNull(centroids.size - 2)?.contentHashCode() ?: 0)) {
                centroids.add(features.random().copyOf())
            }
        }
        
        return centroids
    }
    
    /**
     * Mini-batch K-Means algorithm.
     * Processes small batches to converge centroids efficiently.
     */
    private fun miniBatchKMeans(
        features: List<FloatArray>,
        initialCentroids: List<FloatArray>,
        batchSize: Int
    ): List<FloatArray> {
        if (features.isEmpty()) return initialCentroids
        
        var centroids = initialCentroids.toMutableList()
        
        for (iteration in 0 until MAX_ITERATIONS) {
            // Sample random batch
            val batch = features.shuffled().take(batchSize)
            
            // Assign batch to nearest centroid
            val assignments = batch.map { findNearestCluster(it, centroids) }
            
            // Calculate centroid shifts
            var totalShift = 0f
            val newCentroids = List(centroids.size) { clusterId ->
                val clusterPoints = batch.zip(assignments)
                    .filter { it.second == clusterId }
                    .map { it.first }
                
                if (clusterPoints.isEmpty()) {
                    centroids[clusterId].copyOf()
                } else {
                    val newCentroid = FloatArray(FEATURE_DIMENSION) { dim ->
                        clusterPoints.map { it[dim] }.average().toFloat()
                    }
                    totalShift += euclideanDistance(centroids[clusterId], newCentroid)
                    newCentroid
                }
            }
            
            centroids = newCentroids.toMutableList()
            
            // Check convergence
            if (totalShift < CONVERGENCE_THRESHOLD) {
                break
            }
        }
        
        return centroids
    }
    
    /**
     * Get current centroids.
     */
    fun getCentroids(): List<FloatArray> = centroids
    
    /**
     * Get current K value.
     */
    fun getK(): Int = k
    
    /**
     * Get estimated memory usage in bytes.
     */
    fun getEstimatedMemoryBytes(): Int {
        val centroidMemory = centroids.size * CENTROID_MEMORY_BYTES
        val stateMemory = 1000 // Approximate state overhead
        return centroidMemory + stateMemory
    }
    
    /**
     * Check if memory budget is within limit (8MB).
     */
    fun isWithinMemoryBudget(): Boolean {
        return getEstimatedMemoryBytes() < 8 * 1024 * 1024
    }
    
    /**
     * Reset clusterer state.
     */
    fun reset() {
        centroids = emptyList()
        totalEventsProcessed = 0
        k = INITIAL_K
    }
}
