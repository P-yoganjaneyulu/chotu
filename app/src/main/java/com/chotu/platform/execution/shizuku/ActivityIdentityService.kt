package com.chotu.platform.execution.shizuku

import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.IBinder
import android.os.RemoteException
import android.util.Log
import com.chotu.platform.execution.ActivityIdentity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Service for obtaining activity identity via Shizuku Binder IPC.
 * Uses IActivityTaskManager to get exact activity class names without
 * requiring screenshots or accessibility service.
 *
 * This is the Layer 1 of the execution pipeline:
 * - Fast (< 50ms)
 * - Reliable (from system service)
 * - Cache-friendly
 *
 * @see ShizukuSystemService
 */
class ActivityIdentityService {
    
    companion object {
        private const val TAG = "ActivityIdentityService"
        private const val CACHE_DURATION_MS = 2000L // Short cache for activity changes
        // Note: Hidden API access is handled via Shizuku's SystemServiceHelper
        // No hardcoded tokens required - Shizuku manages permissions internally
    }
    
    private val cacheMutex = Mutex()
    private var cachedIdentity: ActivityIdentity? = null
    private var cacheTimestamp: Long = 0
    
    /**
     * Gets the binder for ActivityTaskManager service.
     */
    private fun getActivityTaskBinder(): IBinder? {
        return ShizukuSystemService.getSystemServiceBinder(ShizukuSystemService.ACTIVITY_TASK_SERVICE)
    }
    
    /**
     * Gets the current foreground activity identity.
     * Results are cached briefly to avoid excessive IPC calls.
     *
     * @param forceRefresh If true, bypasses cache
     * @return ActivityIdentity or null if unavailable
     */
    suspend fun getCurrentActivity(forceRefresh: Boolean = false): ActivityIdentity? {
        // Check cache first
        if (!forceRefresh) {
            val cached = getCachedIdentity()
            if (cached != null && !cached.isStale(CACHE_DURATION_MS)) {
                return cached
            }
        }
        
        return withContext(Dispatchers.IO) {
            try {
                val identity = fetchActivityIdentity()
                identity?.let { cacheIdentity(it) }
                identity
            } catch (e: Exception) {
                Log.e(TAG, "Failed to get activity identity: ${e.message}", e)
                null
            }
        }
    }
    
