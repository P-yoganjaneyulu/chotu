package com.chotu.skill.api

import kotlinx.serialization.Serializable

/**
 * Skill manifest containing metadata and capabilities.
 */
@Serializable
data class SkillManifest(
    val id: String,
    val name: String,
    val version: String,
    val description: String,
    val permissions: List<String>,
    val intents: List<String>,
    val author: String = "Unknown",
    val icon: String? = null
) {
    companion object {
        /**
         * Create a manifest with default values.
         */
        fun create(
            id: String,
            name: String,
            version: String,
            description: String,
            permissions: List<String> = emptyList(),
            intents: List<String> = emptyList(),
            author: String = "Unknown"
        ): SkillManifest = SkillManifest(
            id = id,
            name = name,
            version = version,
            description = description,
            permissions = permissions,
            intents = intents,
            author = author
        )
    }
}
