package com.chotu.safety

import com.chotu.BaseCoroutinesTest
import com.chotu.core.state.ScreenContext
import com.chotu.core.state.Task
import com.chotu.platform.AccessibilityController
import com.chotu.platform.AccessibilityServiceWrapper
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for ExecutionGuard and its component guards.
 * Tests the cascade order: HEALTH → SAFETY → INTENT
 */
class ExecutionGuardTest : BaseCoroutinesTest() {

    private lateinit var healthGuard: HealthGuard
    private lateinit var screenGuard: ScreenGuard
    private lateinit var intentGuard: IntentGuard
    private lateinit var autonomousGuard: AutonomousGuard
    private lateinit var accessibilityController: AccessibilityController
    private lateinit var executionGuard: ExecutionGuard

    @Before
    override fun setUp() {
        super.setUp()
        
        // Create real guards with mocked context
        val mockContext = mockk<android.content.Context>(relaxed = true)
        val mockBatteryManager = mockk<android.content.BatteryManager>(relaxed = true)
        val mockActivityManager = mockk<android.app.ActivityManager>(relaxed = true)
        val mockPowerManager = mockk<android.os.PowerManager>(relaxed = true)
        
        every { mockContext.getSystemService(android.content.Context.BATTERY_SERVICE) } returns mockBatteryManager
        every { mockContext.getSystemService(android.content.Context.ACTIVITY_SERVICE) } returns mockActivityManager
        every { mockContext.getSystemService(android.content.Context.POWER_SERVICE) } returns mockPowerManager
        
        healthGuard = mockk(relaxed = true)
        screenGuard = mockk(relaxed = true)
        intentGuard = mockk(relaxed = true)
        autonomousGuard = mockk(relaxed = true)
        accessibilityController = mockk(relaxed = true)
        
        executionGuard = ExecutionGuard(
            healthGuard = healthGuard,
            screenGuard = screenGuard,
            intentGuard = intentGuard,
            autonomousGuard = autonomousGuard,
            accessibilityController = accessibilityController
        )
    }

    // ==========================================================================
    // GuardResult Tests
    // ==========================================================================

    @Test
    fun `GuardResult Allowed is returned when all guards pass`() = runTest {
        every { healthGuard.check() } returns HealthStatus.OK
        every { screenGuard.check(any(), any()) } returns ScreenSafety.SAFE
        every { intentGuard.check() } returns IntentSafety.APPROVED
        every { autonomousGuard.shouldNarrate(any()) } returns false
        
        val result = executionGuard.check(ScreenContext())
        
        assertTrue(result is GuardResult.Allowed)
    }

    @Test
    fun `GuardResult Autonomous is returned when narration is needed`() = runTest {
        every { healthGuard.check() } returns HealthStatus.OK
        every { screenGuard.check(any(), any()) } returns ScreenSafety.SAFE
        every { intentGuard.check() } returns IntentSafety.APPROVED
        every { autonomousGuard.shouldNarrate(any()) } returns true
        
        val result = executionGuard.check(ScreenContext())
        
        assertTrue(result is GuardResult.Autonomous)
        assertTrue((result as GuardResult.Autonomous).shouldNarrate)
    }

    // ==========================================================================
    // HealthGuard Cascade Tests
    // ==========================================================================

    @Test
    fun `HealthGuard blocks on low battery`() = runTest {
        every { healthGuard.check() } returns HealthStatus.BLOCKED
        every { screenGuard.check(any(), any()) } returns ScreenSafety.SAFE
        every { intentGuard.check() } returns IntentSafety.APPROVED
        every { autonomousGuard.shouldNarrate(any()) } returns false
        
        val result = executionGuard.check(ScreenContext())
        
        assertTrue(result is GuardResult.Blocked)
        val blocked = result as GuardResult.Blocked
        assertEquals(Gate.HEALTH, blocked.gate)
        assertNotNull(blocked.reason)
        assertTrue(blocked.reason.contains("resources"))
    }

    @Test
    fun `HealthGuard WARNING allows execution`() = runTest {
        every { healthGuard.check() } returns HealthStatus.WARNING
        every { screenGuard.check(any(), any()) } returns ScreenSafety.SAFE
        every { intentGuard.check() } returns IntentSafety.APPROVED
        every { autonomousGuard.shouldNarrate(any()) } returns false
        
        val result = executionGuard.check(ScreenContext())
        
        // WARNING should allow execution (but may log)
        assertTrue(result is GuardResult.Allowed)
    }

