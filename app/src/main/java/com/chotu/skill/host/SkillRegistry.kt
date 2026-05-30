package com.chotu.skill.host

import com.chotu.core.eventbus.EventBus
import com.chotu.skill.IntentHandler
import com.chotu.skill.Skill
import com.chotu.skill.api.SkillContext
import com.chotu.skill.api.SkillDataStore
import com.chotu.skill.api.SkillLogger
import com.chotu.skill.api.SkillManifest
import com.chotu.skill.api.SkillMessenger
import com.chotu.skill.api.SkillNotificationManager
import com.chotu.skill.api.SkillPermissionManager
import com.chotu.skill.api.SkillResult
import com.chotu.skill.api.SkillVersion
import com.chotu.skill.api.SkillHttpClient
import com.chotu.voice.PreferencesManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Central registry for managing skills.
 * Handles skill registration, lifecycle, and intent routing.
 */
@Singleton
class SkillRegistry @Inject constructor(
    private val eventBus: EventBus,
    private val preferencesManager: PreferencesManager
) {
    private val _skills = MutableStateFlow<Map<String, RegisteredSkill>>(emptyMap())
    val skills: StateFlow<Map<String, RegisteredSkill>> = _skills.asStateFlow()
    
    private val _enabledSkills = MutableStateFlow<Set<String>>(emptySet())
    val enabledSkills: StateFlow<Set<String>> = _enabledSkills.asStateFlow()
    
    /** Default implementations for skill context */
    private var defaultDataStoreFactory: (String) -> SkillDataStore = { SkillDataStoreImpl(it) }
    private var defaultMessengerFactory: (String, SkillRegistry) -> SkillMessenger = { id, reg -> SkillMessengerImpl(id, reg) }
    private var defaultPermissionManager: SkillPermissionManager? = null
    private var defaultHttpClient: SkillHttpClient? = null
    private var defaultLoggerFactory: (String) -> SkillLogger = { SkillLoggerImpl(it) }
    private var defaultNotificationManager: SkillNotificationManager? = null
    
    /**
     * Get all registered skills.
     */
    fun getAllSkills(): List<RegisteredSkill> = _skills.value.values.toList()
    
    /**
     * Get a specific skill by ID.
     */
    fun getSkill(id: String): RegisteredSkill? = _skills.value[id]
    
    /**
     * Get all skills that can handle an intent.
     * Returns skills sorted by confidence descending.
     */
    fun getSkillsForIntent(input: String): List<Pair<IntentHandler, Float>> {
        return _skills.value.values
            .filter { it.isEnabled && it.instance is IntentHandler }
            .map { skill -> skill.instance as IntentHandler }
            .map { handler -> handler to handler.canHandle(input) }
            .filter { (_, confidence) -> confidence > 0f }
            .sortedByDescending { (_, confidence) -> confidence }
    }
    
    /**
     * Get all skills of a specific type.
     */
    fun <T : Skill> getSkillsOfType(clazz: Class<T>): List<T> {
        return _skills.value.values
            .map { it.instance }
            .filterIsInstance(clazz)
            .filter { _enabledSkills.value.contains(it.manifest.id) }
    }
    
    /**
     * Register a skill with the registry.
     */
    suspend fun register(skill: Skill): RegistrationResult {
        val manifest = skill.manifest
        
        // Check for duplicate
        if (_skills.value.containsKey(manifest.id)) {
            return RegistrationResult.AlreadyExists(manifest.id)
        }
        
        val registeredSkill = RegisteredSkill(
            manifest = manifest,
            version = SkillVersion.parse(manifest.version),
            instance = skill,
            state = SkillState.REGISTERED,
            registeredAt = System.currentTimeMillis()
        )
        
        _skills.update { it + (manifest.id to registeredSkill) }
        
        return RegistrationResult.Success(manifest.id)
    }
    
    /**
     * Enable a skill, initializing its context.
     */
    suspend fun enable(skillId: String): RegistrationResult {
        val skill = _skills.value[skillId]
            ?: return RegistrationResult.NotFound(skillId)
        
        if (_enabledSkills.value.contains(skillId)) {
            return RegistrationResult.AlreadyEnabled(skillId)
        }
        
        return try {
            val context = createSkillContext(skill)
            skill.instance.onInitialize(context)
            
            _enabledSkills.update { it + skillId }
            _skills.update {
                it.toMutableMap().apply {
                    this[skillId] = this[skillId]!!.copy(state = SkillState.ENABLED)
                }
            }
            
            eventBus.emit(com.chotu.core.eventbus.ChotuEvent.SkillPackUpdated(
                locale = skill.manifest.id,
                version = skill.manifest.version
            ))
            
            RegistrationResult.Success(skillId)
        } catch (e: Exception) {
            _skills.update {
                it.toMutableMap().apply {
                    this[skillId] = this[skillId]!!.copy(state = SkillState.ERROR)
                }
            }
            RegistrationResult.InitFailed(skillId, e.message ?: "Unknown error")
        }
    }
    
    /**
     * Disable a skill, cleaning up its resources.
     */
    suspend fun disable(skillId: String): RegistrationResult {
        val skill = _skills.value[skillId]
            ?: return RegistrationResult.NotFound(skillId)
        
        if (!_enabledSkills.value.contains(skillId)) {
            return RegistrationResult.NotEnabled(skillId)
        }
        
        return try {
            skill.instance.onShutdown()
            
            _enabledSkills.update { it - skillId }
            _skills.update {
                it.toMutableMap().apply {
                    this[skillId] = this[skillId]!!.copy(state = SkillState.DISABLED)
                }
            }
            
            RegistrationResult.Success(skillId)
        } catch (e: Exception) {
            RegistrationResult.Error(skillId, e.message ?: "Unknown error")
        }
    }
    
    /**
     * Unregister a skill, removing it from the registry.
     */
    suspend fun unregister(skillId: String): RegistrationResult {
        val skill = _skills.value[skillId]
            ?: return RegistrationResult.NotFound(skillId)
        
        if (_enabledSkills.value.contains(skillId)) {
            disable(skillId)
        }
        
        _skills.update { it - skillId }
        return RegistrationResult.Success(skillId)
    }
    
    /**
     * Route an intent to the appropriate skill.
     * Returns the skill result from the highest-confidence handler.
     */
    suspend fun routeIntent(input: String, userId: String): SkillResult {
        val handlers = getSkillsForIntent(input)
        
        if (handlers.isEmpty()) {
            return SkillResult.speak("I don't know how to handle that. Try a different command.")
        }
        
        val (handler, _) = handlers.first()
        val context = createSkillContext(getSkill(handler.manifest.id)!!)
        
        return try {
            handler.handle(input, context)
        } catch (e: Exception) {
            SkillResult.speak("An error occurred while processing your request.")
        }
    }
    
    /**
     * Create a skill context for the given skill.
     */
    private fun createSkillContext(skill: RegisteredSkill): SkillContext {
        return DefaultSkillContext(
            skillId = skill.manifest.id,
            userId = preferencesManager.javaClass.getDeclaredField("prefs").let {
                it.isAccessible = true
                (it.get(preferencesManager) as? android.content.SharedPreferences)
                    ?.getString("user_id", "default") ?: "default"
            } ?: "default",
            manifest = skill.manifest,
            data = defaultDataStoreFactory(skill.manifest.id),
            preferencesManager = preferencesManager,
            eventBus = eventBus,
            httpClient = defaultHttpClient ?: DefaultHttpClient(),
            logger = defaultLoggerFactory(skill.manifest.id),
            notificationManager = defaultNotificationManager ?: DefaultNotificationManager(),
            _messenger = defaultMessengerFactory(skill.manifest.id, this),
            _permissions = defaultPermissionManager ?: DefaultPermissionManager()
        )
    }
    
    /**
     * Set custom implementations for skill dependencies.
     */
    fun setDependencies(
        dataStoreFactory: (String) -> SkillDataStore = defaultDataStoreFactory,
        messengerFactory: (String, SkillRegistry) -> SkillMessenger = defaultMessengerFactory,
        permissionManager: SkillPermissionManager? = defaultPermissionManager,
        httpClient: SkillHttpClient? = defaultHttpClient,
        loggerFactory: (String) -> SkillLogger = defaultLoggerFactory,
        notificationManager: SkillNotificationManager? = defaultNotificationManager
    ) {
        defaultDataStoreFactory = dataStoreFactory
        defaultMessengerFactory = messengerFactory
        defaultPermissionManager = permissionManager
        defaultHttpClient = httpClient
        defaultLoggerFactory = loggerFactory
        defaultNotificationManager = notificationManager
    }
}

