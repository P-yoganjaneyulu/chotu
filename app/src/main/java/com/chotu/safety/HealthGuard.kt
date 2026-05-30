package com.chotu.safety

import android.content.Context
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.StatFs
import android.app.ActivityManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

enum class HealthStatus { OK, WARNING, BLOCKED }

/**
 * HealthGuard monitors system health metrics to ensure safe operation.
 * Thresholds define when operations should be blocked or warned about.
 */
@Singleton
class HealthGuard @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val activityManager: ActivityManager by lazy {
        context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    }

    private val powerManager: PowerManager by lazy {
        context.getSystemService(Context.POWER_SERVICE) as PowerManager
    }

    fun check(): HealthStatus {
        val ramStatus = checkRam()
        val batteryStatus = checkBattery()
        val thermalStatus = checkThermal()
        val storageStatus = checkStorage()

        return maxOf(ramStatus, batteryStatus, thermalStatus, storageStatus)
    }

    private fun checkRam(): HealthStatus {
        val memInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memInfo)
        val availMb = memInfo.availMem / (1024L * 1024L)

        return when {
            availMb < RAM_BLOCKED_THRESHOLD_MB -> HealthStatus.BLOCKED
            availMb < RAM_WARNING_THRESHOLD_MB -> HealthStatus.WARNING
            else -> HealthStatus.OK
        }
    }

    private fun checkBattery(): HealthStatus {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val isCharging = bm.isCharging

        return when {
            level < BATTERY_BLOCKED_THRESHOLD && !isCharging -> HealthStatus.BLOCKED
            level < BATTERY_WARNING_THRESHOLD -> HealthStatus.WARNING
            else -> HealthStatus.OK
        }
    }

    private fun checkThermal(): HealthStatus {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val headroom = powerManager.getThermalHeadroom(1)
            // getThermalHeadroom returns -1 if unavailable; only warn if headroom is available and low
            if (headroom >= 0 && headroom < THERMAL_HEADROOM_WARNING_THRESHOLD) {
                HealthStatus.WARNING
            } else {
                HealthStatus.OK
            }
        } else {
            HealthStatus.OK
        }
    }

    private fun checkStorage(): HealthStatus {
        val stat = StatFs(context.filesDir.path)
        val availMb = stat.availableBytes / (1024L * 1024L)

        return when {
            availMb < STORAGE_BLOCKED_THRESHOLD_MB -> HealthStatus.BLOCKED
            else -> HealthStatus.OK
        }
    }

    companion object {
        // RAM thresholds (in megabytes)
        private const val RAM_BLOCKED_THRESHOLD_MB = 150
        private const val RAM_WARNING_THRESHOLD_MB = 250

        // Battery thresholds (percentage)
        private const val BATTERY_BLOCKED_THRESHOLD = 15
        private const val BATTERY_WARNING_THRESHOLD = 30

        // Thermal headroom threshold (seconds of headroom before thermal throttling)
        private const val THERMAL_HEADROOM_WARNING_THRESHOLD = 0.3f

        // Storage threshold (in megabytes)
        private const val STORAGE_BLOCKED_THRESHOLD_MB = 50
    }
}
