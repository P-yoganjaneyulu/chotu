package com.chotu.skill.util

import com.chotu.skill.api.SkillManifest
import kotlinx.serialization.json.Json
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString

/**
 * Parser for skill manifest JSON files.
 */
object SkillManifestParser {
    
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
    }
    
    /**
     * Parse a skill manifest from JSON string.
     */
    fun parse(jsonString: String): SkillManifest? {
        return try {
            json.decodeFromString<SkillManifest>(jsonString)
        } catch (e: Exception) {
            null
        }
    }
    
    /**
     * Serialize a skill manifest to JSON string.
     */
    fun serialize(manifest: SkillManifest): String {
        return json.encodeToString(manifest)
    }
    
    /**
     * Validate a skill manifest.
     */
    fun validate(manifest: SkillManifest): List<String> {
        val errors = mutableListOf<String>()
        
        if (manifest.id.isBlank()) {
            errors.add("Skill ID cannot be empty")
        }
        
        if (manifest.name.isBlank()) {
            errors.add("Skill name cannot be empty")
        }
        
        if (!manifest.version.matches(Regex("^\\d+\\.\\d+\\.\\d+$"))) {
            errors.add("Version must follow semantic versioning (e.g., 1.0.0)")
        }
        
        if (manifest.intents.isEmpty()) {
            errors.add("Skill must declare at least one intent")
        }
        
        return errors
    }
}
