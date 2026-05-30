package com.chotu.mcp.tools

import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings
import android.telephony.TelephonyManager
import com.chotu.mcp.ToolDefinition
import com.chotu.mcp.ToolResult
import org.json.JSONObject

/**
 * Get screen text using OCR (placeholder - requires Chotu OCR service).
 */
class GetScreenTextTool(private val context: Context) : LocalTool {
    override val definition = ToolDefinition(
        name = "get_screen_text",
        description = "Extract text from the current screen using OCR",
        inputSchema = mapOf(
            "type" to "object",
            "properties" to emptyMap<String, Any>()
        )
    )

    override suspend fun execute(input: Map<String, Any>): ToolResult {
        return ToolResult(
            success = true,
            output = JSONObject().apply {
                put("message", "Screen text extraction requires Chotu OCR service")
                put("note", "This tool is available through Chotu's internal services")
            }.toString()
        )
    }
}

/**
 * Perform gesture (placeholder - requires Chotu gesture service).
 */
class PerformGestureTool(private val context: Context) : LocalTool {
    override val definition = ToolDefinition(
        name = "perform_gesture",
        description = "Perform a touch gesture on the screen",
        inputSchema = mapOf(
            "type" to "object",
            "required" to listOf("gesture_type", "points"),
            "properties" to mapOf(
                "gesture_type" to mapOf(
                    "type" to "string",
                    "description" to "tap, swipe, long_press, scroll"
                ),
                "points" to mapOf(
                    "type" to "array",
                    "description" to "Array of [x, y] coordinates"
                ),
                "duration_ms" to mapOf("type" to "integer", "description" to "Duration")
            )
        )
    )

    override suspend fun execute(input: Map<String, Any>): ToolResult {
        return ToolResult(
            success = true,
            output = JSONObject().apply {
                put("message", "Gesture execution requires Chotu gesture service")
                put("note", "This tool is available through Chotu's internal services")
            }.toString()
        )
    }
}

/**
 * Take a screenshot (placeholder - requires Chotu screenshot service).
 */
class ScreenshotTool(private val context: Context) : LocalTool {
    override val definition = ToolDefinition(
        name = "screenshot",
        description = "Take a screenshot of the current screen",
        inputSchema = mapOf(
            "type" to "object",
            "properties" to emptyMap<String, Any>()
        )
    )

    override suspend fun execute(input: Map<String, Any>): ToolResult {
        return ToolResult(
            success = true,
            output = JSONObject().apply {
                put("message", "Screenshot requires Chotu screenshot service")
                put("note", "This tool is available through Chotu's internal services")
            }.toString()
        )
    }
}

/**
 * Get the accessibility tree (placeholder - requires Chotu accessibility service).
 */
class AccessibilityTreeTool(private val context: Context) : LocalTool {
    override val definition = ToolDefinition(
        name = "accessibility_tree",
        description = "Get the accessibility tree of the current screen",
        inputSchema = mapOf(
            "type" to "object",
            "properties" to emptyMap<String, Any>()
        )
    )

    override suspend fun execute(input: Map<String, Any>): ToolResult {
        return ToolResult(
            success = true,
            output = JSONObject().apply {
                put("message", "Accessibility tree requires Chotu accessibility service")
                put("note", "This tool is available through Chotu's internal services")
            }.toString()
        )
    }
}

/**
 * Get battery level and status.
 */
class GetBatteryLevelTool(private val context: Context) : LocalTool {
    override val definition = ToolDefinition(
        name = "get_battery_level",
        description = "Get current battery level and charging status",
        inputSchema = mapOf(
            "type" to "object",
            "properties" to emptyMap<String, Any>()
        )
    )

    override suspend fun execute(input: Map<String, Any>): ToolResult {
        val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val level = batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val isCharging = batteryManager.isCharging
        
        val intent = context.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
        val status = intent?.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1) ?: -1
        val statusText = when (status) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
            BatteryManager.BATTERY_STATUS_DISCHARGING -> "Discharging"
            BatteryManager.BATTERY_STATUS_FULL -> "Full"
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not charging"
            else -> "Unknown"
        }

        return ToolResult(
            success = true,
            output = JSONObject().apply {
                put("level", level)
                put("is_charging", isCharging)
                put("status", statusText)
            }.toString()
        )
    }
}

/**
 * Get device information.
 */
class GetDeviceInfoTool(private val context: Context) : LocalTool {
    override val definition = ToolDefinition(
        name = "get_device_info",
        description = "Get information about the device",
        inputSchema = mapOf(
            "type" to "object",
            "properties" to emptyMap<String, Any>()
        )
    )

    override suspend fun execute(input: Map<String, Any>): ToolResult {
        val telephonyManager = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        
        return ToolResult(
            success = true,
            output = JSONObject().apply {
                put("manufacturer", Build.MANUFACTURER)
                put("model", Build.MODEL)
                put("device", Build.DEVICE)
                put("product", Build.PRODUCT)
                put("android_version", Build.VERSION.RELEASE)
                put("sdk_int", Build.VERSION.SDK_INT)
                put("device_name", Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME) ?: Build.MODEL)
                if (telephonyManager != null) {
                    try {
                        put("phone_number", telephonyManager.line1Number ?: "Not available")
                    } catch (e: SecurityException) {
                        put("phone_number", "Permission denied")
                    }
                }
            }.toString()
        )
    }
}
