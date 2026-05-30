package com.chotu.behavior.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.chotu.behavior.domain.model.AbstractedEvent
import com.chotu.behavior.domain.model.Sequence

/**
 * Room entity for Sequence.
 * App chain pattern with transition probabilities.
 */
@Entity(
    tableName = "sequences",
    indices = [
        Index(value = ["firstStepHash"]),
        Index(value = ["chainLength"]),
        Index(value = ["lastSeenAt"])
    ]
)
data class SequenceEntity(
    @PrimaryKey
    val id: String,
    val stepsJson: String,  // JSON array of SequenceStep
    val chainLength: Int,
    val firstStepHash: String,  // For quick lookup
    val support: Int,
    val confidence: Float,
    val firstSeenAt: Long,
    val lastSeenAt: Long,
    val isBidirectional: Boolean
) {
    fun toSequence(): Sequence {
        val steps = parseSteps(stepsJson)
        return Sequence(
            id = id,
            steps = steps,
            chainLength = chainLength,
            support = support,
            confidence = confidence,
            firstSeenAt = firstSeenAt,
            lastSeenAt = lastSeenAt,
            isBidirectional = isBidirectional
        )
    }
    
    companion object {
        fun fromSequence(sequence: Sequence): SequenceEntity {
            val firstHash = sequence.steps.firstOrNull()?.sourcePackageHash ?: ""
            return SequenceEntity(
                id = sequence.id,
                stepsJson = serializeSteps(sequence.steps),
                chainLength = sequence.chainLength,
                firstStepHash = firstHash,
                support = sequence.support,
                confidence = sequence.confidence,
                firstSeenAt = sequence.firstSeenAt,
                lastSeenAt = sequence.lastSeenAt,
                isBidirectional = sequence.isBidirectional
            )
        }
        
        internal fun parseSteps(json: String): List<Sequence.SequenceStep> {
            if (json.isEmpty() || json == "[]") return emptyList()
            
            val steps = mutableListOf<Sequence.SequenceStep>()
            val stepStrings = json.removePrefix("[").removeSuffix("]")
                .split("},{")
            
            for (stepStr in stepStrings) {
                val clean = stepStr.removePrefix("{").removeSuffix("}")
                val parts = clean.split(",")
                
                var order = 0
                var sourceHash = ""
                var sourceCat = AbstractedEvent.AppCategory.UNKNOWN
                var targetHash = ""
                var targetCat = AbstractedEvent.AppCategory.UNKNOWN
                var prob = 0f
                
                for (part in parts) {
                    val keyValue = part.split(":")
                    if (keyValue.size != 2) continue
                    
                    val key = keyValue[0].trim().removeSurrounding("\"")
                    val value = keyValue[1].trim().removeSurrounding("\"")
                    
                    when (key) {
                        "order" -> order = value.toIntOrNull() ?: 0
                        "sourcePackageHash" -> sourceHash = value
                        "targetPackageHash" -> targetHash = value
                        "transitionProbability" -> prob = value.toFloatOrNull() ?: 0f
                        "sourceAppCategory" -> sourceCat = try { 
                            AbstractedEvent.AppCategory.valueOf(value) 
                        } catch (e: Exception) { 
                            AbstractedEvent.AppCategory.UNKNOWN 
                        }
                        "targetAppCategory" -> targetCat = try { 
                            AbstractedEvent.AppCategory.valueOf(value) 
                        } catch (e: Exception) { 
                            AbstractedEvent.AppCategory.UNKNOWN 
                        }
                    }
                }
                
                if (sourceHash.isNotEmpty() && targetHash.isNotEmpty()) {
                    steps.add(Sequence.SequenceStep(
                        order = order,
                        sourcePackageHash = sourceHash,
                        sourceAppCategory = sourceCat,
                        targetPackageHash = targetHash,
                        targetAppCategory = targetCat,
                        transitionProbability = prob
                    ))
                }
            }
            
            return steps
        }
        
        private fun serializeSteps(steps: List<Sequence.SequenceStep>): String {
            return steps.joinToString(",", "[", "]") { step ->
                """{"order":${step.order},"sourcePackageHash":"${step.sourcePackageHash}","sourceAppCategory":"${step.sourceAppCategory.name}","targetPackageHash":"${step.targetPackageHash}","targetAppCategory":"${step.targetAppCategory.name}","transitionProbability":${step.transitionProbability}}"""
            }
        }
    }
}
