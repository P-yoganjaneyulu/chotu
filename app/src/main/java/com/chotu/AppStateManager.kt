package com.chotu

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import com.chotu.service.ShellService
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import rikka.shizuku.Shizuku

/**
 * Manages Shizuku-related state and bindings.
 * Replaces static companion object state in App.kt with proper Hilt-managed singleton.
 */
@Singleton
class AppStateManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    companion object {
        const val SHIZUKU_REQUEST_CODE = 0xCA07A
    }

    @Volatile
    var shizukuPermissionGranted: Boolean = false
        private set

    @Volatile
    var shellServiceBinder: IBinder? = null
        private set

    @Volatile
    var isShizukuRunning: Boolean = false
        private set

    // Handler for scheduling rebind on disconnect
    private val rebindHandler = Handler(Looper.getMainLooper())
    private val rebindRunnable = Runnable {
        if (shizukuPermissionGranted) {
            bindShellService()
        }
    }

    // Store Shizuku listeners for cleanup
    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        isShizukuRunning = Shizuku.pingBinder()
        if (isShizukuRunning) {
            checkAndRequestPermission()
        }
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        isShizukuRunning = false
        shellServiceBinder = null
        shizukuPermissionGranted = false
        rebindHandler.removeCallbacks(rebindRunnable)
    }

    private val permissionResultListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == SHIZUKU_REQUEST_CODE) {
            shizukuPermissionGranted = grantResult == PackageManager.PERMISSION_GRANTED
            if (shizukuPermissionGranted) {
                bindShellService()
            }
        }
    }

    // Store ServiceConnection as class member
    private var shellServiceConnection: ServiceConnection? = null

    // Coroutine scope for background operations
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Initialize Shizuku listeners and check initial state.
     * Call this from Application.onCreate().
     */
    fun initialize() {
        try {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
            Shizuku.addRequestPermissionResultListener(permissionResultListener)

            isShizukuRunning = Shizuku.pingBinder()
            if (isShizukuRunning) {
                checkAndRequestPermission()
            }
        } catch (e: Exception) {
            // Shizuku not available - ignore
        }
    }

    /**
     * Update Shizuku running state.
     */
    fun updateShizukuState(running: Boolean) {
        isShizukuRunning = running
        if (!running) {
            shellServiceBinder = null
            shizukuPermissionGranted = false
        }
    }

    /**
     * Set permission granted state directly.
     */
    fun setPermissionGranted(granted: Boolean) {
        shizukuPermissionGranted = granted
    }

    /**
     * Set shell service binder.
     */
    fun setShellServiceBinder(binder: IBinder?) {
        shellServiceBinder = binder
    }

    /**
     * Check if Shizuku is installed on the device.
     */
    fun isShizukuInstalled(): Boolean {
        return try {
            context.packageManager.getPackageInfo("moe.shizuku.privileged.api", 0)
            true
        } catch (e: PackageManager.NameNotFoundException) {
            false
        }
    }

    /**
     * Check if Shizuku permission is already granted.
     */
    fun checkShizukuPermission(): Boolean {
        return try {
            Shizuku.pingBinder() &&
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Request Shizuku permission if needed.
     */
    fun requestShizukuPermission() {
        try {
            if (Shizuku.pingBinder()) {
                when (Shizuku.checkSelfPermission()) {
                    PackageManager.PERMISSION_DENIED -> {
                        Shizuku.requestPermission(SHIZUKU_REQUEST_CODE)
                    }
                    PackageManager.PERMISSION_GRANTED -> {
                        shizukuPermissionGranted = true
                    }
                }
            }
        } catch (e: Exception) {
            // Permission request failed - will be retried
        }
    }

    private fun checkAndRequestPermission() {
        if (!Shizuku.pingBinder()) return

        when (Shizuku.checkSelfPermission()) {
            PackageManager.PERMISSION_GRANTED -> {
                shizukuPermissionGranted = true
                bindShellService()
            }
            PackageManager.PERMISSION_DENIED -> {
                try {
                    Shizuku.requestPermission(SHIZUKU_REQUEST_CODE)
                } catch (e: Exception) {
                    // Ignore - will be requested later
                }
            }
        }
    }

    private fun bindShellService() {
        try {
            val args = Shizuku.UserServiceArgs(
                ComponentName(context, ShellService::class.java)
            )

            shellServiceConnection = object : ServiceConnection {
                override fun onServiceConnected(componentName: ComponentName, binder: IBinder) {
                    shellServiceBinder = binder
                }

                override fun onServiceDisconnected(componentName: ComponentName) {
                    shellServiceBinder = null
                    scheduleRebind()
                }
            }

            Shizuku.bindUserService(args, shellServiceConnection!!)
        } catch (e: Exception) {
            // Failed to bind - will retry
        }
    }

    private fun scheduleRebind() {
        rebindHandler.removeCallbacks(rebindRunnable)
        rebindHandler.postDelayed(rebindRunnable, 1000)
    }

    /**
     * Unbind user service and cleanup.
     * Call this from Application.onTerminate().
     */
    fun cleanup() {
        rebindHandler.removeCallbacks(rebindRunnable)

        try {
            shellServiceConnection?.let { connection ->
                try {
                    Shizuku.unbindUserService(
                        Shizuku.UserServiceArgs(ComponentName(context, ShellService::class.java)),
                        connection,
                        false
                    )
                } catch (e: Exception) {
                    // Ignore - service may not be bound
                }
            }
            shellServiceConnection = null
            shellServiceBinder = null
        } catch (e: Exception) {
            // Ignore
        }

        try {
            Shizuku.removeBinderReceivedListener(binderReceivedListener)
            Shizuku.removeBinderDeadListener(binderDeadListener)
            Shizuku.removeRequestPermissionResultListener(permissionResultListener)
        } catch (e: Exception) {
            // Ignore - may fail if Shizuku is not available
        }
    }
}
