package com.chotu.platform

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class ChotuAccessibilityService : AccessibilityService() {

    @Inject lateinit var screenSensor: com.chotu.sensors.ScreenSensor
    @Inject lateinit var accessibilityController: AccessibilityController

    override fun onServiceConnected() {
        // Verify the accessibility service permission is properly granted
        val accessibilityEnabled = android.provider.Settings.Secure.getInt(
            contentResolver,
            android.provider.Settings.Secure.ACCESSIBILITY_ENABLED,
            0
        )
        
        if (accessibilityEnabled != 1) {
            Log.w(TAG, "Accessibility service enabled flag not set properly")
        }
        
        // Verify our service is in the enabled services list
        val enabledServices = android.provider.Settings.Secure.getString(
            contentResolver,
            android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        )
        
        if (enabledServices == null || !enabledServices.contains(packageName)) {
            Log.w(TAG, "Service not found in enabled accessibility services list")
        }
        
        // Verify bind permission
        try {
            val binding = packageManager.getApplicationInfo(packageName, 0)
            if (binding == null) {
                Log.w(TAG, "Could not verify package binding")
            }
        } catch (e: PackageManager.NameNotFoundException) {
            Log.e(TAG, "Package not found: ${e.message}")
        }
        
        accessibilityController.attach(this)
        serviceInfo = AccessibilityServiceInfo().apply {
            // Least-privilege event subscriptions for assistant functionality
            eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                        AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or
                        AccessibilityEvent.TYPE_VIEW_CLICKED or
                        AccessibilityEvent.TYPE_VIEW_FOCUSED or
                        AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            flags = AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
                    AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            notificationTimeout = 100
        }
        Log.d(TAG, "AccessibilityService connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        screenSensor.onAccessibilityEvent(event)
    }

    override fun onInterrupt() {
        Log.w(TAG, "Accessibility service interrupted")
    }

    override fun onDestroy() {
        accessibilityController.detach()
        super.onDestroy()
        Log.d(TAG, "AccessibilityService destroyed")
    }

    companion object {
        private const val TAG = "ChotuAccessibility"
    }
}
