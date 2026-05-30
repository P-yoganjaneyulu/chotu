package com.chotu.platform.execution

import android.hardware.input.IInputManager
import android.os.IBinder
import android.os.RemoteException
import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent
import com.chotu.platform.execution.shizuku.ShizukuSystemService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Input strategy using IInputManager via Shizuku Binder IPC.
 * 
 * This is the FASTEST and most RELIABLE input method.
 * Works on games, Flutter, React Native — nothing blocks it.
 * 
 * Part of InputExecutionService refactoring to separate concerns.
 */
class BinderInputStrategy {
    
    companion object {
        private const val TAG = "BinderInputStrategy"
        private const val TAP_DURATION_MS = 100L
        private const val INJECT_MODE_WAIT_FOR_FINISH = 2
    }
    
    private val inputManager: IInputManager? by lazy {
        try {
            if (!ShizukuSystemService.hasPermission()) {
                return@lazy null
            }
            
            val binder = ShizukuSystemService.getSystemServiceBinder(
                ShizukuSystemService.INPUT_SERVICE
            )
            if (binder != null) {
                IInputManager.Stub.asInterface(binder)
            } else {
                null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to get IInputManager: ${e.message}")
            null
        }
    }
    
    /**
     * Check if binder input is available.
     */
    fun isAvailable(): Boolean = inputManager != null
    
    /**
     * Execute tap via IInputManager.injectInputEvent().
     * Returns true if successful, null if method not available.
     */
    suspend fun executeTap(x: Int, y: Int): Boolean? {
        return withContext(Dispatchers.IO) {
            try {
                val im = inputManager ?: return@withContext null
                
                // Inject ACTION_DOWN
                val downEvent = MotionEvent.obtain(
                    SystemClock.uptimeMillis(),
                    SystemClock.uptimeMillis(),
                    MotionEvent.ACTION_DOWN,
                    x.toFloat(),
                    y.toFloat(),
                    0
                )
                
                val downResult = im.injectInputEvent(downEvent, INJECT_MODE_WAIT_FOR_FINISH)
                downEvent.recycle()
                
                if (!downResult) {
                    return@withContext false
                }
                
                // Small delay for tap duration
                SystemClock.sleep(TAP_DURATION_MS)
                
                // Inject ACTION_UP
                val upEvent = MotionEvent.obtain(
                    SystemClock.uptimeMillis(),
                    SystemClock.uptimeMillis(),
                    MotionEvent.ACTION_UP,
                    x.toFloat(),
                    y.toFloat(),
                    0
                )
                
                val upResult = im.injectInputEvent(upEvent, INJECT_MODE_WAIT_FOR_FINISH)
                upEvent.recycle()
                
                upResult
            } catch (e: RemoteException) {
                Log.w(TAG, "IInputManager inject failed: ${e.message}")
                null
            } catch (e: SecurityException) {
                Log.w(TAG, "IInputManager permission denied: ${e.message}")
                null
            } catch (e: Exception) {
                Log.w(TAG, "IInputManager error: ${e.message}")
                null
            }
        }
    }
    
    /**
     * Execute long press via IInputManager.
     */
    suspend fun executeLongPress(x: Int, y: Int): Boolean? {
        return withContext(Dispatchers.IO) {
            try {
                val im = inputManager ?: return@withContext null
                
                // ACTION_DOWN
                val downEvent = MotionEvent.obtain(
                    SystemClock.uptimeMillis(),
                    SystemClock.uptimeMillis(),
                    MotionEvent.ACTION_DOWN,
                    x.toFloat(),
                    y.toFloat(),
                    0
                )
                
                val downResult = im.injectInputEvent(downEvent, INJECT_MODE_WAIT_FOR_FINISH)
                downEvent.recycle()
                
                if (!downResult) return@withContext false
                
                // Wait for long press duration (500ms typical)
                SystemClock.sleep(500)
                
                // ACTION_UP for long press
                val upEvent = MotionEvent.obtain(
                    SystemClock.uptimeMillis(),
                    SystemClock.uptimeMillis(),
                    MotionEvent.ACTION_UP,
                    x.toFloat(),
                    y.toFloat(),
                    0
                )
                
                val upResult = im.injectInputEvent(upEvent, INJECT_MODE_WAIT_FOR_FINISH)
                upEvent.recycle()
                
                upResult
            } catch (e: Exception) {
                Log.w(TAG, "IInputManager long press failed: ${e.message}")
                null
            }
        }
    }
    
    /**
     * Execute swipe via IInputManager.
     */
    suspend fun executeSwipe(
        x1: Int, y1: Int,
        x2: Int, y2: Int,
        durationMs: Int
    ): Boolean? {
        return withContext(Dispatchers.IO) {
            try {
                val im = inputManager ?: return@withContext null
                
                val startTime = SystemClock.uptimeMillis()
                val steps = 10
                val delayBetweenSteps = durationMs / steps
                
                for (step in 0..steps) {
                    val progress = step.toFloat() / steps
                    val currentX = x1 + (x2 - x1) * progress
                    val currentY = y1 + (y2 - y1) * progress
                    val eventTime = startTime + (durationMs * progress).toLong()
                    
                    val action = if (step == 0) {
                        MotionEvent.ACTION_DOWN
                    } else if (step == steps) {
                        MotionEvent.ACTION_UP
                    } else {
                        MotionEvent.ACTION_MOVE
                    }
                    
                    val event = MotionEvent.obtain(
                        eventTime,
                        eventTime,
                        action,
                        currentX,
                        currentY,
                        0
                    )
                    
                    val result = im.injectInputEvent(event, INJECT_MODE_WAIT_FOR_FINISH)
                    event.recycle()
                    
                    if (step < steps) {
                        SystemClock.sleep(delayBetweenSteps.toLong())
                    }
                }
                
                true
            } catch (e: Exception) {
                Log.w(TAG, "IInputManager swipe failed: ${e.message}")
                null
            }
        }
    }
}
