package com.chotu.skill.api

/**
 * Permission levels for skill access to host capabilities.
 */
enum class PermissionLevel {
    /** Granted automatically upon skill installation */
    AUTOMATIC,
    
    /** Requires user approval on first use */
    ON_DEMAND,
    
    /** Requires explicit user grant in settings */
    EXPLICIT,
    
    /** Only for system-bundled skills */
    SYSTEM_ONLY
}

/**
 * Host capability that a skill can request access to.
 */
enum class HostCapability(
    val level: PermissionLevel,
    val description: String
) {
    // Location
    LOCATION_COARSE(PermissionLevel.ON_DEMAND, "Access approximate location"),
    LOCATION_FINE(PermissionLevel.EXPLICIT, "Access precise location"),
    
    // Camera & Media
    CAMERA(PermissionLevel.EXPLICIT, "Access camera"),
    GALLERY(PermissionLevel.ON_DEMAND, "Access photos"),
    MICROPHONE(PermissionLevel.EXPLICIT, "Record audio"),
    
    // Network
    INTERNET(PermissionLevel.AUTOMATIC, "Access internet"),
    
    // System
    NOTIFICATIONS(PermissionLevel.EXPLICIT, "Show notifications"),
    ALARMS(PermissionLevel.AUTOMATIC, "Access alarm clock"),
    CONTACTS(PermissionLevel.EXPLICIT, "Access contacts"),
    
    // Skills
    SKILL_MEMORY_READ(PermissionLevel.ON_DEMAND, "Read skill memory"),
    SKILL_MEMORY_WRITE(PermissionLevel.EXPLICIT, "Write to skill memory"),
    SKILL_COMMUNICATION(PermissionLevel.AUTOMATIC, "Communicate with other skills")
}

/**
 * Manages permission requests and grants for skills.
 */
interface SkillPermissionManager {
    /**
     * Check if a skill has a specific capability.
     */
    suspend fun hasPermission(skillId: String, capability: HostCapability): Boolean
    
    /**
     * Request a permission for a skill.
     * @return true if permission was granted, false otherwise
     */
    suspend fun requestPermission(
        skillId: String,
        capability: HostCapability,
        reason: String
    ): Boolean
    
    /**
     * Get all permissions for a skill.
     */
    suspend fun getPermissions(skillId: String): Map<HostCapability, Boolean>
    
    /**
     * Revoke a permission from a skill.
     */
    suspend fun revokePermission(skillId: String, capability: HostCapability)
}