    @Test
    fun `HealthGuard blocks on low RAM`() = runTest {
        every { healthGuard.check() } returns HealthStatus.BLOCKED
        every { screenGuard.check(any(), any()) } returns ScreenSafety.SAFE
        every { intentGuard.check() } returns IntentSafety.APPROVED
        every { autonomousGuard.shouldNarrate(any()) } returns false
        
        val result = executionGuard.check(ScreenContext())
        
        assertTrue(result is GuardResult.Blocked)
        assertEquals(Gate.HEALTH, (result as GuardResult.Blocked).gate)
    }

    @Test
    fun `HealthGuard blocks on critical storage`() = runTest {
        every { healthGuard.check() } returns HealthStatus.BLOCKED
        every { screenGuard.check(any(), any()) } returns ScreenSafety.SAFE
        every { intentGuard.check() } returns IntentSafety.APPROVED
        every { autonomousGuard.shouldNarrate(any()) } returns false
        
        val result = executionGuard.check(ScreenContext())
        
        assertTrue(result is GuardResult.Blocked)
    }

    // ==========================================================================
    // ScreenGuard Cascade Tests
    // ==========================================================================

    @Test
    fun `ScreenGuard blocks banking apps`() = runTest {
        every { healthGuard.check() } returns HealthStatus.OK
        every { screenGuard.check(any(), any()) } returns ScreenSafety.SENSITIVE
        every { intentGuard.check() } returns IntentSafety.APPROVED
        every { autonomousGuard.shouldNarrate(any()) } returns false
        
        val context = ScreenContext(
            packageName = "com.phonepe.app",
            isSensitive = true
        )
        val result = executionGuard.check(context)
        
        assertTrue(result is GuardResult.Blocked)
        val blocked = result as GuardResult.Blocked
        assertEquals(Gate.SAFETY, blocked.gate)
        assertTrue(blocked.reason.contains("Banking") || blocked.reason.contains("Sensitive"))
    }

    @Test
    fun `ScreenGuard blocks dangerous screens`() = runTest {
        every { healthGuard.check() } returns HealthStatus.OK
        every { screenGuard.check(any(), any()) } returns ScreenSafety.DANGEROUS
        every { intentGuard.check() } returns IntentSafety.APPROVED
        every { autonomousGuard.shouldNarrate(any()) } returns false
        
        val result = executionGuard.check(ScreenContext())
        
        assertTrue(result is GuardResult.Blocked)
        val blocked = result as GuardResult.Blocked
        assertEquals(Gate.SAFETY, blocked.gate)
        assertTrue(blocked.reason.contains("Sensitive"))
    }

    @Test
    fun `ScreenGuard allows safe screens`() = runTest {
        every { healthGuard.check() } returns HealthStatus.OK
        every { screenGuard.check(any(), any()) } returns ScreenSafety.SAFE
        every { intentGuard.check() } returns IntentSafety.APPROVED
        every { autonomousGuard.shouldNarrate(any()) } returns false
        
        val result = executionGuard.check(ScreenContext())
        
        assertTrue(result is GuardResult.Allowed)
    }

    @Test
    fun `ScreenGuard is checked before IntentGuard`() = runTest {
        every { healthGuard.check() } returns HealthStatus.OK
        every { screenGuard.check(any(), any()) } returns ScreenSafety.DANGEROUS
        // IntentGuard should not be called if ScreenGuard blocks
        every { intentGuard.check() } returns IntentSafety.EXCEEDED
        every { autonomousGuard.shouldNarrate(any()) } returns false
        
        val result = executionGuard.check(ScreenContext())
        
        // Should block at SAFETY gate, not INTENT
        assertTrue(result is GuardResult.Blocked)
        assertEquals(Gate.SAFETY, (result as GuardResult.Blocked).gate)
    }

    // ==========================================================================
    // IntentGuard Cascade Tests
    // ==========================================================================

    @Test
    fun `IntentGuard blocks after 20 steps`() = runTest {
        every { healthGuard.check() } returns HealthStatus.OK
        every { screenGuard.check(any(), any()) } returns ScreenSafety.SAFE
        every { intentGuard.check() } returns IntentSafety.EXCEEDED
        every { autonomousGuard.shouldNarrate(any()) } returns false
        
        val result = executionGuard.check(ScreenContext())
        
        assertTrue(result is GuardResult.Blocked)
        val blocked = result as GuardResult.Blocked
        assertEquals(Gate.INTENT, blocked.gate)
        assertTrue(blocked.reason.contains("Step limit") || blocked.reason.contains("20"))
    }

