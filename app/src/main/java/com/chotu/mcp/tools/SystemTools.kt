package com.chotu.mcp.tools

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.wifi.WifiManager
import android.net.NetworkCapabilities
import android.net.ConnectivityManager
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.chotu.mcp.ToolDefinition
import com.chotu.mcp.ToolResult
import org.json.JSONObject

/**
 * Vibrate the device.
 */
class VibrateTool(private val context: Context) : LocalTool {
    override val definition = ToolDefinition(
        name = "vibrate",
        description = "Vibrate the device",
        inputSchema = mapOf(
            "type" to "object",
            "properties" to mapOf(
                "duration" to mapOf(
                    "type" to "integer",
                    "description" to "Duration in milliseconds (default: 500)"
                ),
                "pattern" to mapOf(
                    "type" to "array",
                    "items" to mapOf("type" to "integer"),
                    "description" to "Vibration pattern (pause, vibrate, pause, vibrate...)"
                )
            )
        )
    )

    override suspend fun execute(input: Map<String, Any>): ToolResult {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as android.os.VibratorManager
            vibratorManager.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as android.os.Vibrator
        }

        if (!vibrator.hasVibrator()) {
            return ToolResult(success = false, error = "Device has no vibrator")
        }

        val pattern = input["pattern"] as? List<*>
        val duration = (input["duration"] as? Number)?.toLong() ?: 500L

        if (pattern != null) {
            val patternArray = pattern.mapNotNull { (it as? Number)?.toLong() }.toLongArray()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(android.os.VibrationEffect.createWaveform(patternArray, -1))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(patternArray, -1)
            }
        } else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(android.os.VibrationEffect.createOneShot(duration, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(duration)
            }
        }

        return ToolResult(
            success = true,
            output = JSONObject().apply {
                put("action", "vibrate")
                put("duration_ms", duration)
            }.toString()
        )
    }
}

/**
 * Get current device location.
 */
class GetDeviceLocationTool(private val context: Context) : LocalTool {
    override val definition = ToolDefinition(
        name = "get_device_location",
        description = "Get current device location",
        inputSchema = mapOf(
            "type" to "object",
            "properties" to emptyMap<String, Any>()
        )
    )

    override suspend fun execute(input: Map<String, Any>): ToolResult {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) 
            != PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) 
            != PackageManager.PERMISSION_GRANTED) {
            return ToolResult(success = false, error = "Permission denied: ACCESS_FINE_LOCATION or ACCESS_COARSE_LOCATION")
        }

        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as android.location.LocationManager

        return try {
            val location = locationManager.getLastKnownLocation(android.location.LocationManager.GPS_PROVIDER)
                ?: locationManager.getLastKnownLocation(android.location.LocationManager.NETWORK_PROVIDER)

            if (location != null) {
                ToolResult(
                    success = true,
                    output = JSONObject().apply {
                        put("latitude", location.latitude)
                        put("longitude", location.longitude)
                        put("accuracy", location.accuracy)
                        put("provider", location.provider)
                        put("timestamp", java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault())
                            .format(java.util.Date(location.time)))
                    }.toString()
                )
            } else {
                ToolResult(success = false, error = "Location not available")
            }
        } catch (e: Exception) {
            ToolResult(success = false, error = "Failed to get location: ${e.message}")
        }
    }
}

/**
 * Toggle WiFi.
 */
class ToggleWifiTool(private val context: Context) : LocalTool {
    override val definition = ToolDefinition(
        name = "toggle_wifi",
        description = "Toggle WiFi on or off",
        inputSchema = mapOf(
            "type" to "object",
            "properties" to mapOf(
                "enabled" to mapOf(
                    "type" to "boolean",
                    "description" to "true to enable, false to disable"
                )
            ),
            "required" to listOf("enabled")
        )
    )

    override suspend fun execute(input: Map<String, Any>): ToolResult {
        val enabled = input["enabled"] as? Boolean
            ?: return ToolResult(success = false, error = "Enabled parameter required")

        try {
            val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            @Suppress("DEPRECATION")
            wifiManager.isWifiEnabled = enabled

            return ToolResult(
                success = true,
                output = JSONObject().apply {
                    put("action", "wifi_toggled")
                    put("enabled", enabled)
                }.toString()
            )
        } catch (e: Exception) {
            return ToolResult(success = false, error = "Failed to toggle WiFi: ${e.message}")
        }
    }
}