/**
 * Represents a registered skill with its metadata and state.
 */
data class RegisteredSkill(
    val manifest: SkillManifest,
    val version: SkillVersion,
    val instance: Skill,
    val state: SkillState,
    val registeredAt: Long,
    val signatureInfo: String? = null
) {
    val isEnabled: Boolean get() = state == SkillState.ENABLED
}

/**
 * State of a registered skill.
 */
enum class SkillState {
    REGISTERED,
    ENABLED,
    DISABLED,
    ERROR
}

/**
 * Result of a skill registration/management operation.
 */
sealed class RegistrationResult {
    data class Success(val skillId: String) : RegistrationResult()
    data class NotFound(val skillId: String) : RegistrationResult()
    data class AlreadyExists(val skillId: String) : RegistrationResult()
    data class AlreadyEnabled(val skillId: String) : RegistrationResult()
    data class NotEnabled(val skillId: String) : RegistrationResult()
    data class InitFailed(val skillId: String, val reason: String) : RegistrationResult()
    data class Error(val skillId: String, val reason: String) : RegistrationResult()
}

// ============== Default Implementations ==============

private class DefaultSkillContext(
    override val skillId: String,
    override val userId: String,
    override val manifest: SkillManifest,
    override val data: SkillDataStore,
    override val preferencesManager: PreferencesManager,
    override val eventBus: EventBus,
    override val httpClient: SkillHttpClient,
    override val logger: SkillLogger,
    override val notificationManager: SkillNotificationManager,
    private val _messenger: SkillMessenger,
    private val _permissions: SkillPermissionManager
) : SkillContext

