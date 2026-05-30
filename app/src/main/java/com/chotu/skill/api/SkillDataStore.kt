package com.chotu.skill.api

/**
 * Namespaced data storage for skills.
 */
interface SkillDataStore {
    /**
     * Store a string value.
     */
    suspend fun putString(key: String, value: String)
    
    /**
     * Get a string value.
     */
    suspend fun getString(key: String, default: String = ""): String
    
    /**
     * Store an integer value.
     */
    suspend fun putInt(key: String, value: Int)
    
    /**
     * Get an integer value.
     */
    suspend fun getInt(key: String, default: Int = 0): Int
    
    /**
     * Store a long value.
     */
    suspend fun putLong(key: String, value: Long)
    
    /**
     * Get a long value.
     */
    suspend fun getLong(key: String, default: Long = 0L): Long
    
    /**
     * Store a boolean value.
     */
    suspend fun putBoolean(key: String, value: Boolean)
    
    /**
     * Get a boolean value.
     */
    suspend fun getBoolean(key: String, default: Boolean = false): Boolean
    
    /**
     * Remove a value.
     */
    suspend fun remove(key: String)
    
    /**
     * Clear all data for this skill.
     */
    suspend fun clear()
    
    /**
     * Get all keys.
     */
    suspend fun getAllKeys(): Set<String>
}
