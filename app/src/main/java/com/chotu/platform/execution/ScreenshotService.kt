package com.chotu.platform.execution

import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.hardware.display.DisplayManager
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Display
import com.chotu.platform.execution.shizuku.ShellResult
import com.chotu.platform.execution.shizuku.ShizukuSystemService
import com.chotu.platform.execution.shizuku.ShizukuShellExecutor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume

/**
 * Service for capturing screenshots.
 * 
 * Screenshot is ONLY captured when:
 * 1. Semantic tree has < 3 elements (sparse)
 * 2. WebView or Canvas detected
 * 3. VLM explicitly requests it
 * 4. AccessibilityService tree unavailable
 *
 * @param context Application context
 */
class ScreenshotService(private val context: Context) {
    
    companion object {
        private const val TAG = "ScreenshotService"
        
        // Screenshot file location
        private const val SCREENSHOT_DIR = "/sdcard/Chotu"
        private const val SCREENSHOT_PREFIX = "screenshot_"
        
        // Quality settings
        private const val JPEG_QUALITY = 85
        private const val PNG_COMPRESSION = 6
        
        // Maximum screenshot dimensions
        private const val MAX_WIDTH = 1920
        private const val MAX_HEIGHT = 1080
        
        // Request code for MediaProjection
        private const val REQUEST_MEDIA_PROJECTION = 10001
    }
    
    private val shellExecutor = ShizukuShellExecutor()
    private val projectionManager: MediaProjectionManager by lazy {
        context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
    }
    
    private var mediaProjection: MediaProjection? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    
    // Callback for MediaProjection result
    private var projectionCallback: ((ScreenshotData?) -> Unit)? = null
    private var pendingIntent: android.app.PendingIntent? = null
    
    /**
     * Captures a screenshot using the most appropriate method.
     * 
     * Priority:
     * 1. screencap command via Shizuku (fastest, no permission needed)
     * 2. MediaProjection API (if user has granted permission)
     *
     * @param reason Why screenshot is needed
     * @return ScreenshotData or null if capture failed
     */
    suspend fun captureScreenshot(reason: ScreenshotReason): ScreenshotData? {
        // Try Shizuku screencap first (no user interaction needed)
        val shizukuResult = captureViaShizuku()
        if (shizukuResult != null) {
            return shizukuResult
        }
        
        // Fall back to MediaProjection
        return captureViaMediaProjection()
    }
    