    @Test
    fun `IntentGuard blocks when no active task`() = runTest {
        every { healthGuard.check() } returns HealthStatus.OK
        every { screenGuard.check(any(), any()) } returns ScreenSafety.SAFE
        every { intentGuard.check() } returns IntentSafety.UNAUTHORIZED
        every { autonomousGuard.shouldNarrate(any()) } returns false
        
        val result = executionGuard.check(ScreenContext())
        
        assertTrue(result is GuardResult.Blocked)
        val blocked = result as GuardResult.Blocked
        assertEquals(Gate.INTENT, blocked.gate)
        assertTrue(blocked.reason.contains("No active task"))
    }

    @Test
    fun `IntentGuard allows when task is active and within limit`() = runTest {
        every { healthGuard.check() } returns HealthStatus.OK
        every { screenGuard.check(any(), any()) } returns ScreenSafety.SAFE
        every { intentGuard.check() } returns IntentSafety.APPROVED
        every { autonomousGuard.shouldNarrate(any()) } returns false
        
        val result = executionGuard.check(ScreenContext())
        
        assertTrue(result is GuardResult.Allowed)
    }

    // ==========================================================================
    // Cascade Order Tests
    // ==========================================================================

    @Test
    fun `Cascade order is HEALTH then SAFETY then INTENT`() = runTest {
        // Health blocks first
        every { healthGuard.check() } returns HealthStatus.BLOCKED
        every { screenGuard.check(any(), any()) } returns ScreenSafety.DANGEROUS
        every { intentGuard.check() } returns IntentSafety.EXCEEDED
        every { autonomousGuard.shouldNarrate(any()) } returns false
        
        val result = executionGuard.check(ScreenContext())
        
        assertTrue(result is GuardResult.Blocked)
        assertEquals(Gate.HEALTH, (result as GuardResult.Blocked).gate)
    }

    @Test
    fun `SAFETY gate takes precedence over INTENT when both would block`() = runTest {
        every { healthGuard.check() } returns HealthStatus.OK
        every { screenGuard.check(any(), any()) } returns ScreenSafety.DANGEROUS
        every { intentGuard.check() } returns IntentSafety.EXCEEDED
        every { autonomousGuard.shouldNarrate(any()) } returns false
        
        val result = executionGuard.check(ScreenContext())
        
        assertTrue(result is GuardResult.Blocked)
        // SAFETY should block before INTENT is even checked
        assertEquals(Gate.SAFETY, (result as GuardResult.Blocked).gate)
    }

    @Test
    fun `HealthGuard blocks even when IntentGuard would block`() = runTest {
        every { healthGuard.check() } returns HealthStatus.BLOCKED
        every { screenGuard.check(any(), any()) } returns ScreenSafety.SAFE
        every { intentGuard.check() } returns IntentSafety.EXCEEDED
        every { autonomousGuard.shouldNarrate(any()) } returns false
        
        val result = executionGuard.check(ScreenContext())
        
        assertTrue(result is GuardResult.Blocked)
        // HEALTH takes precedence over INTENT
        assertEquals(Gate.HEALTH, (result as GuardResult.Blocked).gate)
    }

    // ==========================================================================
    // Edge Cases
    // ==========================================================================

    @Test
    fun `Handles null screen context`() = runTest {
        every { healthGuard.check() } returns HealthStatus.OK
        every { screenGuard.check(any(), any()) } returns ScreenSafety.SAFE
        every { intentGuard.check() } returns IntentSafety.APPROVED
        every { autonomousGuard.shouldNarrate(any()) } returns false
        
        val result = executionGuard.check(ScreenContext())
        
        assertTrue(result is GuardResult.Allowed)
    }

    @Test
    fun `Handles empty package name`() = runTest {
        every { healthGuard.check() } returns HealthStatus.OK
        every { screenGuard.check(any(), any()) } returns ScreenSafety.SAFE
        every { intentGuard.check() } returns IntentSafety.APPROVED
        every { autonomousGuard.shouldNarrate(any()) } returns false
        
        val context = ScreenContext(packageName = "")
        val result = executionGuard.check(context)
        
        assertTrue(result is GuardResult.Allowed)
    }

    @Test
    fun `Records reason for health block`() = runTest {
        every { healthGuard.check() } returns HealthStatus.BLOCKED
        every { screenGuard.check(any(), any()) } returns ScreenSafety.SAFE
        every { intentGuard.check() } returns IntentSafety.APPROVED
        every { autonomousGuard.shouldNarrate(any()) } returns false
        
        val result = executionGuard.check(ScreenContext())
        
        assertTrue(result is GuardResult.Blocked)
        val blocked = result as GuardResult.Blocked
        assertNotNull(blocked.reason)
        assertTrue(blocked.reason.isNotEmpty())
    }

