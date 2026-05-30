package com.chotu.tools

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.chotu.core.response.ChotuResponse
import com.chotu.core.response.ResultItem
import com.chotu.core.response.ResultType
import com.chotu.safety.ExecutionGuard
import com.chotu.safety.GuardResult
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

interface ScreenController {
    suspend fun tap(x: Int, y: Int): Boolean
    suspend fun longPress(x: Int, y: Int, durationMs: Int = 1000): Boolean
    suspend fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Int = 500): Boolean
    suspend fun type(text: String): Boolean
    suspend fun back(): Boolean
    suspend fun home(): Boolean
    suspend fun enter(): Boolean
    suspend fun openApp(packageOrName: String): Boolean
    suspend fun screenshot(): ByteArray?
    // Fix #4: Check if screen/AccessibilityNodeInfo is available
    fun isScreenReady(): Boolean
}

class ScreenTool @Inject constructor(
    private val controller: ScreenController,
    private val executionGuard: ExecutionGuard,
    @ApplicationContext private val context: Context
) : ChotuTool {
    override val name = "screen"

    override suspend fun execute(input: ToolInput): ChotuResponse {
        val action = input.context["action"] as? String ?: return error("No action specified")
        
        // Fix #4: Check if screen/node is available before processing
        if (!controller.isScreenReady()) {
            return error("Screen not ready - accessibility service not available")
        }
        
        val guardCheck = executionGuard.check(
            com.chotu.core.state.ScreenContext()
        )
        
        when (guardCheck) {
            is GuardResult.Blocked -> {
                return ChotuResponse.Blocked(
                    reason = guardCheck.reason,
                    isSensitiveScreen = guardCheck.reason.contains("sensitive", ignoreCase = true)
                )
            }
            is GuardResult.Autonomous -> { }
            GuardResult.Allowed -> { }
        }
        
        return try {
            when (action) {
                "tap" -> {
                    val x = (input.context["x"] as? Number)?.toInt() ?: return error("Missing x")
                    val y = (input.context["y"] as? Number)?.toInt() ?: return error("Missing y")
                    val success = controller.tap(x, y)
                    if (success) actionCompleted("Tapped at ($x, $y)")
                    else error("Tap failed")
                }
                "long_press" -> {
                    val x = (input.context["x"] as? Number)?.toInt() ?: return error("Missing x")
                    val y = (input.context["y"] as? Number)?.toInt() ?: return error("Missing y")
                    val duration = (input.context["duration"] as? Number)?.toInt() ?: 1000
                    val success = controller.longPress(x, y, duration)
                    if (success) actionCompleted("Long pressed at ($x, $y) for ${duration}ms")
                    else error("Long press failed")
                }
                "swipe" -> {
                    val x1 = (input.context["x1"] as? Number)?.toInt() ?: return error("Missing x1")
                    val y1 = (input.context["y1"] as? Number)?.toInt() ?: return error("Missing y1")
                    val x2 = (input.context["x2"] as? Number)?.toInt() ?: return error("Missing x2")
                    val y2 = (input.context["y2"] as? Number)?.toInt() ?: return error("Missing y2")
                    val duration = (input.context["duration"] as? Number)?.toInt() ?: 500
                    val success = controller.swipe(x1, y1, x2, y2, duration)
                    if (success) actionCompleted("Swiped from ($x1,$y1) to ($x2,$y2)")
                    else error("Swipe failed")
                }
                "type" -> {
                    val text = input.text ?: return error("Missing text")
                    val success = controller.type(text)
                    if (success) actionCompleted("Typed: $text")
                    else error("Type failed")
                }
                "back" -> {
                    val success = controller.back()
                    if (success) actionCompleted("Back pressed")
                    else error("Back failed")
                }
                "home" -> {
                    val success = controller.home()
                    if (success) actionCompleted("Home pressed")
                    else error("Home failed")
                }
                "enter" -> {
                    val success = controller.enter()
                    if (success) actionCompleted("Enter pressed")
                    else error("Enter failed")
                }
                "open_app" -> {
                    val app = input.text ?: return error("Missing app name")
                    
                    // Validate package exists before attempting to open
                    val packageExists = try {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            context.packageManager.getPackageInfo(app, PackageManager.PackageInfoFlags.of(0))
                        } else {
                            @Suppress("DEPRECATION")
                            context.packageManager.getPackageInfo(app, 0)
                        }
                        true
                    } catch (e: PackageManager.NameNotFoundException) {
                        false
                    }
                    
                    if (!packageExists) {
                        return error("Package not found: $app. Please install the app first.")
                    }
                    
                    val success = controller.openApp(app)
                    if (success) actionCompleted("Opened: $app")
                    else error("Open app failed: $app")
                }
                "screenshot" -> {
                    val bytes = controller.screenshot()
                    if (bytes != null) {
                        ChotuResponse.ActionCompleted(
                            summary = "Screenshot captured",
                            stepsCompleted = 1,
                            result = ResultItem(
                                type = ResultType.FILE,
                                title = "Screenshot",
                                value = bytes.size.toString() + " bytes"
                            )
                        )
                    } else error("Screenshot failed")
                }
                else -> error("Unknown action: $action")
            }
        } catch (e: Exception) {
            error(e.message ?: "Unknown error")
        }
    }

    private fun actionCompleted(summary: String) = ChotuResponse.ActionCompleted(
        summary = summary,
        stepsCompleted = 1
    )

    private fun error(message: String) = ChotuResponse.Error(message)
}
