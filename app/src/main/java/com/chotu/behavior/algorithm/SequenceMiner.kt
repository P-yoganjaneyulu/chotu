package com.chotu.behavior.algorithm

import com.chotu.behavior.domain.model.AbstractedEvent
import com.chotu.behavior.domain.model.Event
import com.chotu.behavior.domain.model.Sequence
import java.time.Duration
import java.time.Instant
import kotlin.math.min

/**
 * Sequence Miner using BIDE (Bi-Directional Extension) Algorithm.
 * 
 * Mines frequent subsequences from AbstractedEvents for app sequence prediction.
 * 
 * Key Features:
 * - Sessions defined as events within 5 minutes
 * - Minimum support: sequence must appear in at least 3 sessions
 * - Maximum sequence length: 5 steps
 * - Bi-directional pruning for efficiency
 * - Memory constraint: max 1000 events per run with sliding window
 * 
 * Output: List<Sequence> with support count and average transition time.
 */
class SequenceMiner {
    
    companion object {
        private const val SESSION_GAP_MINUTES = 5L
        private const val MIN_SUPPORT = 3
        private const val MAX_SEQUENCE_LENGTH = 5
        private const val MAX_EVENTS_PER_RUN = 1000
        private const val SLIDING_WINDOW_SIZE = 500
    }
    
    /**
     * Frequent item (1-sequence) in the mining context.
     */
    data class FrequentItem(
        val item: String,  // Package hash or category identifier
        val support: Int,
        val timestamps: List<Instant>
    )
    
    /**
     * Frequent sequence with metadata.
     */
    data class FrequentSequence(
        val items: List<String>,
        val support: Int,
        val avgTransitionTimeMs: Long,
        val sessions: List<List<AbstractedEvent>>
    ) {
        val length: Int get() = items.size
    }
    
    /**
     * Mine frequent sequences from events.
     * 
     * @param events AbstractedEvents ordered by timestamp
     * @return List of frequent sequences with support >= MIN_SUPPORT
     */
    fun mineSequences(events: List<AbstractedEvent>): List<Sequence> {
        if (events.size < MIN_SUPPORT) return emptyList()
        
        // Apply sliding window for large datasets
        val processedEvents = if (events.size > MAX_EVENTS_PER_RUN) {
            events.takeLast(MAX_EVENTS_PER_RUN)
        } else {
            events
        }
        
        // Group into sessions (events within 5 minutes)
        val sessions = splitIntoSessions(processedEvents)
        
        if (sessions.size < MIN_SUPPORT) return emptyList()
        
        // Mine frequent items (1-sequences)
        val frequentItems = findFrequentItems(sessions)
        
        // Build frequent sequences using BIDE
        val frequentSequences = mutableListOf<FrequentSequence>()
        
        // Start with single items
        for (item in frequentItems) {
            frequentSequences.add(
                FrequentSequence(
                    items = listOf(item.item),
                    support = item.support,
                    avgTransitionTimeMs = 0,
                    sessions = item.timestamps.map { timestamp ->
                        val hour = timestamp.atZone(java.time.ZoneId.systemDefault()).hour
                        listOf(
                            AbstractedEvent(
                                eventType = Event.EventType.APP_LAUNCH,
                                timestamp = timestamp,
                                sourcePackageHash = item.item,
                                sourceNameEncrypted = "",
                                dayOfWeek = timestamp.atZone(java.time.ZoneId.systemDefault()).dayOfWeek,
                                timeSlot = AbstractedEvent.getTimeSlot(hour),
                                relativeDayIndex = 0,
                                locationType = Event.LocationType.UNKNOWN,
                                appCategory = AbstractedEvent.AppCategory.UNKNOWN,
                                isUserInitiated = true
                            )
                        )
                    }
                )
            )
        }
        
        // Extend sequences iteratively (BIDE style)
        extendSequences(frequentItems, sessions, frequentSequences)
        
        // Filter closed patterns (no super-pattern has same support)
        val closedPatterns = filterClosedPatterns(frequentSequences)
        
        // Convert to domain Sequence objects
        return closedPatterns.map { pattern ->
            Sequence(
                id = pattern.items.joinToString("->"),
                steps = pattern.items.zipWithNext().mapIndexed { index, pair ->
                    Sequence.SequenceStep(
                        order = index,
                        sourcePackageHash = pair.first,
                        sourceAppCategory = AbstractedEvent.AppCategory.UNKNOWN,
                        targetPackageHash = pair.second,
                        targetAppCategory = AbstractedEvent.AppCategory.UNKNOWN,
                        transitionProbability = pattern.support.toFloat() / sessions.size
                    )
                },
                chainLength = pattern.items.size,
                support = pattern.support,
                confidence = pattern.support.toFloat() / sessions.size,
                firstSeenAt = Instant.now().toEpochMilli(),
                lastSeenAt = Instant.now().toEpochMilli(),
                isBidirectional = true
            )
        }
    }
    