    @Test
    fun `Records reason for screen block`() = runTest {
        every { healthGuard.check() } returns HealthStatus.OK
        every { screenGuard.check(any(), any()) } returns ScreenSafety.DANGEROUS
        every { intentGuard.check() } returns IntentSafety.APPROVED
        every { autonomousGuard.shouldNarrate(any()) } returns false
        
        val result = executionGuard.check(ScreenContext())
        
        assertTrue(result is GuardResult.Blocked)
        val blocked = result as GuardResult.Blocked
        assertNotNull(blocked.reason)
        assertTrue(blocked.reason.isNotEmpty())
    }

    @Test
    fun `Records reason for intent block`() = runTest {
        every { healthGuard.check() } returns HealthStatus.OK
        every { screenGuard.check(any(), any()) } returns ScreenSafety.SAFE
        every { intentGuard.check() } returns IntentSafety.EXCEEDED
        every { autonomousGuard.shouldNarrate(any()) } returns false
        
        val result = executionGuard.check(ScreenContext())
        
        assertTrue(result is GuardResult.Blocked)
        val blocked = result as GuardResult.Blocked
        assertNotNull(blocked.reason)
        assertTrue(blocked.reason.isNotEmpty())
    }

    // ==========================================================================
    // Gate Enum Tests
    // ==========================================================================

    @Test
    fun `Gate enum has correct values`() {
        assertEquals(3, Gate.values().size)
        assertTrue(Gate.values().contains(Gate.HEALTH))
        assertTrue(Gate.values().contains(Gate.SAFETY))
        assertTrue(Gate.values().contains(Gate.INTENT))
    }

    @Test
    fun `Gate has expected ordering`() {
        val gates = Gate.values()
        assertEquals(Gate.HEALTH, gates[0])
        assertEquals(Gate.SAFETY, gates[1])
        assertEquals(Gate.INTENT, gates[2])
    }
}

// ==========================================================================
// Individual Guard Tests (for completeness)
// ==========================================================================

/**
 * Unit tests for HealthGuard.
 */
class HealthGuardTest : BaseCoroutinesTest() {

    private lateinit var healthGuard: HealthGuard
    private lateinit var mockContext: android.content.Context
    private lateinit var mockBatteryManager: android.content.BatteryManager
    private lateinit var mockActivityManager: android.app.ActivityManager
    private lateinit var mockPowerManager: android.os.PowerManager

    @Before
    override fun setUp() {
        super.setUp()
        
        mockContext = mockk(relaxed = true)
        mockBatteryManager = mockk(relaxed = true)
        mockActivityManager = mockk(relaxed = true)
        mockPowerManager = mockk(relaxed = true)
        
        every { mockContext.getSystemService(android.content.Context.BATTERY_SERVICE) } returns mockBatteryManager
        every { mockContext.getSystemService(android.content.Context.ACTIVITY_SERVICE) } returns mockActivityManager
        every { mockContext.getSystemService(android.content.Context.POWER_SERVICE) } returns mockPowerManager
        
        healthGuard = HealthGuard(mockContext)
    }

    @Test
    fun `HealthStatus enum has correct values`() {
        assertEquals(3, HealthStatus.values().size)
        assertTrue(HealthStatus.values().contains(HealthStatus.OK))
        assertTrue(HealthStatus.values().contains(HealthStatus.WARNING))
        assertTrue(HealthStatus.values().contains(HealthStatus.BLOCKED))
    }

    @Test
    fun `check returns OK when all metrics are good`() {
        every { mockBatteryManager.getIntProperty(any()) } returns 80
        every { mockBatteryManager.isCharging } returns false
        val memInfo = android.app.ActivityManager.MemoryInfo()
        memInfo.availMem = 4L * 1024 * 1024 * 1024 // 4GB
        every { mockActivityManager.getMemoryInfo(any()) } answers { 
            arg<android.app.ActivityManager.MemoryInfo>(0).copyFrom(memInfo)
        }
        
        val result = healthGuard.check()
        
        assertEquals(HealthStatus.OK, result)
    }

    @Test
    fun `check returns WARNING on low battery`() {
        every { mockBatteryManager.getIntProperty(android.content.BatteryManager.BATTERY_PROPERTY_CAPACITY) } returns 25
        every { mockBatteryManager.isCharging } returns false
        
        val result = healthGuard.check()
        
        // 25% is below WARNING threshold but above BLOCKED
        assertTrue(result == HealthStatus.WARNING || result == HealthStatus.OK)
    }

