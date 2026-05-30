package com.chotu.safety

import android.view.accessibility.AccessibilityNodeInfo
import com.chotu.core.state.ScreenContext
import javax.inject.Inject
import javax.inject.Singleton

enum class ScreenSafety { SAFE, SENSITIVE, DANGEROUS }

@Singleton
class ScreenGuard @Inject constructor() {

    /**
     * Check if the screen context is safe to operate on.
     * 
     * NOTE: The focusedNode parameter is NOT recycled by this method.
     * The caller is responsible for recycling the node after use.
     * This prevents double-recycle bugs when callers also need the node.
     * 
     * @param screenContext The current screen context
     * @param focusedNode The currently focused node (not recycled here)
     * @return ScreenSafety indicating whether it's safe to proceed
     */
    fun check(screenContext: ScreenContext, focusedNode: AccessibilityNodeInfo? = null): ScreenSafety {
        if (screenContext.isSensitive) return ScreenSafety.DANGEROUS
        
        // Check sensitive content without recycling the node
        // Caller is responsible for recycling focusedNode
        val isSensitive = isSensitiveByContent(focusedNode)
        if (isSensitive) return ScreenSafety.DANGEROUS
        return ScreenSafety.SAFE
    }

    /**
     * Check if the given node contains sensitive content patterns.
     * Does NOT recycle the node - caller must do that.
     * 
     * @param node The node to check (may be null)
     * @return true if sensitive patterns are found
     */
    private fun isSensitiveByContent(node: AccessibilityNodeInfo?): Boolean {
        node ?: return false
        val text = node.text?.toString()?.lowercase() ?: ""
        val hint = node.hintText?.toString()?.lowercase() ?: ""
        val desc = node.contentDescription?.toString()?.lowercase() ?: ""
        val combined = "$text $hint $desc"

        return SENSITIVE_PATTERNS.any { pattern -> combined.contains(pattern) }
    }

    companion object {
        private val SENSITIVE_PATTERNS = setOf(
            "cvv", "card number", "expiry", "upi pin", "mpin",
            "atm pin", "net banking", "account number", "ifsc",
            "swift", "routing number", "sort code",
            "पिन", "खाता", "कार्ड"
        )
    }
}
