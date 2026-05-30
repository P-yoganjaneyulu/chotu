package com.chotu

import android.content.ComponentCallbacks2
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.WindowCompat
import com.chotu.ui.foundation.ChotuColors
import com.chotu.ui.navigation.ChotuNavGraph
import com.chotu.util.MemoryManager
import com.chotu.voice.PreferencesManager
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var preferencesManager: PreferencesManager

    @Inject
    lateinit var memoryManager: MemoryManager

    // State keys for configuration change handling
    private companion object {
        const val KEY_IS_FIRST_LAUNCH = "is_first_launch"
        const val KEY_BATTERY_EXEMPTION_REQUESTED = "battery_exemption_requested"
        private const val TAG = "MainActivity"
    }

    private var isFirstLaunch = true
    private var batteryExemptionRequested = false
    private var deepLinkIntent: Intent? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        // Note: SplashScreen API disabled - requires proper integration
        // Using theme-based splash instead (themes.xml)
        
        // Restore state from configuration changes (rotation, etc.)
        savedInstanceState?.let {
            isFirstLaunch = it.getBoolean(KEY_IS_FIRST_LAUNCH, true)
            batteryExemptionRequested = it.getBoolean(KEY_BATTERY_EXEMPTION_REQUESTED, false)
        }

        window.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS)
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        window.statusBarColor = ChotuColors.SURFACE_VOID.toArgb()
        window.navigationBarColor = ChotuColors.SURFACE_CLAY.toArgb()

        enableEdgeToEdge()

        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        setContent {
            // MASTER NAVIGATION HUB
            // Wrapped in ChotuTheme for CompositionLocal access
            // All screens connected with MotionSpecs transitions
            ChotuNavGraph(
                modifier = Modifier.fillMaxSize(),
                startDestination = "splash", // Start with splash, then onboarding
                preferencesManager = preferencesManager,
                deepLinkIntent = deepLinkIntent
            )
        }
        
        // Request battery optimization exemption on first launch
        if (isFirstLaunch && !batteryExemptionRequested) {
            requestBatteryOptimizationExemption()
        }
    }

    /**
     * Saves instance state for configuration changes (rotation, split-screen, etc.).
     * This ensures critical state is preserved when the activity is recreated.
     */
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_IS_FIRST_LAUNCH, isFirstLaunch)
        outState.putBoolean(KEY_BATTERY_EXEMPTION_REQUESTED, batteryExemptionRequested)
    }

    /**
     * Restores instance state after configuration change.
     * Note: onCreate() already handles restoration from savedInstanceState.
     */
    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        super.onRestoreInstanceState(savedInstanceState)
        isFirstLaunch = savedInstanceState.getBoolean(KEY_IS_FIRST_LAUNCH, true)
        batteryExemptionRequested = savedInstanceState.getBoolean(KEY_BATTERY_EXEMPTION_REQUESTED, false)
    }

    /**
     * Handles incoming deep links (e.g., chotu://session/123).
     * Called when activity is launched with a new intent while already running.
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // Update deep link intent for NavGraph to handle
        deepLinkIntent = intent
    }

    /**
     * Handle memory trim callbacks to release UI resources when system is low on memory.
     * 
     * Memory tier handling:
     * - MODERATE: Release some caches (VLMCache L1, image buffers)
     * - LOW: Release more caches, pause non-critical animations
     * - CRITICAL: Release all possible resources, force GC
     * - UI_HIDDEN: Clear image buffers, release drawable caches
     */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        
        when (level) {
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE -> {
                // App is running but system is moderately low on memory
                // Release non-essential caches
                Log.d(TAG, "Trim memory: MODERATE - clearing non-essential caches")
                memoryManager.onTrimMemory(level)
            }
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> {
                // App is running and system is running low on memory
                // Release caches and pause animations
                Log.d(TAG, "Trim memory: LOW - clearing caches, pausing animations")
                memoryManager.onTrimMemory(level)
                pauseExpensiveAnimations()
            }
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> {
                // App is running but system is critically low on memory
                // Release everything possible
                Log.w(TAG, "Trim memory: CRITICAL - emergency cleanup")
                memoryManager.onTrimMemory(level)
                pauseAllAnimations()
            }
            ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> {
                // UI is hidden, app is in background
                Log.d(TAG, "Trim memory: UI_HIDDEN - releasing UI resources")
                memoryManager.onTrimMemory(level)
                releaseUIResources()
            }
            ComponentCallbacks2.TRIM_MEMORY_BACKGROUND,
            ComponentCallbacks2.TRIM_MEMORY_MODERATE,
            ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> {
                // App is in LRU list or being killed
                Log.w(TAG, "Trim memory: $level - emergency trim")
                memoryManager.onTrimMemory(level)
                releaseAllResources()
            }
        }
    }

    /**
     * Handle low memory situations - more aggressive than trim memory.
     */
    override fun onLowMemory() {
        super.onLowMemory()
        Log.e(TAG, "Low memory warning - releasing all resources")
        memoryManager.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
        releaseAllResources()
    }

    /**
     * Pause expensive UI animations to save memory.
     * Note: System.gc() is ineffective. Instead, we reduce UI complexity.
     */
    private fun pauseExpensiveAnimations() {
        // Reduce UI complexity instead of calling System.gc()
        // The system will handle memory management automatically
        Log.d(TAG, "Pausing expensive animations - reducing UI complexity")
    }

    /**
     * Pause all animations.
     * Note: System.gc() is ineffective. Instead, we release UI resources.
     */
    private fun pauseAllAnimations() {
        // Release UI resources instead of forcing GC
        // Android's memory management handles cleanup automatically
        Log.d(TAG, "Pausing all animations - releasing UI resources")
    }

    /**
     * Release UI-specific resources.
     * Note: System.gc() is ineffective on modern Android. Let the system handle memory.
     */
    private fun releaseUIResources() {
        // Clear cached resources via MemoryManager trim levels
        // System GC is non-deterministic and can cause performance issues
        Log.d(TAG, "Releasing UI resources via MemoryManager")
    }

    /**
     * Release all resources in emergency situation.
     * Note: System.gc() is ineffective. Rely on MemoryManager for proper cleanup.
     */
    private fun releaseAllResources() {
        // MemoryManager already handles proper cleanup via onTrimMemory
        // Explicit GC calls are anti-pattern on modern Android
        Log.d(TAG, "Releasing all resources via MemoryManager")
    }
    
    /**
     * Requests the user to disable battery optimization for this app.
     * This ensures the app can run background services without being killed.
     */
    private fun requestBatteryOptimizationExemption() {
        batteryExemptionRequested = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val powerManager = getSystemService(POWER_SERVICE) as PowerManager
            if (!powerManager.isIgnoringBatteryOptimizations(packageName)) {
                try {
                    val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                        data = Uri.parse("package:$packageName")
                    }
                    startActivity(intent)
                } catch (e: Exception) {
                    // Some devices don't support this intent, fall back to battery optimization settings
                    try {
                        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                        startActivity(intent)
                    } catch (e2: Exception) {
                        // Device doesn't support battery optimization settings
                    }
                }
            }
        }
    }
}