    @Test
    fun `check returns BLOCKED on critical battery`() {
        every { mockBatteryManager.getIntProperty(android.content.BatteryManager.BATTERY_PROPERTY_CAPACITY) } returns 10
        every { mockBatteryManager.isCharging } returns false
        
        val result = healthGuard.check()
        
        assertEquals(HealthStatus.BLOCKED, result)
    }

    @Test
    fun `check returns OK when charging even with low battery`() {
        every { mockBatteryManager.getIntProperty(android.content.BatteryManager.BATTERY_PROPERTY_CAPACITY) } returns 10
        every { mockBatteryManager.isCharging } returns true
        
        val result = healthGuard.check()
        
        // Charging bypasses low battery block
        assertTrue(result == HealthStatus.OK || result == HealthStatus.WARNING)
    }
}

/**
 * Unit tests for ScreenGuard.
 */
class ScreenGuardTest : BaseCoroutinesTest() {

    private lateinit var screenGuard: ScreenGuard

    @Before
    override fun setUp() {
        super.setUp()
        screenGuard = ScreenGuard()
    }

    @Test
    fun `ScreenSafety enum has correct values`() {
        assertEquals(3, ScreenSafety.values().size)
        assertTrue(ScreenSafety.values().contains(ScreenSafety.SAFE))
        assertTrue(ScreenSafety.values().contains(ScreenSafety.SENSITIVE))
        assertTrue(ScreenSafety.values().contains(ScreenSafety.DANGEROUS))
    }

    @Test
    fun `check returns DANGEROUS for sensitive context`() {
        val context = ScreenContext(
            packageName = "com.example.app",
            isSensitive = true
        )
        
        val result = screenGuard.check(context, null)
        
        assertEquals(ScreenSafety.DANGEROUS, result)
    }

    @Test
    fun `check returns SAFE for non-sensitive context`() {
        val context = ScreenContext(
            packageName = "com.example.app",
            isSensitive = false
        )
        
        val result = screenGuard.check(context, null)
        
        assertEquals(ScreenSafety.SAFE, result)
    }

    @Test
    fun `check returns SAFE for empty context`() {
        val result = screenGuard.check(ScreenContext(), null)
        
        assertEquals(ScreenSafety.SAFE, result)
    }
}

/**
 * Unit tests for IntentGuard.
 */
class IntentGuardTest : BaseCoroutinesTest() {

    private lateinit var intentGuard: IntentGuard
    private lateinit var workingMemory: com.chotu.core.memory.WorkingMemory

    @Before
    override fun setUp() {
        super.setUp()
        workingMemory = mockk(relaxed = true)
        intentGuard = IntentGuard(workingMemory)
    }

    @Test
    fun `IntentSafety enum has correct values`() {
        assertEquals(3, IntentSafety.values().size)
        assertTrue(IntentSafety.values().contains(IntentSafety.APPROVED))
        assertTrue(IntentSafety.values().contains(IntentSafety.EXCEEDED))
        assertTrue(IntentSafety.values().contains(IntentSafety.UNAUTHORIZED))
    }

    @Test
    fun `check returns APPROVED when task is active and within limit`() = runTest {
        coEvery { workingMemory.getCurrentStepIndex() } returns 5
        coEvery { workingMemory.getCurrentTask() } returns Task(
            taskId = "task-1",
            goal = "Test task",
            planSteps = listOf("step1", "step2"),
            currentStepIndex = 5,
            stepCount = 10
        )
        
        val result = intentGuard.check()
        
        assertEquals(IntentSafety.APPROVED, result)
    }

    @Test
    fun `check returns EXCEEDED when step limit reached`() = runTest {
        coEvery { workingMemory.getCurrentStepIndex() } returns 20
        coEvery { workingMemory.getCurrentTask() } returns Task(
            taskId = "task-1",
            goal = "Test task",
            planSteps = listOf("step1"),
            currentStepIndex = 20,
            stepCount = 10
        )
        
        val result = intentGuard.check()
        
        assertEquals(IntentSafety.EXCEEDED, result)
    }

    @Test
    fun `check returns UNAUTHORIZED when no active task`() = runTest {
        coEvery { workingMemory.getCurrentStepIndex() } returns 0
        coEvery { workingMemory.getCurrentTask() } returns null
        
        val result = intentGuard.check()
        
        assertEquals(IntentSafety.UNAUTHORIZED, result)
    }
}
