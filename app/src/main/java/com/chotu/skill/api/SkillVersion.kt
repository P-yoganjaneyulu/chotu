package com.chotu.skill.api

/**
 * Semantic versioning for skills.
 */
data class SkillVersion(
    val major: Int,
    val minor: Int,
    val patch: Int
) {
    val code: Int = major * 10000 + minor * 100 + patch
    
    override fun toString(): String = "$major.$minor.$patch"
    
    companion object {
        /**
         * Parse version from string like "1.0.0" or "1.0".
         */
        fun parse(version: String): SkillVersion {
            val parts = version.split(".").map { it.toIntOrNull() ?: 0 }
            return SkillVersion(
                major = parts.getOrElse(0) { 0 },
                minor = parts.getOrElse(1) { 0 },
                patch = parts.getOrElse(2) { 0 }
            )
        }
    }
    
    /**
     * Check if this version is compatible with the given minimum version.
     * Compatibility means major versions match.
     */
    fun isCompatibleWith(minVersion: SkillVersion): Boolean {
        return major == minVersion.major && this >= minVersion
    }
    
    operator fun compareTo(other: SkillVersion): Int {
        return when {
            major != other.major -> major.compareTo(other.major)
            minor != other.minor -> minor.compareTo(other.minor)
            else -> patch.compareTo(other.patch)
        }
    }
}
