package com.chotu.macro.service

import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.EditorInfo
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Filters accessibility events to detect and protect sensitive data entry.
 * Prevents recording of passwords, credit card numbers, and other sensitive information.
 */
@Singleton
class SensitiveDataFilter @Inject constructor() {

    companion object {
        // Input type masks for sensitive fields
        private const val INPUT_TYPE_MASK = android.text.InputType.TYPE_MASK_CLASS
        private const val INPUT_TYPE_TEXT = android.text.InputType.TYPE_CLASS_TEXT
        private const val INPUT_TYPE_NUMBER = android.text.InputType.TYPE_CLASS_NUMBER
        
        // Password-related input types
        private const val PASSWORD_MASK = android.text.InputType.TYPE_MASK_VARIATION
        private const val PASSWORD_VARIATION = android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        private const val PASSWORD_VISIBLE_VARIATION = android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        private const val PASSWORD_NUMERIC_VARIATION = android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
        
        // Sensitive content descriptions (case-insensitive matching)
        private val SENSITIVE_CONTENT_DESCRIPTIONS = setOf(
            "password",
            "pin",
            "cvv",
            "security code",
            "ssn",
            "social security",
            "credit card",
            "card number"
        )
        
        // Sensitive view IDs (common patterns)
        private val SENSITIVE_VIEW_ID_PATTERNS = setOf(
            "password",
            "pin",
            "passwd",
            "pwd",
            "secret",
            "cvv",
            "ssn",
            "credit_card",
            "card_number"
        )
    }

    /**
     * Checks if a node is a sensitive field that should not be recorded.
     * @param node The accessibility node to check
     * @return true if the field is sensitive and should be filtered
     */
    fun isSensitiveField(node: AccessibilityNodeInfo): Boolean {
        return isPasswordField(node) ||
               isCreditCardField(node) ||
               hasSensitiveContentDescription(node) ||
               hasSensitiveViewId(node)
    }

    /**
     * Checks if a node is a password field.
     */
    fun isPasswordField(node: AccessibilityNodeInfo): Boolean {
        // Check input type for password variation
        val inputType = node.inputType
        val variation = inputType and INPUT_TYPE_MASK.inv()
        
        if (variation == PASSWORD_VARIATION ||
            variation == PASSWORD_VISIBLE_VARIATION ||
            variation == PASSWORD_NUMERIC_VARIATION) {
            return true
        }
        
        // Check password-related hints
        val hint = node.hintText?.toString()?.lowercase() ?: ""
        if (hint.contains("password") || hint.contains("pin")) {
            return true
        }
        
        // Check isSensitive flag
        return node.isPassword
    }

    /**
     * Checks if a node is a credit card or payment-related field.
     */
    fun isCreditCardField(node: AccessibilityNodeInfo): Boolean {
        val hint = node.hintText?.toString()?.lowercase() ?: ""
        val desc = node.contentDescription?.toString()?.lowercase() ?: ""
        
        return hint.contains("card") ||
               hint.contains("credit") ||
               hint.contains("cvv") ||
               desc.contains("card") ||
               desc.contains("credit")
    }

    /**
     * Checks if a node has a sensitive content description.
     */
    fun hasSensitiveContentDescription(node: AccessibilityNodeInfo): Boolean {
        val desc = node.contentDescription?.toString()?.lowercase() ?: return false
        return SENSITIVE_CONTENT_DESCRIPTIONS.any { desc.contains(it) }
    }

    /**
     * Checks if a node has a sensitive view ID pattern.
     */
    fun hasSensitiveViewId(node: AccessibilityNodeInfo): Boolean {
        val viewId = node.viewIdResourceName?.lowercase() ?: return false
        return SENSITIVE_VIEW_ID_PATTERNS.any { viewId.contains(it) }
    }

    /**
     * Checks if a node is editable (text input field).
     */
    fun isEditableField(node: AccessibilityNodeInfo): Boolean {
        return node.isEditable ||
               node.isFocusable &&
               (node.inputType and INPUT_TYPE_MASK) in setOf(
                   INPUT_TYPE_TEXT,
                   INPUT_TYPE_NUMBER
               )
    }

    /**
     * Validates text input against security policies.
     * @param node The target node
     * @param text The text to validate
     * @return ValidationResult indicating if the input is allowed
     */
    fun validateInput(node: AccessibilityNodeInfo, text: String): ValidationResult {
        // Check if target is sensitive
        if (isSensitiveField(node)) {
            return ValidationResult.Blocked(
                errorMessage = "Cannot input to sensitive field"
            )
        }
        
        // Check for potentially dangerous content
        if (containsDangerousPatterns(text)) {
            return ValidationResult.Warning(
                message = "Text contains unusual patterns"
            )
        }
        
        return ValidationResult.Allowed
    }

    /**
     * Checks text for potentially dangerous patterns.
     */
    private fun containsDangerousPatterns(text: String): Boolean {
        // Check for very long strings (potential data dump)
        if (text.length > 10000) return true
        
        // Check for suspicious patterns
        val suspiciousPatterns = listOf(
            Regex("^[\\d\\s-]{13,19}$"), // Credit card pattern
            Regex("^\\d{4}[\\s-]?\\d{4}[\\s-]?\\d{4}[\\s-]?\\d{4}$") // Formatted CC
        )
        
        return suspiciousPatterns.any { it.matches(text) }
    }

    /**
     * Result of input validation.
     */
    sealed class ValidationResult {
        data object Allowed : ValidationResult()
        data class Warning(val message: String) : ValidationResult()
        data class Blocked(val errorMessage: String) : ValidationResult()
    }
}
