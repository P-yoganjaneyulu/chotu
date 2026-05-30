package com.chotu.platform.execution

import android.graphics.Bitmap
import android.graphics.Rect
import org.json.JSONObject

/**
 * Represents the complete state of the current screen.
 * Combines activity identity (from Shizuku Binder IPC) with
 * semantic tree (from AccessibilityService) and optional screenshot.
 *
 * This is the primary input to the VLM for action planning.
 *
 * @property identity Current foreground activity identity
 * @property semanticTree Accessibility tree of UI elements
 * @property screenshot Optional screenshot (only when semantic tree insufficient)
 * @property screenshotReason Why screenshot was needed (if included)
 * @property captureTimestamp When this state was captured
 */
data class ScreenState(
    val identity: ActivityIdentity,
    val semanticTree: SemanticTree,
    val screenshot: ScreenshotData? = null,
    val screenshotReason: ScreenshotReason? = null,
    val captureTimestamp: Long = System.currentTimeMillis()
) {
    /**
     * Returns whether a screenshot was included.
     */
    val hasScreenshot: Boolean get() = screenshot != null

    /**
     * Returns the total size in bytes (for context size estimation).
     */
    fun estimatedSizeBytes(): Int {
        var size = semanticTree.estimatedJsonSize()
        screenshot?.let { size += it.sizeBytes }
        return size
    }

    /**
     * Returns whether this screen state is sufficient for VLM processing.
     * Screens with WebView or sparse elements may need screenshots.
     */
    val needsScreenshot: Boolean get() = screenshot != null

    /**
     * Converts to VLM context string (compact representation).
     */
    fun toVLMContext(): String {
        return buildString {
            append("Activity: ${identity.shortActivityName}\n")
            append("Package: ${identity.packageName}\n")
            append("Screen: ${semanticTree.screenWidth}x${semanticTree.screenHeight}\n")
            append("Elements: ${semanticTree.elementCount}\n")
            
            if (semanticTree.elementCount > 0) {
                append("\nUI Elements:\n")
                semanticTree.elements.take(20).forEach { element ->
                    val name = element.toDisplayName()
                    val type = element.className.substringAfterLast('.')
                    val bounds = "${element.centerX},${element.centerY}"
                    val flags = buildString {
                        if (element.isClickable) append("[tap]")
                        if (element.isEditable) append("[input]")
                        if (element.isScrollable) append("[scroll]")
                    }
                    append("  - $name ($type) at ($bounds) $flags\n")
                }
                if (semanticTree.elementCount > 20) {
                    append("  ... and ${semanticTree.elementCount - 20} more elements\n")
                }
            }
            
            screenshot?.let {
                append("\n[Screenshot available: ${it.width}x${it.height}, ${it.sizeBytes} bytes]\n")
                append("Reason: ${screenshotReason?.description ?: "unknown"}\n")
            }
        }
    }

    companion object {
        /**
         * Creates an empty screen state.
         */
        fun empty(): ScreenState = ScreenState(
            identity = ActivityIdentity.unknown(),
            semanticTree = SemanticTree.empty()
        )
    }
}

/**
 * Screenshot data container.
 *
 * @property bitmap Compressed screenshot bitmap
 * @property width Screenshot width in pixels
 * @param height Screenshot height in pixels
 * @param sizeBytes Approximate size in bytes after compression
 * @param captureMethod How the screenshot was captured
 */
data class ScreenshotData(
    val bitmap: Bitmap,
    val width: Int,
    val height: Int,
    val sizeBytes: Int,
    val captureMethod: CaptureMethod = CaptureMethod.SCREENCAP
) {
    companion object {
        /**
         * Creates from bitmap with size estimation.
         */
        fun fromBitmap(
            bitmap: Bitmap,
            captureMethod: CaptureMethod = CaptureMethod.SCREENCAP
        ): ScreenshotData {
            val byteCount = bitmap.allocationByteCount
            return ScreenshotData(
                bitmap = bitmap,
                width = bitmap.width,
                height = bitmap.height,
                sizeBytes = byteCount,
                captureMethod = captureMethod
            )
        }
    }
}

/**
 * Reason why a screenshot was captured.
 */
enum class ScreenshotReason(val description: String) {
    SPARSE_TREE("Semantic tree has fewer than 3 elements"),
    WEBVIEW_DETECTED("WebView or Canvas content detected"),
    GAME_CONTENT("Game content detected"),
    CUSTOM_VIEW("Custom view without accessibility support"),
    VLM_REQUESTED("VLM explicitly requested screenshot"),
    FALLBACK("AccessibilityService tree unavailable"),
    SECURITY_SENSITIVE("Sensitive content - using screenshot for display only")
}

/**
 * Method used to capture screenshot.
 */
enum class CaptureMethod {
    SCREENCAP,        // screencap command via Shizuku
    MEDIA_PROJECTION, // MediaProjection API
    ACCESSIBILITY     // ScreenshotHelper (if available)
}