/**
 * Toggle Bluetooth.
 */
class ToggleBluetoothTool(private val context: Context) : LocalTool {
    override val definition = ToolDefinition(
        name = "toggle_bluetooth",
        description = "Toggle Bluetooth on or off",
        inputSchema = mapOf(
            "type" to "object",
            "properties" to mapOf(
                "enabled" to mapOf(
                    "type" to "boolean",
                    "description" to "true to enable, false to disable"
                )
            ),
            "required" to listOf("enabled")
        )
    )

    override suspend fun execute(input: Map<String, Any>): ToolResult {
        val enabled = input["enabled"] as? Boolean
            ?: return ToolResult(success = false, error = "Enabled parameter required")

        return try {
            val intent = Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            
            if (enabled) {
                context.startActivity(intent)
            } else {
                val bluetoothAdapter = BluetoothAdapter.getDefaultAdapter()
                bluetoothAdapter?.disable()
            }

            ToolResult(
                success = true,
                output = JSONObject().apply {
                    put("action", "bluetooth_toggled")
                    put("enabled", enabled)
                }.toString()
            )
        } catch (e: Exception) {
            ToolResult(success = false, error = "Failed to toggle Bluetooth: ${e.message}")
        }
    }
}

/**
 * Toggle Airplane Mode.
 */
class ToggleAirplaneModeTool(private val context: Context) : LocalTool {
    override val definition = ToolDefinition(
        name = "toggle_airplane_mode",
        description = "Toggle Airplane Mode on or off",
        inputSchema = mapOf(
            "type" to "object",
            "properties" to mapOf(
                "enabled" to mapOf(
                    "type" to "boolean",
                    "description" to "true to enable, false to disable"
                )
            ),
            "required" to listOf("enabled")
        )
    )

    override suspend fun execute(input: Map<String, Any>): ToolResult {
        val enabled = input["enabled"] as? Boolean
            ?: return ToolResult(success = false, error = "Enabled parameter required")

        return try {
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.AIRPLANE_MODE_ON,
                if (enabled) 1 else 0
            )
            
            val intent = Intent(Intent.ACTION_AIRPLANE_MODE_CHANGED).apply {
                putExtra("state", enabled)
            }
            context.sendBroadcast(intent)

            ToolResult(
                success = true,
                output = JSONObject().apply {
                    put("action", "airplane_mode_toggled")
                    put("enabled", enabled)
                }.toString()
            )
        } catch (e: Exception) {
            ToolResult(success = false, error = "Failed to toggle Airplane Mode: ${e.message}")
        }
    }
}

/**
 * Get available WiFi networks.
 */
class GetWifiNetworksTool(private val context: Context) : LocalTool {
    override val definition = ToolDefinition(
        name = "get_wifi_networks",
        description = "Get available WiFi networks (requires location permission)",
        inputSchema = mapOf(
            "type" to "object",
            "properties" to emptyMap<String, Any>()
        )
    )

    override suspend fun execute(input: Map<String, Any>): ToolResult {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) 
            != PackageManager.PERMISSION_GRANTED) {
            return ToolResult(success = false, error = "Permission denied: ACCESS_FINE_LOCATION")
        }

        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        
        @Suppress("DEPRECATION")
        val scanResults = wifiManager.scanResults

        val networks = scanResults.map { result ->
            JSONObject().apply {
                put("ssid", result.SSID)
                put("bssid", result.BSSID)
                put("signal_strength", WifiManager.calculateSignalLevel(result.level, 5))
                put("security", getSecurityType(result.capabilities))
                put("frequency", result.frequency)
            }
        }

        return ToolResult(
            success = true,
            output = JSONObject().apply {
                put("networks", org.json.JSONArray(networks))
                put("count", networks.size)
            }.toString()
        )
    }

    private fun getSecurityType(capabilities: String): String {
        return when {
            capabilities.contains("WPA3") -> "WPA3"
            capabilities.contains("WPA2") -> "WPA2"
            capabilities.contains("WPA") -> "WPA"
            capabilities.contains("WEP") -> "WEP"
            else -> "Open"
        }
    }
}

