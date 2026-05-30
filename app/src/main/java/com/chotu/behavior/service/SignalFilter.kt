package com.chotu.behavior.service

import com.chotu.behavior.domain.model.Event
import com.chotu.behavior.domain.model.FilteredSignal
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Signal Filter — Noise filtering for raw events.
 * 
 * Filter rules:
 * - DROP system-initiated events under 3 seconds
 * - DROP duplicate events within 2000ms
 * - DROP confidence below 0.3
 * - PASS all user-initiated events
 * - PASS all Chotu-involved events
 */
@Singleton
class SignalFilter @Inject constructor() {
    
    companion object {
        private const val MIN_DUPLICATION_WINDOW_MS = 2000L
        private const val MIN_CONFIDENCE = 0.3f
        private const val MIN_SYSTEM_EVENT_GAP_MS = 3000L
        
        private const val CHOTU_PACKAGE_PREFIX = "com.chotu"
        private val SYSTEM_PACKAGE_PREFIXES = listOf(
            "com.android.",
            "com.google.android.inputmethod",
            "com.android.systemui"
        )
    }
    
    private val recentEvents = mutableMapOf<String, Long>()
    private val lastEventTime = mutableMapOf<String, Long>()
    
    /**
     * Filter an event through noise filtering rules.
     * Returns FilteredSignal with filter decision.
     */
    fun filter(event: Event): FilteredSignal {
        // Rule 1: Drop confidence below threshold
        if (event.confidence < MIN_CONFIDENCE) {
            return createFilteredSignal(
                event = event,
                isPassing = false,
                reason = FilteredSignal.FilterReason.LOW_CONFIDENCE
            )
        }
        
        // Rule 2: User-initiated events always pass
        if (isUserInitiated(event)) {
            return createFilteredSignal(
                event = event,
                isPassing = true,
                reason = null
            )
        }
        
        // Rule 3: Chotu events always pass
        if (isChotuEvent(event)) {
            return createFilteredSignal(
                event = event,
                isPassing = true,
                reason = null
            )
        }
        
        // Rule 4: Drop system events under gap threshold
        if (isSystemEvent(event)) {
            if (isUnderMinGap(event)) {
                return createFilteredSignal(
                    event = event,
                    isPassing = false,
                    reason = FilteredSignal.FilterReason.SYSTEM_APP_FILTERED
                )
            }
        }
        
        // Rule 5: Drop duplicates within window
        val dedupKey = getDeduplicationKey(event)
        if (isDuplicate(dedupKey)) {
            return createFilteredSignal(
                event = event,
                isPassing = false,
                reason = FilteredSignal.FilterReason.DUPLICATE_WITHIN_WINDOW,
                deduplicationKey = dedupKey
            )
        }
        
        // Default: Pass
        return createFilteredSignal(
            event = event,
            isPassing = true,
            reason = null,
            deduplicationKey = dedupKey
        )
    }
    
    /**
     * Batch filter multiple events.
     */
    fun filterBatch(events: List<Event>): List<FilteredSignal> {
        return events.map { filter(it) }
    }
    
    /**
     * Get only passing signals from batch.
     */
    fun filterPassing(events: List<Event>): List<Event> {
        return events.map { filter(it) }
            .filter { it.isPassing }
            .map { it.originalEvent }
    }
    
    /**
     * Check if event was user-initiated.
     */
    private fun isUserInitiated(event: Event): Boolean {
        return when (event.eventType) {
            Event.EventType.APP_LAUNCH,
            Event.EventType.VOICE_COMMAND,
            Event.EventType.CALL_MADE,
            Event.EventType.MESSAGE_SENT -> true
            else -> false
        }
    }
    
    /**
     * Check if event involves Chotu.
     */
    private fun isChotuEvent(event: Event): Boolean {
        val packageName = event.sourcePackage ?: return false
        return packageName.startsWith(CHOTU_PACKAGE_PREFIX)
    }
    
    /**
     * Check if event is from system app.
     */
    private fun isSystemEvent(event: Event): Boolean {
        val packageName = event.sourcePackage ?: return false
        return SYSTEM_PACKAGE_PREFIXES.any { packageName.startsWith(it) }
    }
    
    /**
     * Check if system event is under minimum gap from last event.
     */
    private fun isUnderMinGap(event: Event): Boolean {
        val packageName = event.sourcePackage ?: return false
        val lastTime = lastEventTime[packageName] ?: return true
        
        val gap = event.timestamp.toEpochMilli() - lastTime
        return gap < MIN_SYSTEM_EVENT_GAP_MS
    }
    
    /**
     * Check if event is duplicate within window.
     */
    private fun isDuplicate(dedupKey: String): Boolean {
        val lastTime = recentEvents[dedupKey] ?: return false
        val gap = System.currentTimeMillis() - lastTime
        return gap < MIN_DUPLICATION_WINDOW_MS
    }
    
    /**
     * Generate deduplication key for event.
     */
    private fun getDeduplicationKey(event: Event): String {
        return "${event.eventType.name}:${event.sourcePackage ?: "unknown"}"
    }
    
    /**
     * Create FilteredSignal result.
     */
    private fun createFilteredSignal(
        event: Event,
        isPassing: Boolean,
        reason: FilteredSignal.FilterReason?,
        deduplicationKey: String? = null
    ): FilteredSignal {
        if (isPassing) {
            // Update tracking maps for passing events
            val packageName = event.sourcePackage
            if (packageName != null) {
                lastEventTime[packageName] = event.timestamp.toEpochMilli()
            }
            deduplicationKey?.let {
                recentEvents[it] = System.currentTimeMillis()
            }
        }
        
        return FilteredSignal(
            originalEvent = event,
            filterReason = reason,
            isPassing = isPassing,
            deduplicationKey = deduplicationKey,
            deduplicationWindowMs = MIN_DUPLICATION_WINDOW_MS
        )
    }
    
    /**
     * Clear deduplication cache.
     * Call periodically to prevent memory growth.
     */
    fun clearCache() {
        val now = System.currentTimeMillis()
        val threshold = now - (MIN_DUPLICATION_WINDOW_MS * 10)
        
        recentEvents.entries.removeIf { it.value < threshold }
        lastEventTime.entries.removeIf { it.value < threshold - 60000 }
    }
}
