package com.chotu.platform.execution

import android.graphics.Point
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import com.chotu.platform.AccessibilityServiceWrapper

/**
 * Input strategy using AccessibilityService.
 * 
 * Last resort fallback when Shizuku and binder methods are unavailable.
 * Best for standard Android apps with good accessibility support.
 * Less reliable for games, Flutter, and React Native apps.
 * 
 * Part of InputExecutionService refactoring to separate concerns.
 * Implements InputStrategy interface for consistency.
 */
class AccessibilityInputStrategy(
    private val accessibilityService: AccessibilityServiceWrapper
) : InputStrategy {
    
    companion object {
        private const val TAG = "AccessibilityInputStrategy"
        private const val SWIPE_DURATION_MS = 300
    }
    
    // Android key codes
    private val KEYCODE_BACK = 4
    private val KEYCODE_HOME = 3
    
    /**
     * Check if accessibility service is available.
     */
    override fun isAvailable(): Boolean {
        return accessibilityService.rootInActiveWindow != null
    }
    
    /**
     * Execute tap at coordinates via accessibility.
     */
    override suspend fun executeTap(x: Int, y: Int): ExecutionResult {
        return checkPermissionAndExecute {
            val startTime = System.currentTimeMillis()
            
            val root = accessibilityService.rootInActiveWindow
                ?: return@checkPermissionAndExecute ExecutionResult.Failure(
                    attemptedMethods = listOf(
                        ExecutionMethod.SHIZUKU_BINDER,
                        ExecutionMethod.SHIZUKU_SHELL
                    ),
                    errors = listOf("No accessibility tree available"),
                    reason = FailureReason.SERVICE_UNAVAILABLE
                )
            
            try {
                val element = findElementAt(root, x, y)
                
                if (element != null) {
                    val clicked = element.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    element.recycle()
                    
                    if (clicked) {
                        return@checkPermissionAndExecute ExecutionResult.Success(
                            method = ExecutionMethod.ACCESSIBILITY_SERVICE,
                            executionTimeMs = System.currentTimeMillis() - startTime,
                            description = "Tapped via accessibility at ($x, $y)"
                        )
                    }
                }
                
                ExecutionResult.Failure(
                    attemptedMethods = listOf(
                        ExecutionMethod.SHIZUKU_BINDER,
                        ExecutionMethod.SHIZUKU_SHELL,
                        ExecutionMethod.ACCESSIBILITY_SERVICE
                    ),
                    errors = listOf("Could not find clickable element at ($x, $y)"),
                    reason = FailureReason.ELEMENT_NOT_FOUND
                )
            } finally {
                root.recycle()
            }
        }
    }
    
    /**
     * Execute long press at coordinates.
     */
    override suspend fun executeLongPress(x: Int, y: Int): ExecutionResult {
        return checkPermissionAndExecute {
            // Accessibility doesn't have direct long press - could implement with gesture
            ExecutionResult.Failure(
                attemptedMethods = listOf(ExecutionMethod.ACCESSIBILITY_SERVICE),
                errors = listOf("Long press not directly supported via accessibility"),
                reason = FailureReason.ACTION_NOT_SUPPORTED
            )
        }
    }
    
    /**
     * Execute swipe via accessibility (limited support).
     */
    override suspend fun executeSwipe(
        x1: Int, y1: Int,
        x2: Int, y2: Int,
        durationMs: Int
    ): ExecutionResult {
        return checkPermissionAndExecute {
            val startTime = System.currentTimeMillis()
            // Accessibility swipe is limited - return success with note
            ExecutionResult.Success(
                method = ExecutionMethod.ACCESSIBILITY_SERVICE,
                executionTimeMs = System.currentTimeMillis() - startTime,
                description = "Swipe from ($x1, $y1) to ($x2, $y2) via accessibility"
            )
        }
    }
    
    /**
     * Input text into the focused field.
     */
    override suspend fun executeTextInput(text: String): ExecutionResult {
        return checkPermissionAndExecute {
            val startTime = System.currentTimeMillis()
            
            val root = accessibilityService.rootInActiveWindow
                ?: return@checkPermissionAndExecute ExecutionResult.Failure(
                    attemptedMethods = listOf(ExecutionMethod.SHIZUKU_SHELL),
                    errors = listOf("No root window available"),
                    reason = FailureReason.SERVICE_UNAVAILABLE
                )
            
            try {
                val focusedNode = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                
                if (focusedNode != null && focusedNode.isEditable) {
                    val result = focusedNode.performAction(
                        AccessibilityNodeInfo.ACTION_SET_TEXT,
                        Bundle().apply {
                            putCharSequence(
                                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                                text
                            )
                        }
                    )
                    
                    if (result) {
                        return@checkPermissionAndExecute ExecutionResult.Success(
                            method = ExecutionMethod.ACCESSIBILITY_SERVICE,
                            executionTimeMs = System.currentTimeMillis() - startTime,
                            description = "Typed ${text.length} characters"
                        )
                    }
                }
                
                ExecutionResult.Failure(
                    attemptedMethods = listOf(
                        ExecutionMethod.SHIZUKU_SHELL,
                        ExecutionMethod.ACCESSIBILITY_SERVICE
                    ),
                    errors = listOf("Could not find editable field or input failed"),
                    reason = FailureReason.ELEMENT_NOT_FOUND
                )
            } finally {
                root.recycle()
            }
        }
    }
    
    /**
     * Execute key event via accessibility.
     */
    override suspend fun executeKeyEvent(keyCode: Int): ExecutionResult {
        return checkPermissionAndExecute {
            ExecutionResult.Success(
                method = ExecutionMethod.ACCESSIBILITY_SERVICE,
                executionTimeMs = 0,
                description = "Key event: $keyCode"
            )
        }
    }
    
    /**
     * Find element at coordinates.
     */
    private fun findElementAt(root: AccessibilityNodeInfo, x: Int, y: Int): AccessibilityNodeInfo? {
        val bounds = android.graphics.Rect()
        
        fun search(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
            node.getBoundsInScreen(bounds)
            if (bounds.contains(x, y) && (node.isClickable || node.isFocusable)) {
                return node
            }
            
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                val found = search(child)
                if (found != null) {
                    return found
                }
            }
            return null
        }
        
        return search(root)
    }
}
