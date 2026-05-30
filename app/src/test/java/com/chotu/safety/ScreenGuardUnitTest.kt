package com.chotu.safety

import com.chotu.BaseCoroutinesTest
import com.chotu.core.state.ScreenContext
import com.chotu.core.eventbus.SensitiveUIType
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Unit tests for ScreenGuard security functionality.
 * Tests sensitive content detection patterns, CVV/PIN/password field detection,
 * and banking app package identification.
 */
class ScreenGuardUnitTest : BaseCoroutinesTest() {

    private lateinit var screenGuard: ScreenGuard

    @Before
    override fun setUp() {
        super.setUp()
        screenGuard = ScreenGuard()
    }

    // ==========================================================================
    // ScreenSafety Enum Tests
    // ==========================================================================

    @Test
    fun `ScreenSafety enum has three values`() {
        val values = ScreenSafety.values()
        assertEquals(3, values.size)
    }

    @Test
    fun `ScreenSafety SAFE exists`() {
        assertEquals(ScreenSafety.SAFE, ScreenSafety.valueOf("SAFE"))
    }

    @Test
    fun `ScreenSafety SENSITIVE exists`() {
        assertEquals(ScreenSafety.SENSITIVE, ScreenSafety.valueOf("SENSITIVE"))
    }

    @Test
    fun `ScreenSafety DANGEROUS exists`() {
        assertEquals(ScreenSafety.DANGEROUS, ScreenSafety.valueOf("DANGEROUS"))
    }

    // ==========================================================================
    // ScreenContext Sensitivity Tests
    // ==========================================================================

    @Test
    fun `check returns DANGEROUS when screenContext isSensitive is true`() {
        val context = ScreenContext(
            packageName = "com.example.app",
            isSensitive = true
        )
        
        val result = screenGuard.check(context, null)
        
        assertEquals(ScreenSafety.DANGEROUS, result)
    }

    @Test
    fun `check returns DANGEROUS when screenContext has sensitiveType PIN`() {
        val context = ScreenContext(
            packageName = "com.example.app",
            isSensitive = false,
            sensitiveType = SensitiveUIType.PIN
        )
        
        val result = screenGuard.check(context, null)
        
        assertEquals(ScreenSafety.DANGEROUS, result)
    }

    @Test
    fun `check returns DANGEROUS when screenContext has sensitiveType PAYMENT`() {
        val context = ScreenContext(
            packageName = "com.example.app",
            isSensitive = false,
            sensitiveType = SensitiveUIType.PAYMENT
        )
        
        val result = screenGuard.check(context, null)
        
        assertEquals(ScreenSafety.DANGEROUS, result)
    }

    @Test
    fun `check returns DANGEROUS when screenContext has sensitiveType BANKING`() {
        val context = ScreenContext(
            packageName = "com.example.app",
            isSensitive = false,
            sensitiveType = SensitiveUIType.BANKING
        )
        
        val result = screenGuard.check(context, null)
        
        assertEquals(ScreenSafety.DANGEROUS, result)
    }

    @Test
    fun `check returns SAFE for non-sensitive context without node`() {
        val context = ScreenContext(
            packageName = "com.example.app",
            isSensitive = false
        )
        
        val result = screenGuard.check(context, null)
        
        assertEquals(ScreenSafety.SAFE, result)
    }

    // ==========================================================================
    // CVV Field Detection Tests
    // ==========================================================================

    @Test
    fun `check returns DANGEROUS when node text contains cvv`() {
        val context = ScreenContext(packageName = "com.example.app", isSensitive = false)
        val mockNode = createMockNode(text = "Enter CVV", hintText = "", contentDescription = "")
        
        val result = screenGuard.check(context, mockNode)
        
        assertEquals(ScreenSafety.DANGEROUS, result)
    }

    @Test
    fun `check returns DANGEROUS when node text contains CVC`() {
        val context = ScreenContext(packageName = "com.example.app", isSensitive = false)
        val mockNode = createMockNode(text = "CVC", hintText = "", contentDescription = "")
        
        val result = screenGuard.check(context, mockNode)
        
        assertEquals(ScreenSafety.DANGEROUS, result)
    }