/**
 * Open device settings.
 */
class OpenSettingsTool(private val context: Context) : LocalTool {
    override val definition = ToolDefinition(
        name = "open_settings",
        description = "Open device settings",
        inputSchema = mapOf(
            "type" to "object",
            "properties" to mapOf(
                "page" to mapOf(
                    "type" to "string",
                    "description" to "Settings page to open (wifi, bluetooth, display, sound, battery, apps, general)"
                )
            )
        )
    )

    override suspend fun execute(input: Map<String, Any>): ToolResult {
        val page = input["page"] as? String ?: ""

        val intent = Intent(Settings.ACTION_SETTINGS)
        when (page.lowercase()) {
            "wifi" -> intent.action = Settings.ACTION_WIFI_SETTINGS
            "bluetooth" -> intent.action = Settings.ACTION_BLUETOOTH_SETTINGS
            "display" -> intent.action = Settings.ACTION_DISPLAY_SETTINGS
            "sound" -> intent.action = Settings.ACTION_SOUND_SETTINGS
            "battery" -> intent.action = Settings.ACTION_BATTERY_SAVER_SETTINGS
            "apps" -> intent.action = Settings.ACTION_APPLICATION_SETTINGS
            "general" -> intent.action = Settings.ACTION_SETTINGS
            "security" -> intent.action = Settings.ACTION_SECURITY_SETTINGS
            "network" -> intent.action = Settings.ACTION_NETWORK_OPERATOR_SETTINGS
            else -> intent.action = Settings.ACTION_SETTINGS
        }

        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        try {
            context.startActivity(intent)
            return ToolResult(
                success = true,
                output = JSONObject().apply {
                    put("action", "settings_opened")
                    put("page", page.ifEmpty { "main" })
                }.toString()
            )
        } catch (e: Exception) {
            return ToolResult(success = false, error = "Failed to open settings: ${e.message}")
        }
    }
}

/**
 * Get network information.
 */
class GetNetworkInfoTool(private val context: Context) : LocalTool {
    override val definition = ToolDefinition(
        name = "get_network_info",
        description = "Get current network connection information",
        inputSchema = mapOf(
            "type" to "object",
            "properties" to emptyMap<String, Any>()
        )
    )

    override suspend fun execute(input: Map<String, Any>): ToolResult {
        val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = connectivityManager.activeNetwork
        val capabilities = network?.let { connectivityManager.getNetworkCapabilities(it) }

        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        @Suppress("DEPRECATION")
        val wifiInfo = wifiManager.connectionInfo

        return ToolResult(
            success = true,
            output = JSONObject().apply {
                put("connected", capabilities != null)
                put("type", when {
                    capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true -> "WiFi"
                    capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true -> "Cellular"
                    capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true -> "Ethernet"
                    else -> "None"
                })
                if (capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) {
                    put("wifi_ssid", wifiInfo?.ssid?.replace("\"", "") ?: "Unknown")
                    put("wifi_rssi", wifiInfo?.rssi ?: 0)
                    put("wifi_link_speed", wifiInfo?.linkSpeed ?: 0)
                }
            }.toString()
        )
    }
}

/**
 * Check if device is connected to the internet.
 */
class IsConnectedTool(private val context: Context) : LocalTool {
    override val definition = ToolDefinition(
        name = "is_connected",
        description = "Check if device is connected to the internet",
        inputSchema = mapOf(
            "type" to "object",
            "properties" to emptyMap<String, Any>()
        )
    )

    override suspend fun execute(input: Map<String, Any>): ToolResult {
        val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = connectivityManager.activeNetwork
        val capabilities = network?.let { connectivityManager.getNetworkCapabilities(it) }
        
        val connected = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true &&
                       capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true

        return ToolResult(
            success = true,
            output = JSONObject().apply {
                put("connected", connected)
            }.toString()
        )
    }
}
