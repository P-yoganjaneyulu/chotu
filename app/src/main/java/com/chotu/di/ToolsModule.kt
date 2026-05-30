package com.chotu.di

import android.content.Context
import javax.inject.Qualifier
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import com.chotu.AppStateManager
import com.chotu.IShellService
import com.chotu.agent.ChotuAgentLoop
import com.chotu.analytics.AnalyticsTracker
import com.chotu.core.eventbus.EventBus
import com.chotu.core.memory.MemorySystem
import com.chotu.platform.AccessibilityController
import com.chotu.safety.ExecutionGuard
import com.chotu.sensors.ScreenSensor
import com.chotu.sensors.SensorFabric
import com.chotu.sensors.SignalSensor
import com.chotu.sensors.VoiceSensor
import com.chotu.sensors.WorldSensor
import com.chotu.tools.IntentEngine
import com.chotu.tools.MemoryTool
import com.chotu.tools.RamUsage
import com.chotu.tools.ScreenController
import com.chotu.tools.ScreenTool
import com.chotu.tools.StorageUsage
import com.chotu.tools.SystemInfo
import com.chotu.tools.SystemTool
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Singleton

// IntentEngineScope is defined in IntentEngineScope.kt in the same package

/**
 * Tools module providing all tool implementations and sensor fabric.
 * Contains screen control, system info, intent engine, and sensor management.
 */
@Module
@InstallIn(SingletonComponent::class)
object ToolsModule {

    // ============== Sensors ==============

    @Provides
    @Singleton
    fun provideScreenSensor(eventBus: EventBus, controller: AccessibilityController): ScreenSensor =
        ScreenSensor(eventBus, controller)

    @Provides
    @Singleton
    fun provideWorldSensor(eventBus: EventBus): WorldSensor = WorldSensor(eventBus)

    @Provides
    @Singleton
    fun provideSignalSensor(eventBus: EventBus): SignalSensor = SignalSensor(eventBus)

    @Provides
    @Singleton
    fun provideVoiceSensor(eventBus: EventBus): VoiceSensor = VoiceSensor(eventBus)

    @Provides
    @Singleton
    fun provideSensorFabric(
        screen: ScreenSensor,
        voice: VoiceSensor,
        world: WorldSensor,
        signal: SignalSensor
    ): SensorFabric = SensorFabric(screen, voice, world, signal)

    // ============== Tools ==============

    @Provides
    fun provideMemoryTool(memorySystem: MemorySystem): MemoryTool = MemoryTool(memorySystem)

    @Provides
    fun provideSystemTool(systemInfo: SystemInfo): SystemTool = SystemTool(systemInfo)

    @Provides
    fun provideIntentEngine(
        eventBus: EventBus,
        memorySystem: MemorySystem,
        screenTool: ScreenTool,
        memoryTool: MemoryTool,
        systemTool: SystemTool,
        analyticsTracker: AnalyticsTracker,
        @IntentEngineScope scope: CoroutineScope,
        chotuAgentLoop: ChotuAgentLoop
    ): IntentEngine = IntentEngine(
        eventBus, memorySystem, screenTool, memoryTool, systemTool, analyticsTracker, scope, chotuAgentLoop
    )

    @Provides
    fun provideScreenController(
        @ApplicationContext context: Context,
        accessibilityController: AccessibilityController,
        appStateManager: AppStateManager
    ): ScreenController {
        return object : ScreenController {
            override suspend fun tap(x: Int, y: Int): Boolean {
                return try {
                    accessibilityController.performClick(x.toFloat(), y.toFloat())
                    true
                } catch (e: Exception) { false }
            }

            override suspend fun longPress(x: Int, y: Int, durationMs: Int): Boolean {
                return try {
                    accessibilityController.performLongClick(x.toFloat(), y.toFloat())
                    true
                } catch (e: Exception) { false }
            }

            override suspend fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Int): Boolean {
                return try {
                    accessibilityController.performSwipe(x1.toFloat(), y1.toFloat(), x2.toFloat(), y2.toFloat(), durationMs)
                    true
                } catch (e: Exception) { false }
            }

            override suspend fun type(text: String): Boolean {
                return try {
                    accessibilityController.inputText(text)
                    true
                } catch (e: Exception) { false }
            }

            override suspend fun back(): Boolean {
                return try {
                    accessibilityController.goBack()
                    true
                } catch (e: Exception) { false }
            }

            override suspend fun home(): Boolean {
                return try {
                    accessibilityController.goHome()
                    true
                } catch (e: Exception) { false }
            }

            override suspend fun enter(): Boolean {
                return try {
                    accessibilityController.pressEnter()
                    true
                } catch (e: Exception) { false }
            }

            override suspend fun openApp(packageOrName: String): Boolean {
                return try {
                    val intent = context.packageManager.getLaunchIntentForPackage(packageOrName)
                    if (intent != null) {
                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(intent)
                        true
                    } else false
                } catch (e: Exception) { false }
            }

            override suspend fun screenshot(): ByteArray? {
                return withContext(Dispatchers.IO) {
                    try {
                        val cacheFile = File(context.cacheDir, "chotu_screen.png")

                        if (appStateManager.shizukuPermissionGranted) {
                            val binder = appStateManager.shellServiceBinder
                            if (binder != null) {
                                val stub = IShellService.Stub.asInterface(binder)
                                val result = stub.exec("screencap -p ${cacheFile.absolutePath}")

                                if (!result.startsWith("Error") && cacheFile.exists()) {
                                    val bytes = cacheFile.readBytes()
                                    cacheFile.delete()
                                    return@withContext bytes
                                }
                            }
                        }

                        try {
                            val mediaProjectionManager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE)
                            if (mediaProjectionManager is android.media.projection.MediaProjectionManager) {
                                return@withContext null
                            } else {
                                return@withContext null
                            }
                        } catch (e: Exception) {
                            return@withContext null
                        }
                    } catch (e: Exception) {
                        null
                    }
                }
            }

