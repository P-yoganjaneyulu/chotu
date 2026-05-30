package com.chotu

import android.app.Application
import android.content.ComponentCallbacks2
import android.util.Log
import com.chotu.analytics.AnalyticsTracker
import com.chotu.agent.VoiceStateManager
import com.chotu.agent.index.ToolSearchIndex
import com.chotu.behavior.BehaviorEngineController
import com.chotu.core.memory.MemorySystem
import com.chotu.core.state.StateCore
import com.chotu.mcp.MCPManager
import com.chotu.skill.SkillService
import com.chotu.util.MemoryManager
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Main Application class for Chotu.
 * 
 * All Shizuku-related state is managed by AppStateManager via Hilt injection.
 * See companion object for stateless utility methods.
 */
@HiltAndroidApp
class App : Application(), ComponentCallbacks2 {

    @Inject
    lateinit var memorySystem: MemorySystem

    @Inject
    lateinit var stateCore: StateCore

    @Inject
    lateinit var appStateManager: AppStateManager

    @Inject
    lateinit var memoryManager: MemoryManager

    // VLM cache removed - using Groq LLM instead

    @Inject
    lateinit var analyticsTracker: AnalyticsTracker

    @Inject
    lateinit var behaviorEngineController: BehaviorEngineController

    @Inject
    lateinit var mcpManager: MCPManager

    @Inject
    lateinit var skillService: SkillService

    @Inject
    lateinit var toolSearchIndex: ToolSearchIndex

    @Inject
    lateinit var voiceStateManager: VoiceStateManager

    // Coroutine scope for app-wide async operations
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onCreate() {
        super.onCreate()
        
        try {
            initializeShizuku()
            initializeMemoryManagement()
            initializeAnalytics()
            initializeBehaviorEngine()
            initializeAgentComponents()
            Log.d(TAG, "Chotu App initialized successfully")
        } catch (e: Exception) {
            Log.e(TAG, "App initialization failed, continuing with limited functionality", e)
        }
    }

    /**
     * Initialize LLM-as-Router components: MCP, Skills, Tool Index, Voice State.
     * These must be ready BEFORE the first voice command is processed.
     */
    private fun initializeAgentComponents() {
        appScope.launch(Dispatchers.IO) {
            try {
                // 1. Initialize MCP manager (registers local tools)
                mcpManager.initialize()
                Log.d(TAG, "MCPManager initialized")
                
                // 2. Initialize Skill service (loads built-in skills)
                skillService.initialize()
                Log.d(TAG, "SkillService initialized")
                
                // 3. Rebuild tool search index with available tools
                toolSearchIndex.rebuild()
                Log.d(TAG, "ToolSearchIndex rebuilt")
                
                // Note: VoiceStateManager requires viewModelScope, so it's initialized
                // in HomeViewModel.init() instead
                
            } catch (e: Exception) {
                Log.e(TAG, "Failed to initialize agent components", e)
            }
        }
    }

    private fun initializeShizuku() {
        try {
            appStateManager.initialize()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize Shizuku", e)
        }
    }

    private fun initializeMemoryManagement() {
        try {
            registerCachesWithMemoryManager()
            registerComponentCallbacks(memoryManager as android.content.ComponentCallbacks2)
            Log.d(TAG, "Memory management initialized")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize memory management", e)
        }
    }

    private fun initializeAnalytics() {
        try {
            trackerInstance = analyticsTracker
            analyticsTracker.logAppStarted()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize analytics", e)
        }
    }

    private fun initializeBehaviorEngine() {
        try {
            behaviorEngineController.initialize()
            if (behaviorEngineController.isEnabled()) {
                behaviorEngineController.enable()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize behavior engine", e)
        }
    }

    /**
     * Register caches with MemoryManager.
     * Note: VLM cache removed - using Groq LLM instead.
     */
    private fun registerCachesWithMemoryManager() {
        // Cache registration handled by new agent module
        Log.d(TAG, "Memory management initialized")
    }

    override fun onTerminate() {
        super.onTerminate()
        appStateManager.cleanup()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        memoryManager.onTrimMemory(level)
    }
    
    override fun onLowMemory() {
        super.onLowMemory()
        memoryManager.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
    }

    companion object {
        private const val TAG = "ChotuApp"
        
        // Static reference to AnalyticsTracker for Compose UI access
        @JvmStatic
        private var trackerInstance: AnalyticsTracker? = null
        
        /**
         * Get the AnalyticsTracker instance.
         * Can be called from Compose contexts without Hilt injection.
         */
        @JvmStatic
        fun getTracker(): AnalyticsTracker = trackerInstance
            ?: throw IllegalStateException("AnalyticsTracker not initialized. App.onCreate() may not have completed.")
        
        /**
         * Check if Shizuku is installed on the device.
         * This is a stateless utility method that can be called without App instance.
         * 
         * For proper Hilt integration, use AppStateManager.isShizukuInstalled() instead.
         */
        @JvmStatic
        fun isShizukuInstalled(context: android.content.Context): Boolean {
            return try {
                context.packageManager.getPackageInfo("moe.shizuku.privileged.api", 0)
                true
            } catch (e: android.content.pm.PackageManager.NameNotFoundException) {
                false
            }
        }
    }
}
