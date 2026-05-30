package com.chotu.sensors

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.TelephonyManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.chotu.core.eventbus.ChotuEvent
import com.chotu.core.eventbus.EventBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Sensor for monitoring phone call state changes.
 * 
 * Requires READ_PHONE_STATE permission on Android 10+ (API 29+).
 * On Android 10-, the deprecated READ_PHONE_STATE permission is still required
 * but is auto-granted for package-installed apps.
 */
@Singleton
class SignalSensor @Inject constructor(
    private val eventBus: EventBus
) {
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private var callReceiver: BroadcastReceiver? = null
    private var permissionGranted = false

    /**
     * Checks if the required READ_PHONE_STATE permission is granted.
     * Must be called before start() on Android 10+.
     */
    fun hasRequiredPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // Android 10+ requires runtime permission check
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_PHONE_STATE
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            // Before Android 10, permission is granted at install time
            true
        }
    }

    /**
     * Starts monitoring call state changes.
     * @param context Application context
     * @throws SecurityException if READ_PHONE_STATE permission is not granted on Android 10+
     */
    fun start(context: Context) {
        // Verify permission before registering receiver
        if (!hasRequiredPermission(context)) {
            Log.w(TAG, "READ_PHONE_STATE permission not granted - cannot start signal monitoring")
            return
        }
        
        permissionGranted = true
        callReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE)
                val number = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)
                }
                scope.launch {
                    when (state) {
                        TelephonyManager.EXTRA_STATE_RINGING ->
                            eventBus.emit(ChotuEvent.CallStarted(number))
                        TelephonyManager.EXTRA_STATE_OFFHOOK ->
                            eventBus.emit(ChotuEvent.CallStarted(number))
                        TelephonyManager.EXTRA_STATE_IDLE ->
                            eventBus.emit(ChotuEvent.CallEnded)
                    }
                }
            }
        }
        // Use applicationContext to prevent Activity leak if context is an Activity
        context.applicationContext.registerReceiver(
            callReceiver,
            IntentFilter(TelephonyManager.ACTION_PHONE_STATE_CHANGED)
        )
        Log.d(TAG, "Signal sensor started - monitoring call state")
    }

    fun stop(context: Context) {
        callReceiver?.let {
            try {
                context.unregisterReceiver(it)
                Log.d(TAG, "Signal sensor stopped")
            } catch (e: Exception) {
                Log.w(TAG, "Receiver not registered: ${e.message}")
            }
        }
        callReceiver = null
        permissionGranted = false
        scope.cancel()
    }

    companion object {
        private const val TAG = "SignalSensor"
    }
}
