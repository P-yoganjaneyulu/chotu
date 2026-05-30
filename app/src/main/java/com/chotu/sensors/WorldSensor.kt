package com.chotu.sensors

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.StatFs
import com.chotu.core.eventbus.ChotuEvent
import com.chotu.core.eventbus.EventBus
import com.chotu.core.eventbus.NetworkType
import com.chotu.core.eventbus.PowerMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WorldSensor @Inject constructor(
    private val eventBus: EventBus
) {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var previousPowerMode: PowerMode? = null
    private var isScreenOn = true
    private var screenReceiver: BroadcastReceiver? = null

    fun start(context: Context) {
        screenReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                isScreenOn = when (intent.action) {
                    Intent.ACTION_SCREEN_ON -> true
                    Intent.ACTION_SCREEN_OFF -> false
                    else -> isScreenOn
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        // Use applicationContext to prevent Activity leak if context is an Activity
        context.applicationContext.registerReceiver(screenReceiver, filter)

        scope.launch {
            while (isActive) {
                checkBattery(context)
                checkNetwork(context)
                checkThermal(context)
                checkStorage(context)
                checkPowerMode(context)
                delay(30_000)
            }
        }
    }

    fun stop(context: Context) {
        screenReceiver?.let {
            try {
                context.unregisterReceiver(it)
            } catch (e: Exception) {
                // Receiver not registered
            }
        }
        screenReceiver = null
        scope.cancel()
    }

    private fun checkBattery(context: Context) {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager ?: return
        val level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val isCharging = bm.isCharging

        scope.launch {
            eventBus.emit(ChotuEvent.BatteryChanged(level, isCharging))
        }
    }

    private fun checkNetwork(context: Context) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val network = cm.activeNetwork
        val capabilities = cm.getNetworkCapabilities(network)

        val networkType = when {
            capabilities == null -> NetworkType.NONE
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkType.WIFI
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkType.G4
            else -> NetworkType.NONE
        }

        scope.launch {
            eventBus.emit(ChotuEvent.NetworkChanged(networkType))
        }
    }

    private fun checkThermal(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            val headroom = pm.getThermalHeadroom(1)
            if (headroom in 0.0..0.25) {
                scope.launch {
                    eventBus.emit(ChotuEvent.ThermalWarning(headroom.toFloat()))
                }
            }
        }
    }

    private fun checkStorage(context: Context) {
        val stat = StatFs(context.filesDir.path)
        val availMb = stat.availableBytes / (1024L * 1024L)
        if (availMb < 50) {
            scope.launch {
                eventBus.emit(ChotuEvent.StorageLow(availMb))
            }
        }
    }

    private fun checkPowerMode(context: Context) {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager ?: return
        val level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)

        val powerMode = determinePowerMode(level)

        if (powerMode != previousPowerMode) {
            val previous = previousPowerMode ?: PowerMode.ACTIVE
            previousPowerMode = powerMode
            scope.launch {
                eventBus.emit(ChotuEvent.PowerModeChanged(previous, powerMode))
            }
        }
    }

    private fun determinePowerMode(batteryLevel: Int): PowerMode = when {
        batteryLevel < 20 -> PowerMode.SLEEP
        !isScreenOn -> PowerMode.WATCH
        else -> PowerMode.ACTIVE
    }
}
