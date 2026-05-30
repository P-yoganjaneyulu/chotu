package com.chotu.core.permission

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.activity.result.ActivityResultLauncher
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * Handler for runtime permissions with lifecycle awareness.
 * Implements Android's runtime permission model including:
 * - READ_PHONE_STATE for signal monitoring
 * - SCHEDULE_EXACT_ALARM for Android 12+ alarm permissions
 * 
 * Usage:
 * ```kotlin
 * class MyActivity : AppCompatActivity() {
 *     private lateinit var permissionHandler: RuntimePermissionHandler
 *     
 *     private val permissionLauncher = registerForActivityResult(
 *         ActivityResultContracts.RequestMultiplePermissions()
 *     ) { results ->
 *         // Handle permission results
 *     }
 *     
 *     override fun onCreate(savedInstanceState: Bundle?) {
 *         super.onCreate(savedInstanceState)
 *         permissionHandler = RuntimePermissionHandler(this, permissionLauncher)
 *     }
 * }
 * ```
 */
@Singleton
class RuntimePermissionHandler(
    @ApplicationContext private val context: Context,
    private val activityLauncher: ActivityResultLauncher<Array<String>>
) : DefaultLifecycleObserver {

    private val pendingCallbacks = mutableListOf<(Map<String, Boolean>) -> Unit>()
    private var permissionResultCallback: ((Map<String, Boolean>) -> Unit)? = null

    /**
     * Ensures the specified permission is granted.
     * Returns immediately if already granted, otherwise requests it.
     */
    suspend fun ensurePermission(permission: String): Boolean {
        return when {
            isPermissionGranted(permission) -> true
            shouldShowRationale(permission) -> {
                // Brief delay for UI to update
                delay(100)
                requestPermission(permission)
            }
            else -> requestPermission(permission)
        }
    }

    /**
     * Checks if a permission is currently granted.
     */
    fun isPermissionGranted(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(context, permission) == 
                PackageManager.PERMISSION_GRANTED
    }

    /**
     * Checks if we should show rationale for the permission.
     * This is true when user previously denied the permission.
     */
    private fun shouldShowRationale(permission: String): Boolean {
        return ActivityCompat.shouldShowRequestPermissionRationale(
            context as Activity, permission
        )
    }

    /**
     * Requests a single permission and waits for the result.
     */
    private suspend fun requestPermission(permission: String): Boolean {
        return suspendCancellableCoroutine { continuation ->
            permissionResultCallback = { results ->
                val granted = results[permission] ?: false
                permissionResultCallback = null
                if (continuation.isActive) {
                    continuation.resume(granted)
                }
            }
            
            activityLauncher.launch(arrayOf(permission))
        }
    }

    /**
     * Requests multiple permissions and waits for all results.
     */
    suspend fun requestPermissions(vararg permissions: String): Map<String, Boolean> {
        return suspendCancellableCoroutine { continuation ->
            permissionResultCallback = { results ->
                val filteredResults = results.filterKeys { it in permissions }
                permissionResultCallback = null
                if (continuation.isActive) {
                    continuation.resume(filteredResults)
                }
            }
            
            @Suppress("UNCHECKED_CAST")
            activityLauncher.launch(permissions as Array<String>)
        }
    }

    /**
     * Handles permission results from ActivityResultLauncher.
     * Call this from your Activity's onRequestPermissionsResult.
     */
    fun onPermissionsResult(results: Map<String, Boolean>) {
        pendingCallbacks.forEach { it(results) }
        permissionResultCallback?.invoke(results)
    }

    /**
     * Checks if the app can schedule exact alarms.
     * Required on Android 12+ (API 31+).
     * 
     * On Android 12+, apps must request SCHEDULE_EXACT_ALARM permission
     * AND be allowed by the user in system settings.
     * 
     * @return true if exact alarms can be scheduled, false otherwise
     */
    fun canScheduleExactAlarms(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            alarmManager.canScheduleExactAlarms()
        } else {
            // Before Android 12, no special permission needed
            true
        }
    }

    /**
     * Opens the system settings page for exact alarm permissions.
     * Should be called when canScheduleExactAlarms() returns false.
     */
    fun openExactAlarmSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val intent = android.content.Intent(
                android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM
            ).apply {
                data = android.net.Uri.parse("package:${context.packageName}")
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    /**
     * Opens app settings page for the user to manually grant permissions.
     */
    fun openAppSettings() {
        val intent = android.content.Intent(
            android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS
        ).apply {
            data = android.net.Uri.parse("package:${context.packageName}")
            addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    // Lifecycle observer methods for cleanup
    override fun onDestroy(owner: LifecycleOwner) {
        pendingCallbacks.clear()
        permissionResultCallback = null
    }

    /**
     * Checks if permission was revoked while app was in background.
     * Called in onResume to detect permission changes.
     */
    override fun onResume(owner: LifecycleOwner) {
        // Check if any required permission was revoked
        checkPermissions()
    }

    /**
     * Verifies all required permissions are still granted.
     * Updates internal state if any permission was revoked.
     */
    private fun checkPermissions() {
        // Check READ_PHONE_STATE - critical for signal monitoring
        val phoneStateGranted = isPermissionGranted(Manifest.permission.READ_PHONE_STATE)
        
        // Check READ_PHONE_NUMBERS - some devices require this for signal info
        val phoneNumbersGranted = isPermissionGranted(Manifest.permission.READ_PHONE_NUMBERS)
        
        // Log permission status for debugging
        if (!phoneStateGranted || !phoneNumbersGranted) {
            Log.w(TAG, "Permission check: READ_PHONE_STATE=$phoneStateGranted, READ_PHONE_NUMBERS=$phoneNumbersGranted")
        }
    }

    companion object {
        private const val TAG = "RuntimePermissionHandler"
        
        /** Permission for reading phone state - required for SignalSensor */
        const val PERMISSION_READ_PHONE_STATE = Manifest.permission.READ_PHONE_STATE
        
        /** Permission for READ_PHONE_NUMBERS - required on some devices for signal info */
        const val PERMISSION_READ_PHONE_NUMBERS = Manifest.permission.READ_PHONE_NUMBERS
        
        /** Permission for schedule exact alarms - required on Android 12+ */
        const val PERMISSION_SCHEDULE_EXACT_ALARM = Manifest.permission.SCHEDULE_EXACT_ALARM
    }
}