    /**
     * Fetches the current activity identity from IActivityTaskManager.
     * This requires Shizuku permission and access to hidden APIs.
     */
    private suspend fun fetchActivityIdentity(): ActivityIdentity? {
        if (!ShizukuSystemService.hasPermission()) {
            Log.w(TAG, "Shizuku permission not available")
            return null
        }
        
        val binder = getActivityTaskBinder() ?: run {
            Log.w(TAG, "Failed to get ActivityTaskManager binder")
            return null
        }
        
        return try {
            // Try to use IActivityTaskManager.Stub.asInterface
            // Note: This AIDL interface is hidden, so we need to access it carefully
            val activityTaskManagerInterface = getActivityTaskManagerInterface(binder)
            
            if (activityTaskManagerInterface != null) {
                extractActivityFromInterface(activityTaskManagerInterface)
            } else {
                // Fallback: Try using dumpsys via shell
                getActivityFromDumpsys()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error fetching activity identity: ${e.message}", e)
            // Fallback to dumpsys
            getActivityFromDumpsys()
        }
    }
    
    /**
     * Gets the activity task manager interface from the binder.
     * Uses HiddenApiBypass if available for accessing hidden AIDL.
     */
    private fun getActivityTaskManagerInterface(binder: IBinder): Any? {
        return try {
            // Try to use reflection to get the interface
            // The actual implementation depends on available hidden API access
            val clazz = Class.forName("android.app.IActivityTaskManager\$Stub")
            val asInterfaceMethod = clazz.getMethod("asInterface", IBinder::class.java)
            asInterfaceMethod.invoke(null, binder)
        } catch (e: ClassNotFoundException) {
            Log.w(TAG, "IActivityTaskManager.Stub not available: ${e.message}")
            null
        } catch (e: Exception) {
            Log.e(TAG, "Failed to get interface: ${e.message}", e)
            null
        }
    }
    
    /**
     * Extracts activity info from the IActivityTaskManager interface.
     */
    private fun extractActivityFromInterface(interface_: Any): ActivityIdentity? {
        return try {
            // Try to call getFocusedRootTaskInfo() or similar method
            val method = interface_.javaClass.getMethod("getFocusedRootTaskInfo")
            val result = method.invoke(interface_) 
            
            if (result != null) {
                parseTaskInfo(result)
            } else {
                // Try alternative method
                extractFromTaskInfoAlternative(interface_)
            }
        } catch (e: NoSuchMethodException) {
            Log.w(TAG, "getFocusedRootTaskInfo not available: ${e.message}")
            null
        } catch (e: Exception) {
            Log.e(TAG, "Error extracting activity: ${e.message}", e)
            null
        }
    }
    
    /**
     * Alternative method to extract activity info using different APIs.
     */
    private fun extractFromTaskInfoAlternative(interface_: Any): ActivityIdentity? {
        return try {
            // Try getTasks or other available methods
            val getTasksMethod = interface_.javaClass.getMethod("getTasks", Int::class.javaPrimitiveType)
            @Suppress("UNCHECKED_CAST")
            val tasks = getTasksMethod.invoke(interface_, 1) as? List<*>
            
            tasks?.firstOrNull()?.let { task ->
                val topActivity = task.javaClass.getMethod("topActivity").invoke(task) as? ComponentName
                topActivity?.let { component ->
                    ActivityIdentity(
                        activityClass = component.className,
                        packageName = component.packageName ?: "",
                        timestamp = System.currentTimeMillis()
                    )
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Alternative extraction failed: ${e.message}")
            null
        }
    }
    
    /**
     * Parses activity info from TaskInfo object.
     */
    private fun parseTaskInfo(taskInfo: Any): ActivityIdentity? {
        return try {
            val taskInfoClass = taskInfo.javaClass
            
            // Try to get topActivity
            val topActivityField = taskInfoClass.getDeclaredField("topActivity")
            topActivityField.isAccessible = true
            val topActivity = topActivityField.get(taskInfo) as? ComponentName
            
            // Try to get realActivity (the actual activity, not thumbnail)
            val realActivityField = taskInfoClass.getDeclaredField("realActivity")
            realActivityField.isAccessible = true
            val realActivity = realActivityField.get(taskInfo) as? ComponentName
            
            // Use realActivity if available, otherwise topActivity
            val component = realActivity ?: topActivity
            
            component?.let {
                val displayIdField = try {
                    taskInfoClass.getDeclaredField("displayId")
                } catch (e: Exception) { null }
                
                val taskIdField = try {
                    taskInfoClass.getDeclaredField("taskId")
                } catch (e: Exception) { null }
                
                ActivityIdentity(
                    activityClass = it.className ?: "",
                    packageName = it.packageName ?: "",
                    displayId = displayIdField?.let { f ->
                        f.isAccessible = true
                        f.getInt(taskInfo)
                    } ?: 0,
                    taskId = taskIdField?.let { f ->
                        f.isAccessible = true
                        f.getInt(taskInfo)
                    } ?: -1,
                    timestamp = System.currentTimeMillis()
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error parsing TaskInfo: ${e.message}", e)
            null
        }
    }
    
    /**
     * Fallback: Gets activity info using dumpsys command via Shizuku.
     */
    private suspend fun getActivityFromDumpsys(): ActivityIdentity? {
        return try {
            val executor = ShizukuShellExecutor()
            val result = executor.execute("dumpsys activity activities | grep mResumedActivity")
            
            when (result) {
                is ShellResult.Success -> {
                    parseDumpsysOutput(result.output)
                }
                else -> null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Dumpsys fallback failed: ${e.message}")
            null
        }
    }
    
    /**
     * Parses activity name from dumpsys output.
     * Example output: mResumedActivity: Task{abc123 id=1} u0 com.swiggy/.checkout.ConfirmOrderActivity
     */
    private fun parseDumpsysOutput(output: String): ActivityIdentity? {
        val pattern = Regex("(?:mResumedActivity.*?)([\\w.]+/[\\w.]+)")
        val match = pattern.find(output)
        
        return match?.groupValues?.getOrNull(1)?.let { activityString ->
            val parts = activityString.split("/")
            if (parts.size == 2) {
                val packageName = parts[0].trim()
                val activityClass = if (parts[1].startsWith(".")) {
                    "$packageName${parts[1]}"
                } else {
                    parts[1].trim()
                }
                
                ActivityIdentity(
                    activityClass = activityClass,
                    packageName = packageName,
                    timestamp = System.currentTimeMillis()
                )
            } else {
                null
            }
        }
    }
    
    private fun getCachedIdentity(): ActivityIdentity? = cachedIdentity
    
    private suspend fun cacheIdentity(identity: ActivityIdentity) {
        cacheMutex.withLock {
            cachedIdentity = identity
            cacheTimestamp = System.currentTimeMillis()
        }
    }
    
    /**
     * Invalidates the cached identity.
     */
    fun invalidateCache() {
        cachedIdentity = null
        cacheTimestamp = 0
    }
}