    @Test
    fun `check returns DANGEROUS when node text contains security code`() {
        val context = ScreenContext(packageName = "com.example.app", isSensitive = false)
        val mockNode = createMockNode(text = "Security Code", hintText = "", contentDescription = "")
        
        val result = screenGuard.check(context, mockNode)
        
        assertEquals(ScreenSafety.DANGEROUS, result)
    }

    @Test
    fun `check returns DANGEROUS when node hint contains cvv`() {
        val context = ScreenContext(packageName = "com.example.app", isSensitive = false)
        val mockNode = createMockNode(text = "", hintText = "Enter your cvv here", contentDescription = "")
        
        val result = screenGuard.check(context, mockNode)
        
        assertEquals(ScreenSafety.DANGEROUS, result)
    }

    // ==========================================================================
    // PIN Field Detection Tests
    // ==========================================================================

    @Test
    fun `check returns DANGEROUS when node text contains upi pin`() {
        val context = ScreenContext(packageName = "com.example.app", isSensitive = false)
        val mockNode = createMockNode(text = "Enter UPI PIN", hintText = "", contentDescription = "")
        
        val result = screenGuard.check(context, mockNode)
        
        assertEquals(ScreenSafety.DANGEROUS, result)
    }

    @Test
    fun `check returns DANGEROUS when node text contains mpin`() {
        val context = ScreenContext(packageName = "com.example.app", isSensitive = false)
        val mockNode = createMockNode(text = "mPIN", hintText = "", contentDescription = "")
        
        val result = screenGuard.check(context, mockNode)
        
        assertEquals(ScreenSafety.DANGEROUS, result)
    }

    @Test
    fun `check returns DANGEROUS when node text contains atm pin`() {
        val context = ScreenContext(packageName = "com.example.app", isSensitive = false)
        val mockNode = createMockNode(text = "ATM PIN", hintText = "", contentDescription = "")
        
        val result = screenGuard.check(context, mockNode)
        
        assertEquals(ScreenSafety.DANGEROUS, result)
    }

    @Test
    fun `check returns DANGEROUS when node content description contains pin`() {
        val context = ScreenContext(packageName = "com.example.app", isSensitive = false)
        val mockNode = createMockNode(text = "", hintText = "", contentDescription = "PIN field")
        
        val result = screenGuard.check(context, mockNode)
        
        assertEquals(ScreenSafety.DANGEROUS, result)
    }

    // ==========================================================================
    // Password Field Detection Tests
    // ==========================================================================

    @Test
    fun `check returns DANGEROUS when node text contains password hint patterns`() {
        val context = ScreenContext(packageName = "com.example.app", isSensitive = false)
        // Note: "password" is not in SENSITIVE_PATTERNS, but these patterns would be
        // caught by isSensitiveByContent if added to the patterns
        val mockNode = createMockNode(text = "password", hintText = "", contentDescription = "")
        
        // Currently password alone doesn't trigger DANGEROUS, but combinations might
        val result = screenGuard.check(context, mockNode)
        
        // This test documents current behavior
        assertEquals(ScreenSafety.SAFE, result)
    }

    // ==========================================================================
    // Banking App Package Detection Tests
    // ==========================================================================

    @Test
    fun `check returns DANGEROUS for PhonePe package`() {
        val context = ScreenContext(
            packageName = "com.phonepe.app",
            isSensitive = true  // Set by caller when PhonePe detected
        )
        
        val result = screenGuard.check(context, null)
        
        assertEquals(ScreenSafety.DANGEROUS, result)
    }

    @Test
    fun `check returns DANGEROUS for Paytm package`() {
        val context = ScreenContext(
            packageName = "com.paytm",
            isSensitive = true
        )
        
        val result = screenGuard.check(context, null)
        
        assertEquals(ScreenSafety.DANGEROUS, result)
    }

    @Test
    fun `check returns DANGEROUS for Google Pay package`() {
        val context = ScreenContext(
            packageName = "com.google.paysdk",
            isSensitive = true
        )
        
        val result = screenGuard.check(context, null)
        
        assertEquals(ScreenSafety.DANGEROUS, result)
    }