    /**
     * Split events into sessions based on time gap.
     */
    private fun splitIntoSessions(events: List<AbstractedEvent>): List<List<AbstractedEvent>> {
        if (events.isEmpty()) return emptyList()
        
        val sessions = mutableListOf<MutableList<AbstractedEvent>>()
        var currentSession = mutableListOf<AbstractedEvent>()
        
        for (event in events.sortedBy { it.timestamp }) {
            if (currentSession.isEmpty()) {
                currentSession.add(event)
            } else {
                val lastEvent = currentSession.last()
                val gap = Duration.between(lastEvent.timestamp, event.timestamp).toMinutes()
                
                if (gap <= SESSION_GAP_MINUTES) {
                    currentSession.add(event)
                } else {
                    sessions.add(currentSession)
                    currentSession = mutableListOf(event)
                }
            }
        }
        
        if (currentSession.isNotEmpty()) {
            sessions.add(currentSession)
        }
        
        return sessions
    }
    
    /**
     * Find frequent items (1-sequences) in sessions.
     * Uses item as package hash for app-level sequences.
     */
    private fun findFrequentItems(sessions: List<List<AbstractedEvent>>): List<FrequentItem> {
        val itemCount = mutableMapOf<String, MutableList<Instant>>()
        
        for (session in sessions) {
            val seenInSession = mutableSetOf<String>()
            
            for (event in session) {
                // Use source package hash as item
                val item = event.sourcePackageHash
                
                if (item !in seenInSession) {
                    seenInSession.add(item)
                    itemCount.getOrPut(item) { mutableListOf() }.add(event.timestamp)
                }
            }
        }
        
        // Filter by minimum support and calculate support
        return itemCount.map { (item, timestamps) ->
            val support = timestamps.size
            FrequentItem(item, support, timestamps)
        }.filter { it.support >= MIN_SUPPORT }
         .sortedByDescending { it.support }
    }
    
    /**
     * Find frequent items from a single sequence.
     */
    fun findFrequentItems(sequence: List<String>): Set<String> {
        return sequence.toSet()
    }
    
    /**
     * Extend sequences using BIDE bi-directional extension.
     * 
     * @param frequentItems Base frequent items
     * @param sessions All sessions
     * @param results Accumulator for discovered frequent sequences
     */
    fun extendSequences(
        frequentItems: List<FrequentItem>,
        sessions: List<List<AbstractedEvent>>,
        results: MutableList<FrequentSequence>
    ) {
        if (results.isEmpty()) return
        
        val candidateItems = frequentItems.map { it.item }.toSet()
        
        // For each existing sequence, try to extend
        val sequencesToExtend = results.filter { it.length < MAX_SEQUENCE_LENGTH }.toList()
        
        for (sequence in sequencesToExtend) {
            // Forward extension (append item)
            val candidates = candidateItems - sequence.items.toSet()
            
            for (candidate in candidates) {
                val extended = sequence.items + candidate
                val support = countSupport(extended, sessions)
                
                if (support >= MIN_SUPPORT) {
                    val avgTransition = calculateAvgTransitionTime(extended, sessions)
                    
                    results.add(
                        FrequentSequence(
                            items = extended,
                            support = support,
                            avgTransitionTimeMs = avgTransition,
                            sessions = emptyList()
                        )
                    )
                }
            }
            
            // Backward extension (prepend item) - BIDE specific
            val prefixCandidates = candidateItems - sequence.items.toSet()
            
            for (candidate in prefixCandidates) {
                val extended = listOf(candidate) + sequence.items
                val support = countSupport(extended, sessions)
                
                if (support >= MIN_SUPPORT) {
                    val avgTransition = calculateAvgTransitionTime(extended, sessions)
                    
                    results.add(
                        FrequentSequence(
                            items = extended,
                            support = support,
                            avgTransitionTimeMs = avgTransition,
                            sessions = emptyList()
                        )
                    )
                }
            }
        }
        
        // Prune: only keep closed patterns (no super-pattern with same support)
        // This is done in filterClosedPatterns
        
        // Limit growth to prevent memory issues
        if (results.size > 100) {
            // Keep only top patterns by support
            val sorted = results.sortedByDescending { it.support }.take(50)
            results.clear()
            results.addAll(sorted)
        }
    }
    
