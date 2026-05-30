package com.chotu.platform.execution

/**
 * Represents the identity of the current foreground activity.
 * Obtained via Shizuku Binder IPC from IActivityTaskManager.
 *
 * This is more reliable than parsing window titles or using AccessibilityService
 * for activity identification, as it comes directly from the system.
 *
 * @property activityClass Fully qualified activity class name
 *                         (e.g., "com.swiggy.android.checkout.ConfirmOrderActivity")
 * @property packageName Package name of the app (e.g., "com.swiggy")
 * @property displayId Display where the activity is running
 * @property taskId Task ID containing this activity
 * @property timestamp When this identity was captured
 */
data class ActivityIdentity(
    val activityClass: String,
    val packageName: String,
    val displayId: Int = 0,
    val taskId: Int = -1,
    val timestamp: Long = System.currentTimeMillis()
) {
    /**
     * Returns the short activity name without package.
     */
    val shortActivityName: String
        get() = activityClass.substringAfterLast('.')

    /**
     * Returns the simple class name for logging/display.
     */
    val simpleName: String
        get() = activityClass.substringAfterLast('.')

    /**
     * Returns whether this is a system app.
     */
    val isSystemApp: Boolean
        get() = packageName.startsWith("com.android.") ||
                packageName.startsWith("com.google.android.")

    /**
     * Checks if this activity matches a given class name (supports partial match).
     */
    fun matchesActivity(match: String): Boolean =
        activityClass.contains(match, ignoreCase = true) ||
        shortActivityName.contains(match, ignoreCase = true)

    /**
     * Checks if this activity is from a given package.
     */
    fun isFromPackage(pkg: String): Boolean =
        packageName == pkg || packageName.startsWith("$pkg.")

    /**
     * Returns a cache key for this identity.
     */
    fun cacheKey(): String = "$packageName:$activityClass:$displayId"

    /**
     * Returns whether this identity is stale (> 5 seconds old).
     */
    fun isStale(maxAgeMs: Long = 5000): Boolean =
        System.currentTimeMillis() - timestamp > maxAgeMs

    companion object {
        /**
         * Creates an empty/unknown identity.
         */
        fun unknown(): ActivityIdentity = ActivityIdentity(
            activityClass = "",
            packageName = ""
        )

        /**
         * Creates from package name only (when activity class unavailable).
         */
        fun fromPackage(packageName: String): ActivityIdentity = ActivityIdentity(
            activityClass = "",
            packageName = packageName
        )
    }
}
