package com.chotu.behavior.domain.model

/**
 * Event after initial noise filtering — still ephemeral.
 * Lives only in memory, never persisted.
 */
data class FilteredSignal(
    val originalEvent: Event,
    val filterReason: FilterReason?,
    val isPassing: Boolean,
    val deduplicationKey: String?,
    val deduplicationWindowMs: Long = 2000L
) {
    enum class FilterReason {
        DUPLICATE_WITHIN_WINDOW,
        SYSTEM_APP_FILTERED,
        LOW_CONFIDENCE,
        LOCATION_UNCERTAIN,
        TIME_ANOMALY
    }
}
