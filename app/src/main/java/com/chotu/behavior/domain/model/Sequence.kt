package com.chotu.behavior.domain.model

import java.util.UUID

/**
 * A→B→C chain of app transitions.
 * Used for app sequence prediction.
 */
data class Sequence(
    val id: String = UUID.randomUUID().toString(),
    val steps: List<SequenceStep>,
    val chainLength: Int,
    val support: Int,
    val confidence: Float,
    val firstSeenAt: Long,
    val lastSeenAt: Long,
    val isBidirectional: Boolean = false
) {
    data class SequenceStep(
        val order: Int,
        val sourcePackageHash: String,
        val sourceAppCategory: AbstractedEvent.AppCategory,
        val targetPackageHash: String,
        val targetAppCategory: AbstractedEvent.AppCategory,
        val transitionProbability: Float
    )
}