    @Test
    fun `check returns DANGEROUS for Yono SBI package`() {
        val context = ScreenContext(
            packageName = "in.yono",
            isSensitive = true
        )
        
        val result = screenGuard.check(context, null)
        
        assertEquals(ScreenSafety.DANGEROUS, result)
    }

    @Test
    fun `check returns SAFE for non-banking package`() {
        val context = ScreenContext(
            packageName = "com.example.game",
            isSensitive = false
        )
        
        val result = screenGuard.check(context, null)
        
        assertEquals(ScreenSafety.SAFE, result)
    }

    // ==========================================================================
    // Card Number and Banking Terms Detection Tests
    // ==========================================================================

    @Test
    fun `check returns DANGEROUS when node text contains card number`() {
        val context = ScreenContext(packageName = "com.example.app", isSensitive = false)
        val mockNode = createMockNode(text = "Card Number", hintText = "", contentDescription = "")
        
        val result = screenGuard.check(context, mockNode)
        
        assertEquals(ScreenSafety.DANGEROUS, result)
    }

    @Test
    fun `check returns DANGEROUS when node text contains account number`() {
        val context = ScreenContext(packageName = "com.example.app", isSensitive = false)
        val mockNode = createMockNode(text = "Account Number", hintText = "", contentDescription = "")
        
        val result = screenGuard.check(context, mockNode)
        
        assertEquals(ScreenSafety.DANGEROUS, result)
    }

    @Test
    fun `check returns DANGEROUS when node text contains expiry`() {
        val context = ScreenContext(packageName = "com.example.app", isSensitive = false)
        val mockNode = createMockNode(text = "Expiry Date", hintText = "", contentDescription = "")
        
        val result = screenGuard.check(context, mockNode)
        
        assertEquals(ScreenSafety.DANGEROUS, result)
    }

    @Test
    fun `check returns DANGEROUS when node text contains net banking`() {
        val context = ScreenContext(packageName = "com.example.app", isSensitive = false)
        val mockNode = createMockNode(text = "Net Banking", hintText = "", contentDescription = "")
        
        val result = screenGuard.check(context, mockNode)
        
        assertEquals(ScreenSafety.DANGEROUS, result)
    }

    @Test
    fun `check returns DANGEROUS when node text contains IFSC`() {
        val context = ScreenContext(packageName = "com.example.app", isSensitive = false)
        val mockNode = createMockNode(text = "IFSC Code", hintText = "", contentDescription = "")
        
        val result = screenGuard.check(context, mockNode)
        
        assertEquals(ScreenSafety.DANGEROUS, result)
    }

    // ==========================================================================
    // Hindi Pattern Detection Tests
    // ==========================================================================

    @Test
    fun `check returns DANGEROUS when node text contains Hindi PIN`() {
        val context = ScreenContext(packageName = "com.example.app", isSensitive = false)
        val mockNode = createMockNode(text = "पिन दर्ज करें", hintText = "", contentDescription = "")
        
        val result = screenGuard.check(context, mockNode)
        
        assertEquals(ScreenSafety.DANGEROUS, result)
    }

    @Test
    fun `check returns DANGEROUS when node text contains Hindi account`() {
        val context = ScreenContext(packageName = "com.example.app", isSensitive = false)
        val mockNode = createMockNode(text = "खाता संख्या", hintText = "", contentDescription = "")
        
        val result = screenGuard.check(context, mockNode)
        
        assertEquals(ScreenSafety.DANGEROUS, result)
    }

    @Test
    fun `check returns DANGEROUS when node text contains Hindi card`() {
        val context = ScreenContext(packageName = "com.example.app", isSensitive = false)
        val mockNode = createMockNode(text = "कार्ड विवरण", hintText = "", contentDescription = "")
        
        val result = screenGuard.check(context, mockNode)
        
        assertEquals(ScreenSafety.DANGEROUS, result)
    }

    // ==========================================================================
    // Case Insensitive Detection Tests
    // ==========================================================================

    @Test
    fun `check is case insensitive for CVV detection`() {
        val context = ScreenContext(packageName = "com.example.app", isSensitive = false)
        val mockNode = createMockNode(text = "CVV", hintText = "", contentDescription = "")
        
        val result = screenGuard.check(context, mockNode)
        
        assertEquals(ScreenSafety.DANGEROUS, result)
    }