private class SkillDataStoreImpl(
    private val skillId: String
) : SkillDataStore {
    private val store = ConcurrentHashMap<String, Any>()
    
    override suspend fun putString(key: String, value: String) {
        store["${skillId}_$key"] = value
    }
    
    override suspend fun getString(key: String, default: String): String {
        return store["${skillId}_$key"] as? String ?: default
    }
    
    override suspend fun putInt(key: String, value: Int) {
        store["${skillId}_$key"] = value
    }
    
    override suspend fun getInt(key: String, default: Int): Int {
        return store["${skillId}_$key"] as? Int ?: default
    }
    
    override suspend fun putLong(key: String, value: Long) {
        store["${skillId}_$key"] = value
    }
    
    override suspend fun getLong(key: String, default: Long): Long {
        return store["${skillId}_$key"] as? Long ?: default
    }
    
    override suspend fun putBoolean(key: String, value: Boolean) {
        store["${skillId}_$key"] = value
    }
    
    override suspend fun getBoolean(key: String, default: Boolean): Boolean {
        return store["${skillId}_$key"] as? Boolean ?: default
    }
    
    override suspend fun remove(key: String) {
        store.remove("${skillId}_$key")
    }
    
    override suspend fun clear() {
        store.keys.toList().filter { it.startsWith("${skillId}_") }.forEach { store.remove(it) }
    }
    
    override suspend fun getAllKeys(): Set<String> {
        return store.keys.filter { it.startsWith("${skillId}_") }.map { it.removePrefix("${skillId}_").substringBefore("_") }.toSet()
    }
}