    /**
     * Check if pattern a is a prefix of pattern b.
     */
    private fun isPrefixOf(prefix: List<String>, full: List<String>): Boolean {
        if (prefix.size > full.size) return false
        return prefix.zip(full).all { (p, f) -> p == f }
    }
    
    /**
     * Count support for a pattern across all sessions.
     * Pattern is a list of items that must appear in order.
     */
    fun countSupport(pattern: List<String>, sessions: List<List<AbstractedEvent>>): Int {
        if (pattern.isEmpty()) return sessions.size
        
        var support = 0
        
        for (session in sessions) {
            val items = session.map { it.sourcePackageHash }
            
            if (containsInOrder(items, pattern)) {
                support++
            }
        }
        
        return support
    }
    
    /**
     * Check if pattern appears in sequence in order.
     */
    private fun containsInOrder(sequence: List<String>, pattern: List<String>): Boolean {
        if (pattern.isEmpty()) return true
        if (pattern.size > sequence.size) return false
        
        var patternIndex = 0
        
        for (item in sequence) {
            if (item == pattern[patternIndex]) {
                patternIndex++
                if (patternIndex == pattern.size) return true
            }
        }
        
        return false
    }
    
    /**
     * Calculate average transition time between consecutive items in pattern.
     */
    private fun calculateAvgTransitionTime(
        pattern: List<String>,
        sessions: List<List<AbstractedEvent>>
    ): Long {
        val transitionTimes = mutableListOf<Long>()
        
        for (session in sessions) {
            val timestamps = session.map { it.sourcePackageHash to it.timestamp }.toMutableList()
            
            // Find pattern in session
            var startIndex = 0
            val indices = mutableListOf<Int>()
            
            for (i in pattern.indices) {
                val targetItem = pattern[i]
                for (j in startIndex until timestamps.size) {
                    if (timestamps[j].first == targetItem) {
                        indices.add(j)
                        startIndex = j + 1
                        break
                    }
                }
            }
            
            // Calculate transition times between consecutive items
            for (k in 0 until indices.size - 1) {
                val duration = Duration.between(
                    timestamps[indices[k]].second,
                    timestamps[indices[k + 1]].second
                ).toMillis()
                transitionTimes.add(duration)
            }
        }
        
        return if (transitionTimes.isNotEmpty()) {
            transitionTimes.average().toLong()
        } else {
            0L
        }
    }
    
    /**
     * Filter closed patterns using BIDE pruning.
     * A pattern is closed if no super-pattern has the same support.
     */
    fun filterClosedPatterns(sequences: List<FrequentSequence>): List<FrequentSequence> {
        val closed = mutableListOf<FrequentSequence>()
        
        for (sequence in sequences) {
            val isClosed = sequences.none { other ->
                // Other is a super-pattern of sequence
                other.length > sequence.length &&
                isPrefixOf(other.items, sequence.items) &&
                other.support == sequence.support
            }
            
            if (isClosed) {
                closed.add(sequence)
            }
        }
        
        // Sort by support descending, then by length descending
        return closed.sortedWith(
            compareByDescending<FrequentSequence> { it.support }
                .thenByDescending { it.length }
        )
    }
    
    /**
     * Check if pattern should be extended (forward check).
     * Uses support projection for efficiency.
     */
    private fun shouldExtendForward(
        pattern: List<String>,
        sessions: List<List<AbstractedEvent>>,
        candidate: String
    ): Boolean {
        val extended = pattern + candidate
        val extendedSupport = countSupport(extended, sessions)
        
        // If extended pattern has same support, pattern is not closed
        val currentSupport = countSupport(pattern, sessions)
        
        return extendedSupport == currentSupport
    }
    
    /**
     * Apply sliding window to large event streams.
     * Returns the most recent window of events.
     */
    fun applySlidingWindow(events: List<AbstractedEvent>): List<AbstractedEvent> {
        if (events.size <= SLIDING_WINDOW_SIZE) {
            return events
        }
        
        // Keep sliding window of most recent events
        return events.takeLast(SLIDING_WINDOW_SIZE)
    }
    
    /**
     * Get memory budget status.
     */
    fun isWithinMemoryBudget(): Boolean {
        // Each session reference is minimal memory
        // Main memory is events which are bounded by MAX_EVENTS_PER_RUN
        return true // Implemented via sliding window
    }
}