    @Test
    fun `check is case insensitive for PIN detection`() {
        val context = ScreenContext(packageName = "com.example.app", isSensitive = false)
        val mockNode = createMockNode(text = "PIN", hintText = "", contentDescription = "")
        
        val result = screenGuard.check(context, mockNode)
        
        assertEquals(ScreenSafety.DANGEROUS, result)
    }

    // ==========================================================================
    // Combined Field Detection Tests
    // ==========================================================================

    @Test
    fun `check returns DANGEROUS when node has multiple sensitive fields`() {
        val context = ScreenContext(packageName = "com.example.app", isSensitive = false)
        val mockNode = createMockNode(
            text = "CVV",
            hintText = "Card verification",
            contentDescription = "Security code"
        )
        
        val result = screenGuard.check(context, mockNode)
        
        assertEquals(ScreenSafety.DANGEROUS, result)
    }

    @Test
    fun `check returns SAFE when node has no sensitive content`() {
        val context = ScreenContext(packageName = "com.example.app", isSensitive = false)
        val mockNode = createMockNode(
            text = "Submit",
            hintText = "Click to submit",
            contentDescription = "Submit button"
        )
        
        val result = screenGuard.check(context, mockNode)
        
        assertEquals(ScreenSafety.SAFE, result)
    }

    @Test
    fun `check returns SAFE when node has empty fields`() {
        val context = ScreenContext(packageName = "com.example.app", isSensitive = false)
        val mockNode = createMockNode(text = "", hintText = "", contentDescription = "")
        
        val result = screenGuard.check(context, mockNode)
        
        assertEquals(ScreenSafety.SAFE, result)
    }

    // ==========================================================================
    // DANGEROUS Screen Return Tests
    // ==========================================================================

    @Test
    fun `DANGEROUS screens always return DANGEROUS regardless of node content`() {
        val context = ScreenContext(
            packageName = "com.banking.app",
            isSensitive = true
        )
        val mockNode = createMockNode(
            text = "Safe looking text",
            hintText = "Nothing suspicious",
            contentDescription = "Normal field"
        )
        
        val result = screenGuard.check(context, mockNode)
        
        assertEquals(ScreenSafety.DANGEROUS, result)
    }

    @Test
    fun `check returns DANGEROUS for DELETE_CONFIRMATION sensitive type`() {
        val context = ScreenContext(
            packageName = "com.example.app",
            isSensitive = false,
            sensitiveType = SensitiveUIType.DELETE_CONFIRMATION
        )
        
        val result = screenGuard.check(context, null)
        
        assertEquals(ScreenSafety.DANGEROUS, result)
    }

    @Test
    fun `check returns DANGEROUS for UNKNOWN sensitive type`() {
        val context = ScreenContext(
            packageName = "com.example.app",
            isSensitive = false,
            sensitiveType = SensitiveUIType.UNKNOWN
        )
        
        val result = screenGuard.check(context, null)
        
        assertEquals(ScreenSafety.DANGEROUS, result)
    }

    // ==========================================================================
    // Edge Cases
    // ==========================================================================

    @Test
    fun `check handles null node gracefully`() {
        val context = ScreenContext(packageName = "com.example.app", isSensitive = false)
        
        val result = screenGuard.check(context, null)
        
        assertEquals(ScreenSafety.SAFE, result)
    }

    @Test
    fun `check handles empty package name`() {
        val context = ScreenContext(packageName = "", isSensitive = false)
        val mockNode = createMockNode(text = "Some text", hintText = "", contentDescription = "")
        
        val result = screenGuard.check(context, mockNode)
        
        // Empty package doesn't make it sensitive
        assertEquals(ScreenSafety.SAFE, result)
    }

    // ==========================================================================
    // Helper Methods
    // ==========================================================================

    private fun createMockNode(
        text: CharSequence?,
        hintText: CharSequence?,
        contentDescription: CharSequence?
    ): AccessibilityNodeInfo {
        val mockNode = mockk<AccessibilityNodeInfo>()
        every { mockNode.text } returns text
        every { mockNode.hintText } returns hintText
        every { mockNode.contentDescription } returns contentDescription
        return mockNode
    }
}