    /**
     * Captures screenshot using screencap command via Shizuku.
     */
    private suspend fun captureViaShizuku(): ScreenshotData? {
        if (!ShizukuSystemService.hasPermission()) {
            Log.w(TAG, "Shizuku not available for screencap")
            return null
        }
        
        return withContext(Dispatchers.IO) {
            try {
                // Create screenshot file
                val screenshotFile = createScreenshotFile()
                
                // Execute screencap command
                val result = shellExecutor.execute("screencap -p $screenshotFile")
                
                when (result) {
                    is ShellResult.Success -> {
                        // Read the screenshot
                        loadBitmapFromFile(screenshotFile)?.let { bitmap ->
                            // Compress and return
                            val compressed = compressBitmap(bitmap)
                            ScreenshotData.fromBitmap(compressed, CaptureMethod.SCREENCAP)
                        }
                    }
                    is ShellResult.NonZeroExit -> {
                        Log.e(TAG, "screencap failed: ${result.error}")
                        null
                    }
                    else -> {
                        Log.e(TAG, "screencap error: $result")
                        null
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Screenshot capture failed: ${e.message}", e)
                null
            }
        }
    }
    
    /**
     * Captures screenshot using MediaProjection API.
     * Requires prior permission grant.
     */
    private suspend fun captureViaMediaProjection(): ScreenshotData? {
        val projection = mediaProjection ?: run {
            Log.w(TAG, "MediaProjection not available")
            return null
        }
        
        return withContext(Dispatchers.IO) {
            try {
                // Get display metrics
                val display = context.display ?: return@withContext null
                val size = android.graphics.Point()
                display.getRealSize(size)
                
                // Calculate scaled dimensions
                val (width, height) = calculateScaledDimensions(size.x, size.y)
                
                // Create virtual display
                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                
                // Note: Full MediaProjection capture would require setting up
                // ImageReader and VirtualDisplay. This is a simplified version.
                // For production, use MediaProjection with ImageReader.
                
                // For now, return a placeholder or use fallback
                Log.w(TAG, "Full MediaProjection capture not fully implemented")
                bitmap.recycle()
                null
                
            } catch (e: Exception) {
                Log.e(TAG, "MediaProjection capture failed: ${e.message}", e)
                null
            }
        }
    }
    
    /**
     * Starts MediaProjection for continuous screenshot capture.
     * Requires calling from Activity to show permission dialog.
     *
     * @param activity The activity to use for permission request
     * @param callback Callback with screenshot data when available
     */
    fun startProjection(
        activity: Activity,
        callback: (ScreenshotData?) -> Unit
    ) {
        projectionCallback = callback
        
        // Create intent for permission request
        val intent = projectionManager.createScreenCaptureIntent()
        activity.startActivityForResult(intent, REQUEST_MEDIA_PROJECTION)
    }
    
    /**
     * Handles the result from the permission request activity.
     * Call this from your Activity's onActivityResult.
     *
     * @param resultCode Result code from activity
     * @param data Intent data containing the projection token
     */
    fun onActivityResult(resultCode: Int, data: Intent?) {
        if (resultCode == Activity.RESULT_OK && data != null) {
            mediaProjection = projectionManager.getMediaProjection(resultCode, data)
            mediaProjection?.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    Log.d(TAG, "MediaProjection stopped")
                    mediaProjection = null
                }
            }, mainHandler)
            
            projectionCallback?.invoke(null) // Signal ready
        } else {
            projectionCallback?.invoke(null)
        }
    }
    
    /**
     * Captures a single frame from the active MediaProjection.
     */
    suspend fun captureProjectionFrame(): ScreenshotData? {
        val projection = mediaProjection ?: return null
        
        return withContext(Dispatchers.IO) {
            // Implementation would use ImageReader with virtual display
            // This is a placeholder for the full implementation
            Log.w(TAG, "Projection frame capture not fully implemented")
            null
        }
    }
    
    /**
     * Stops the active MediaProjection.
     */
    fun stopProjection() {
        mediaProjection?.stop()
        mediaProjection = null
    }
    
    /**
     * Checks if MediaProjection is currently active.
     */
    fun isProjectionActive(): Boolean = mediaProjection != null
    
    /**
     * Loads a bitmap from file with size limit check.
     */
    private fun loadBitmapFromFile(file: File): Bitmap? {
        if (!file.exists()) return null
        
        try {
            // First, decode bounds only
            val options = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            BitmapFactory.decodeFile(file.absolutePath, options)
            
            // Calculate sample size
            options.inSampleSize = calculateInSampleSize(
                options.outWidth, options.outHeight,
                MAX_WIDTH, MAX_HEIGHT
            )
            options.inJustDecodeBounds = false
            
            return BitmapFactory.decodeFile(file.absolutePath, options)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load bitmap: ${e.message}", e)
            return null
        } finally {
            // Clean up temp file
            file.delete()
        }
    }
    
    /**
     * Calculates optimal sample size for bitmap decoding.
     */
    private fun calculateInSampleSize(
        width: Int, height: Int,
        reqWidth: Int, reqHeight: Int
    ): Int {
        var inSampleSize = 1
        
        if (height > reqHeight || width > reqWidth) {
            val halfHeight = height / 2
            val halfWidth = width / 2
            
            while ((halfHeight / inSampleSize) >= reqHeight &&
                   (halfWidth / inSampleSize) >= reqWidth) {
                inSampleSize *= 2
            }
        }
        
        return inSampleSize
    }
    
    /**
     * Calculates scaled dimensions maintaining aspect ratio.
     */
    private fun calculateScaledDimensions(width: Int, height: Int): Pair<Int, Int> {
        val maxWidth = MAX_WIDTH
        val maxHeight = MAX_HEIGHT
        
        val ratio = minOf(
            maxWidth.toFloat() / width,
            maxHeight.toFloat() / height
        )
        
        return Pair(
            (width * ratio).toInt(),
            (height * ratio).toInt()
        )
    }
    
    /**
     * Compresses bitmap for efficient transmission.
     */
    private fun compressBitmap(bitmap: Bitmap): Bitmap {
        val (targetWidth, targetHeight) = calculateScaledDimensions(
            bitmap.width, bitmap.height
        )
        
        return if (targetWidth != bitmap.width || targetHeight != bitmap.height) {
            Bitmap.createScaledBitmap(bitmap, targetWidth, targetHeight, true).also {
                if (it != bitmap) bitmap.recycle()
            }
        } else {
            bitmap
        }
    }
    
    /**
     * Creates a temporary file for screencap output.
     */
    private fun createScreenshotFile(): File {
        val dir = File(SCREENSHOT_DIR)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return File(dir, "$SCREENSHOT_PREFIX$timestamp.png")
    }
    
    /**
     * Saves screenshot to external storage.
     */
    suspend fun saveScreenshot(bitmap: Bitmap, filename: String? = null): File? {
        return withContext(Dispatchers.IO) {
            try {
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                    "Chotu"
                )
                if (!dir.exists()) dir.mkdirs()
                
                val name = filename ?: "chotu_${System.currentTimeMillis()}.png"
                val file = File(dir, name)
                
                FileOutputStream(file).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, PNG_COMPRESSION, out)
                }
                
                file
            } catch (e: Exception) {
                Log.e(TAG, "Failed to save screenshot: ${e.message}", e)
                null
            }
        }
    }
    
    /**
     * Clears the screenshot directory.
     */
    fun clearScreenshotCache() {
        try {
            val dir = File(SCREENSHOT_DIR)
            dir.listFiles()?.forEach { it.delete() }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to clear screenshot cache: ${e.message}")
        }
    }
    
    /**
     * Gets the size of the screenshot cache.
     */
    fun getCacheSizeBytes(): Long {
        return try {
            val dir = File(SCREENSHOT_DIR)
            dir.listFiles()?.sumOf { it.length() } ?: 0L
        } catch (e: Exception) {
            0L
        }
    }
}
