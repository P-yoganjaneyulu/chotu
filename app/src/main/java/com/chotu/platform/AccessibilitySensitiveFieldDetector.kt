package com.chotu.platform

import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Detects and classifies sensitive input fields for security purposes.
 * Prevents accidental input into password, credit card, and other sensitive fields.
 */
@Singleton
class AccessibilitySensitiveFieldDetector @Inject constructor() {
    companion object {
        private const val TAG = "SensitiveFieldDetector"
    }

    /**
     * Checks if a node represents an editable text field.
     * @param node The accessibility node to check.
     * @return true if the field is editable and focusable.
     */
    fun isEditableField(node: AccessibilityNodeInfo): Boolean {
        return node.isEditable && node.isFocusable
    }

    /**
     * Checks if a node represents a password field.
     * @param node The accessibility node to check.
     * @return true if the field is marked as password.
     */
    fun isPasswordField(node: AccessibilityNodeInfo): Boolean {
        return node.isPassword
    }

    /**
     * Checks if a node represents a credit card or card number field.
     * @param node The accessibility node to check.
     * @return true if the field appears to be for credit card input.
     */
    fun isCreditCardField(node: AccessibilityNodeInfo): Boolean {
        val hint = node.hintText?.toString()?.lowercase() ?: ""
        val className = node.className?.toString()?.lowercase() ?: ""
        val contentDesc = node.contentDescription?.toString()?.lowercase() ?: ""

        return hint.contains("card") ||
                hint.contains("credit") ||
                hint.contains("ccv") ||
                hint.contains("cvv") ||
                contentDesc.contains("card") ||
                className.contains("card") ||
                contentDesc.contains("card number")
    }

    /**
     * Checks if a node represents a PIN or security code field.
     * @param node The accessibility node to check.
     * @return true if the field appears to be for PIN input.
     */
    fun isPinField(node: AccessibilityNodeInfo): Boolean {
        val hint = node.hintText?.toString()?.lowercase() ?: ""
        val contentDesc = node.contentDescription?.toString()?.lowercase() ?: ""

        return hint.contains("pin") ||
                hint.contains("security code") ||
                contentDesc.contains("pin") ||
                contentDesc.contains("security code")
    }

    /**
     * Detects all sensitive fields in the given node tree.
     * 
     * **IMPORTANT**: The caller MUST recycle all returned AccessibilityNodeInfo
     * objects when no longer needed to prevent memory leaks.
     * 
     * @param rootNode The root node to search within.
     * @return List of sensitive field information.
     */
    fun detectSensitiveFields(rootNode: AccessibilityNodeInfo): List<SensitiveFieldInfo> {
        val sensitiveFields = mutableListOf<SensitiveFieldInfo>()
        collectSensitiveFields(rootNode, sensitiveFields)
        return sensitiveFields
    }

    /**
     * Recursively collects sensitive fields from the node tree.
     */
    private fun collectSensitiveFields(
        node: AccessibilityNodeInfo,
        results: MutableList<SensitiveFieldInfo>
    ) {
        if (node.isEditable && node.isFocusable) {
            val fieldType = classifyFieldType(node)
            if (fieldType != FieldType.GENERAL) {
                results.add(
                    SensitiveFieldInfo(
                        node = node,
                        fieldType = fieldType,
                        hint = node.hintText?.toString(),
                        contentDescription = node.contentDescription?.toString()
                    )
                )
                return // Don't add to children, already processed
            }
        }

        // Recurse into children
        for (i in 0 until node.childCount) {
            node.getChild(i)?.let { child ->
                try {
                    collectSensitiveFields(child, results)
                } finally {
                    // Don't recycle here as it's stored in results if sensitive
                }
            }
        }
    }

    /**
     * Classifies the type of a field based on its attributes.
     */
    private fun classifyFieldType(node: AccessibilityNodeInfo): FieldType {
        if (isPasswordField(node)) return FieldType.PASSWORD
        if (isCreditCardField(node)) return FieldType.CREDIT_CARD
        if (isPinField(node)) return FieldType.PIN
        return FieldType.GENERAL
    }

    /**
     * Checks if the given node is a sensitive field that should not be auto-filled.
     * @param node The node to check.
     * @return true if the field is sensitive.
     */
    fun isSensitiveField(node: AccessibilityNodeInfo): Boolean {
        if (!isEditableField(node)) return false
        if (isPasswordField(node)) return true
        if (isCreditCardField(node)) return true
        if (isPinField(node)) return true
        return false
    }

    /**
     * Validates input for a field, returning false for sensitive fields.
     * @param node The field to validate.
     * @param text The text to input.
     * @return true if input is allowed, false for sensitive fields.
     */
    fun validateInput(node: AccessibilityNodeInfo, text: String): InputValidationResult {
        if (!isEditableField(node)) {
            Log.w(TAG, "Input validation failed: field not editable")
            return InputValidationResult(false, "Field is not editable")
        }

        if (isPasswordField(node)) {
            Log.w(TAG, "Input validation failed: password field not allowed")
            return InputValidationResult(false, "Password field input blocked for security")
        }

        if (isCreditCardField(node)) {
            Log.w(TAG, "Input validation failed: credit card field not allowed")
            return InputValidationResult(false, "Credit card field input blocked for security")
        }

        if (isPinField(node)) {
            Log.w(TAG, "Input validation failed: PIN field not allowed")
            return InputValidationResult(false, "PIN field input blocked for security")
        }

        return InputValidationResult(true, null)
    }
}

/**
 * Enum representing different types of input fields.
 */
enum class FieldType {
    GENERAL,
    PASSWORD,
    CREDIT_CARD,
    PIN
}

/**
 * Data class containing information about a detected sensitive field.
 * 
 * **IMPORTANT**: The 'node' property MUST be recycled by the caller
 * when no longer needed to prevent memory leaks.
 */
data class SensitiveFieldInfo(
    val node: AccessibilityNodeInfo,
    val fieldType: FieldType,
    val hint: String?,
    val contentDescription: String?
)

/**
 * Result of input validation.
 */
data class InputValidationResult(
    val isAllowed: Boolean,
    val errorMessage: String?
)
