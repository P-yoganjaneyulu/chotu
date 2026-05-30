package com.chotu.mcp.tools

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import com.chotu.mcp.ToolDefinition
import com.chotu.mcp.ToolResult
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Get installed apps.
 */
class GetInstalledAppsTool(private val context: Context) : LocalTool {
    override val definition = ToolDefinition(
        name = "get_installed_apps",
        description = "Get list of installed applications",
        inputSchema = mapOf(
            "type" to "object",
            "properties" to mapOf(
                "system_apps" to mapOf(
                    "type" to "boolean",
                    "description" to "Include system apps (default: false)"
                ),
                "limit" to mapOf(
                    "type" to "integer",
                    "description" to "Maximum number of apps (default: 50)"
                )
            )
        )
    )

    override suspend fun execute(input: Map<String, Any>): ToolResult {
        val includeSystem = (input["system_apps"] as? Boolean) ?: false
        val limit = (input["limit"] as? Number)?.toInt() ?: 50

        val apps = context.packageManager.getInstalledApplications(PackageManager.GET_META_DATA)
            .filter { includeSystem || (it.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) == 0 }
            .take(limit)
            .map { app ->
                JSONObject().apply {
                    put("name", context.packageManager.getApplicationLabel(app).toString())
                    put("package", app.packageName)
                    put("version", try {
                        context.packageManager.getPackageInfo(app.packageName, 0).versionName
                    } catch (e: Exception) { "Unknown" })
                }
            }

        return ToolResult(
            success = true,
            output = JSONObject().apply {
                put("apps", JSONArray(apps))
                put("count", apps.size)
            }.toString()
        )
    }
}

/**
 * Get app information.
 */
class GetAppInfoTool(private val context: Context) : LocalTool {
    override val definition = ToolDefinition(
        name = "get_app_info",
        description = "Get information about an installed app",
        inputSchema = mapOf(
            "type" to "object",
            "properties" to mapOf(
                "package_name" to mapOf(
                    "type" to "string",
                    "description" to "Package name of the app"
                )
            ),
            "required" to listOf("package_name")
        )
    )

    override suspend fun execute(input: Map<String, Any>): ToolResult {
        val packageName = input["package_name"] as? String
            ?: return ToolResult(success = false, error = "Package name required")

        return try {
            val packageInfo = context.packageManager.getPackageInfo(packageName, 0)
            
            ToolResult(
                success = true,
                output = JSONObject().apply {
                    put("name", context.packageManager.getApplicationLabel(packageInfo.applicationInfo).toString())
                    put("package", packageInfo.packageName)
                    put("version", packageInfo.versionName)
                    put("version_code", packageInfo.versionCode)
                    put("first_install", SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
                        .format(Date(packageInfo.firstInstallTime)))
                    put("last_update", SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
                        .format(Date(packageInfo.lastUpdateTime)))
                    put("is_system_app", (packageInfo.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0)
                }.toString()
            )
        } catch (e: PackageManager.NameNotFoundException) {
            ToolResult(success = false, error = "App not found: $packageName")
        } catch (e: Exception) {
            ToolResult(success = false, error = "Failed to get app info: ${e.message}")
        }
    }
}

/**
 * Uninstall an app.
 */
class UninstallAppTool(private val context: Context) : LocalTool {
    override val definition = ToolDefinition(
        name = "uninstall_app",
        description = "Request to uninstall an app",
        inputSchema = mapOf(
            "type" to "object",
            "properties" to mapOf(
                "package_name" to mapOf(
                    "type" to "string",
                    "description" to "Package name of the app to uninstall"
                )
            ),
            "required" to listOf("package_name")
        )
    )

    override suspend fun execute(input: Map<String, Any>): ToolResult {
        val packageName = input["package_name"] as? String
            ?: return ToolResult(success = false, error = "Package name required")

        val intent = Intent(Intent.ACTION_DELETE).apply {
            data = Uri.parse("package:$packageName")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        try {
            context.startActivity(intent)
            return ToolResult(
                success = true,
                output = JSONObject().apply {
                    put("action", "uninstall_requested")
                    put("package", packageName)
                }.toString()
            )
        } catch (e: Exception) {
            return ToolResult(success = false, error = "Failed to uninstall: ${e.message}")
        }
    }
}

/**
 * Open an application.
 */
class OpenAppTool(private val context: Context) : LocalTool {
    override val definition = ToolDefinition(
        name = "open_app",
        description = "Open an application by package name or name",
        inputSchema = mapOf(
            "type" to "object",
            "required" to listOf("app"),
            "properties" to mapOf(
                "app" to mapOf("type" to "string", "description" to "Package name or app name")
            )
        )
    )

    override suspend fun execute(input: Map<String, Any>): ToolResult {
        val app = input["app"] as? String ?: return ToolResult(success = false, error = "App name required")

        return try {
            val intent = context.packageManager.getLaunchIntentForPackage(app)
                ?: Intent(Intent.ACTION_VIEW).apply {
                    data = Uri.parse("market://search?q=$app")
                }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)

            ToolResult(
                success = true,
                output = JSONObject().apply {
                    put("action", "app_opened")
                    put("app", app)
                }.toString()
            )
        } catch (e: Exception) {
            ToolResult(success = false, error = "Failed to open app: ${e.message}")
        }
    }
}