private class SkillMessengerImpl(
    private val skillId: String,
    private val registry: SkillRegistry
) : SkillMessenger {
    private val messages = kotlinx.coroutines.flow.MutableSharedFlow<com.chotu.skill.api.SkillMessage>(replay = 0, extraBufferCapacity = 64)
    
    override suspend fun sendMessage(to: String, message: com.chotu.skill.api.SkillMessage) {
        val msg = message.copy(from = skillId, to = to)
        // In a real implementation, this would be routed to the target skill
        messages.emit(msg)
    }
    
    override fun subscribe(): kotlinx.coroutines.flow.Flow<com.chotu.skill.api.SkillMessage> = messages
    
    override suspend fun broadcast(message: com.chotu.skill.api.SkillMessage) {
        messages.emit(message.copy(from = skillId, to = null))
    }
}

private class DefaultPermissionManager : SkillPermissionManager {
    private val granted = ConcurrentHashMap<String, MutableSet<com.chotu.skill.api.HostCapability>>()
    
    override suspend fun hasPermission(skillId: String, capability: com.chotu.skill.api.HostCapability): Boolean {
        return granted[skillId]?.contains(capability) ?: (capability.level == com.chotu.skill.api.PermissionLevel.AUTOMATIC)
    }
    
    override suspend fun requestPermission(skillId: String, capability: com.chotu.skill.api.HostCapability, reason: String): Boolean {
        if (capability.level == com.chotu.skill.api.PermissionLevel.AUTOMATIC) {
            granted.getOrPut(skillId) { mutableSetOf() }.add(capability)
            return true
        }
        // For other levels, would prompt user - simplified here
        granted.getOrPut(skillId) { mutableSetOf() }.add(capability)
        return true
    }
    
    override suspend fun getPermissions(skillId: String): Map<com.chotu.skill.api.HostCapability, Boolean> {
        val skillGranted = granted[skillId] ?: emptySet()
        return com.chotu.skill.api.HostCapability.entries.associateWith { it in skillGranted }
    }
    
    override suspend fun revokePermission(skillId: String, capability: com.chotu.skill.api.HostCapability) {
        granted[skillId]?.remove(capability)
    }
}

private class DefaultHttpClient : SkillHttpClient {
    override suspend fun get(url: String, params: Map<String, String>): String {
        // Simplified implementation - would use actual HTTP client
        throw NotImplementedError("HTTP client not configured. Provide a real implementation.")
    }
    
    override suspend fun post(url: String, body: Map<String, Any>): String {
        throw NotImplementedError("HTTP client not configured. Provide a real implementation.")
    }
    
    override suspend fun put(url: String, body: Map<String, Any>): String {
        throw NotImplementedError("HTTP client not configured. Provide a real implementation.")
    }
    
    override suspend fun delete(url: String) {
        throw NotImplementedError("HTTP client not configured. Provide a real implementation.")
    }
}

private class SkillLoggerImpl(
    private val skillId: String
) : SkillLogger {
    override fun debug(message: String, tag: String?) {
        android.util.Log.d(tag ?: skillId, message)
    }
    
    override fun info(message: String, tag: String?) {
        android.util.Log.i(tag ?: skillId, message)
    }
    
    override fun warn(message: String, tag: String?) {
        android.util.Log.w(tag ?: skillId, message)
    }
    
    override fun error(message: String, throwable: Throwable?, tag: String?) {
        android.util.Log.e(tag ?: skillId, message, throwable)
    }
}

private class DefaultNotificationManager : SkillNotificationManager {
    override suspend fun showNotification(title: String, message: String, channelId: String, channelName: String) {
        // Would create and show notification - simplified
    }
    
    override suspend fun showNotificationWithActions(
        title: String,
        message: String,
        actions: List<com.chotu.skill.api.NotificationAction>,
        channelId: String,
        channelName: String
    ) {
        // Would create notification with actions - simplified
    }
    
    override suspend fun cancelNotification(notificationId: Int) {
        // Would cancel notification - simplified
    }
}