            override fun isScreenReady(): Boolean {
                return accessibilityController.isAttached()
            }
        }
    }

    @Provides
    fun provideScreenTool(
        @ApplicationContext context: Context,
        controller: ScreenController,
        executionGuard: ExecutionGuard
    ): ScreenTool = ScreenTool(controller, executionGuard, context)

    @Provides
    fun provideSystemInfo(@ApplicationContext context: Context): SystemInfo {
        return object : SystemInfo {
            override fun getBatteryLevel(): Int {
                return try {
                    val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                    (intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: 0)
                } catch (e: Exception) { 0 }
            }

            override fun isCharging(): Boolean {
                return try {
                    val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                    val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
                    status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
                } catch (e: Exception) { false }
            }

            override fun getRamUsage(): RamUsage {
                return try {
                    val runtime = Runtime.getRuntime()
                    val total = runtime.totalMemory()
                    val free = runtime.freeMemory()
                    RamUsage(total, free, total - free)
                } catch (e: Exception) { RamUsage(0, 0, 0) }
            }

            override fun getStorageUsage(): StorageUsage {
                return try {
                    val stat = android.os.StatFs(android.os.Environment.getDataDirectory().path)
                    val total = stat.blockCountLong * stat.blockSizeLong
                    val available = stat.availableBlocksLong * stat.blockSizeLong
                    StorageUsage(total, available, total - available)
                } catch (e: Exception) { StorageUsage(0, 0, 0) }
            }

            override fun getScreenOn(): Boolean {
                return try {
                    val display = context.display
                    display?.state == android.view.Display.STATE_ON
                } catch (e: Exception) { false }
            }

            override fun getNetworkType(): String {
                return try {
                    val connectivity = context.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
                    val network = connectivity.activeNetwork
                    val capabilities = connectivity.getNetworkCapabilities(network)
                    when {
                        capabilities?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) == true -> "WiFi"
                        capabilities?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) == true -> "Cellular"
                        else -> "None"
                    }
                } catch (e: Exception) { "Unknown" }
            }

            override fun isAirplaneMode(): Boolean {
                return try {
                    val connectivity = context.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
                    val networks = connectivity.allNetworks
                    networks.isEmpty() && connectivity.activeNetwork == null
                } catch (e: Exception) { false }
            }

            override fun getThermalStatus(): String {
                return try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val thermalManager = context.getSystemService("thermal") as? android.os.PowerManager
                        when (thermalManager?.currentThermalStatus) {
                            android.os.PowerManager.THERMAL_STATUS_NONE -> "Normal"
                            android.os.PowerManager.THERMAL_STATUS_LIGHT -> "Warm"
                            android.os.PowerManager.THERMAL_STATUS_MODERATE -> "Moderate"
                            android.os.PowerManager.THERMAL_STATUS_SEVERE -> "Severe"
                            android.os.PowerManager.THERMAL_STATUS_CRITICAL -> "Critical"
                            android.os.PowerManager.THERMAL_STATUS_EMERGENCY -> "Emergency"
                            android.os.PowerManager.THERMAL_STATUS_SHUTDOWN -> "Shutdown"
                            else -> "Unknown"
                        }
                    } else "Unknown"
                } catch (e: Exception) { "Unknown" }
            }
        }
    }
}
