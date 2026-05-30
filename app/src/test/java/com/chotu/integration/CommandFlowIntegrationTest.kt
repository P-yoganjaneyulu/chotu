package com.chotu.integration

import com.chotu.BaseCoroutinesTest
import com.chotu.core.eventbus.ChotuEvent
import com.chotu.core.eventbus.EventBus
import com.chotu.core.memory.EpisodicDbResult
import com.chotu.core.memory.MemorySystem
import com.chotu.core.response.ChotuResponse
import com.chotu.core.response.RiskLevel
import com.chotu.platform.AccessibilityController
import com.chotu.safety.AutonomousGuard
import com.chotu.safety.ExecutionGuard
import com.chotu.safety.Gate
import com.chotu.safety.GuardResult
import com.chotu.safety.HealthGuard
import com.chotu.safety.HealthStatus
import com.chotu.safety.IntentGuard
import com.chotu.safety.IntentSafety
import com.chotu.safety.ScreenGuard
import com.chotu.safety.ScreenSafety
import com.chotu.core.state.ScreenContext
import com.chotu.core.state.Task
import com.chotu.macro.data.repository.MacroRepository
import com.chotu.macro.domain.model.ActionType
import com.chotu.macro.domain.model.Macro
import com.chotu.macro.domain.model.MacroStep
import com.chotu.tools.IntentEngine
import com.chotu.tools.IntentType
import com.chotu.tools.ParsedIntent
import com.chotu.tools.ScreenTool
import com.chotu.tools.MemoryTool
import com.chotu.tools.SystemTool
import com.chotu.tools.ToolInput
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Integration tests for the command flow pipeline.
 * Tests the complete flow from intent parsing to execution with safety guards.
 */
class CommandFlowIntegrationTest : BaseCoroutinesTest() {

    // ==========================================================================
    // Test Setup
    // ==========================================================================

    private lateinit var eventBus: EventBus
    private lateinit var memorySystem: MemorySystem
    private lateinit var screenTool: ScreenTool
    private lateinit var memoryTool: MemoryTool
    private lateinit var systemTool: SystemTool
    private lateinit var intentEngine: IntentEngine
    
    // Safety guards
    private lateinit var healthGuard: HealthGuard
    private lateinit var screenGuard: ScreenGuard
    private lateinit var intentGuard: IntentGuard
    private lateinit var autonomousGuard: AutonomousGuard
    private lateinit var accessibilityController: AccessibilityController
    private lateinit var executionGuard: ExecutionGuard

    @Before
    override fun setUp() {
        super.setUp()
        
        // Setup mocks
        eventBus = mockk(relaxed = true)
        memorySystem = mockk(relaxed = true)
        screenTool = mockk(relaxed = true)
        memoryTool = mockk(relaxed = true)
        systemTool = mockk(relaxed = true)
        
        // Setup default return values
        every { memorySystem.episodic.getRecentTasks() } returns EpisodicDbResult.Success(emptyList())
        every { screenTool.execute(any()) } returns ChotuResponse.ActionCompleted("Done", 1)
        every { memoryTool.execute(any()) } returns ChotuResponse.ActionCompleted("Done", 1)
        every { systemTool.execute(any()) } returns ChotuResponse.ActionCompleted("Done", 1)
        
        intentEngine = IntentEngine(
            eventBus = eventBus,
            memorySystem = memorySystem,
            screenTool = screenTool,
            memoryTool = memoryTool,
            systemTool = systemTool
        )
        
        // Setup safety guards
        healthGuard = mockk(relaxed = true)
        screenGuard = mockk(relaxed = true)
        intentGuard = mockk(relaxed = true)
        autonomousGuard = mockk(relaxed = true)
        accessibilityController = mockk(relaxed = true)
        
        every { healthGuard.check() } returns HealthStatus.OK
        every { screenGuard.check(any(), any()) } returns ScreenSafety.SAFE
        every { intentGuard.check() } returns IntentSafety.APPROVED
        every { autonomousGuard.shouldNarrate(any()) } returns false
        every { accessibilityController.getCurrentScreen() } returns null
        
        executionGuard = ExecutionGuard(
            healthGuard = healthGuard,
            screenGuard = screenGuard,
            intentGuard = intentGuard,
            autonomousGuard = autonomousGuard,
            accessibilityController = accessibilityController
        )
    }

    // ==========================================================================
    // Full Command Flow Tests
    // ==========================================================================

    @Test
    fun `full command flow parses intent and executes action`() = runTest {
        // Given
        every { screenTool.execute(any()) } returns ChotuResponse.ActionCompleted("Tapped login", 1)
        
        // When
        val result = intentEngine.processIntent("back")
        
        // Then
        assertTrue(result is ChotuResponse.ActionCompleted)
        verify { screenTool.execute(any()) }
    }

    @Test
    fun `full command flow with coordinate parsing handles tap`() = runTest {
        // Given - provide explicit coordinates
        every { screenTool.execute(any()) } returns ChotuResponse.ActionCompleted("Done", 1)
        
        // When
        val result = intentEngine.processIntent("tap 150, 300")
        
        // Then - should use parsed coordinates directly
        assertTrue(result is ChotuResponse.ActionCompleted)
        verify { screenTool.execute(any()) }
    }

    @Test
    fun `intent parsing to risk assessment pipeline works`() = runTest {
        // Test that intent parsing and risk assessment work together
        val parsed = intentEngine.parseIntent("open settings")
        
        assertEquals(IntentType.ACTION, parsed.type)
        assertEquals("open_app", parsed.action)
        assertEquals("settings", parsed.target)
        
        // Risk should be HIGH for settings
        val riskLevel = intentEngine.assessRisk(parsed)
        assertEquals(RiskLevel.HIGH, riskLevel)
    }

    @Test
    fun `intent parsing to execution pipeline works for safe actions`() = runTest {
        // Given
        every { screenTool.execute(any()) } returns ChotuResponse.ActionCompleted("Went back", 1)
        
        // When - "back" is a LOW risk action
        val result = intentEngine.processIntent("back")
        
        // Then - should execute without confirmation
        assertTrue(result is ChotuResponse.ActionCompleted)
    }

    // ==========================================================================
    // HIGH Risk Confirmation Tests
    // ==========================================================================

    @Test
    fun `HIGH risk commands require confirmation`() = runTest {
        // Given - action with HIGH risk (settings)
        every { screenTool.execute(any()) } returns ChotuResponse.ActionCompleted("Opened", 1)
        
        // When
        val result = intentEngine.processIntent("open settings")
        
        // Then - should request confirmation
        assertTrue(result is ChotuResponse.ConfirmationRequired)
        val confirmation = result as ChotuResponse.ConfirmationRequired
        assertEquals(RiskLevel.HIGH, confirmation.riskLevel)
        assertTrue(confirmation.question.contains("risky"))
    }

    @Test
    fun `HIGH risk command does not execute without confirmation`() = runTest {
        // Given - HIGH risk action
        val result = intentEngine.processIntent("open password manager")
        
        // Then - should require confirmation, not execute
        assertTrue(result is ChotuResponse.ConfirmationRequired)
        verify(exactly = 0) { screenTool.execute(any()) } // Screen tool should NOT be called
    }

    @Test
    fun `confirmation with yes executes pending action`() = runTest {
        // Given - start HIGH risk action that requires confirmation
        every { screenTool.execute(any()) } returns ChotuResponse.ActionCompleted("Opened settings", 1)
        
        // Start the action
        val confirmResult = intentEngine.processIntent("open settings")
        assertTrue(confirmResult is ChotuResponse.ConfirmationRequired)
        
        // Confirm with yes
        val executionResult = intentEngine.processIntent("yes, confirm")
        
        // Then - should complete the action
        assertTrue(executionResult is ChotuResponse.ActionCompleted)
        verify { screenTool.execute(any()) }
    }

    @Test
    fun `confirmation with no cancels pending action`() = runTest {
        // Given
        every { screenTool.execute(any()) } returns ChotuResponse.ActionCompleted("Opened", 1)
        
        // Start the action
        intentEngine.processIntent("open settings")
        
        // Cancel with no
        val result = intentEngine.processIntent("no, cancel")
        
        // Then - should indicate cancellation
        assertTrue(result is ChotuResponse.ActionCompleted)
        val completed = result as ChotuResponse.ActionCompleted
        assertTrue(completed.summary.contains("Cancel") || completed.summary.contains("Confirmed"))
        
        // Screen tool should NOT be called (action was cancelled)
        verify(exactly = 0) { screenTool.execute(any()) }
    }

    @Test
    fun `confirmation without pending action returns error`() = runTest {
        // When - confirm without pending action
        val result = intentEngine.processIntent("yes, confirm")
        
        // Then - should error
        assertTrue(result is ChotuResponse.Error)
    }

    // ==========================================================================
    // Concurrent Command Prevention Tests
    // ==========================================================================

    @Test
    fun `concurrent commands are prevented`() = runTest {
        // Given - a slow screen operation
        every { screenTool.execute(any()) } coAnswers { 
            delay(1000) 
            ChotuResponse.ActionCompleted("Done", 1)
        }
        
        // When - start first command
        val first = intentEngine.processIntent("open WhatsApp")
        
        // Then - second command should be rejected
        val second = intentEngine.processIntent("open settings")
        
        assertTrue(first is ChotuResponse.ConfirmationRequired || first is ChotuResponse.ActionCompleted)
        assertTrue(second is ChotuResponse.Error)
        assertEquals("Already executing a task", (second as ChotuResponse.Error).message)
    }

    @Test
    fun `after execution completes new commands are allowed`() = runTest {
        // Given - first command completes
        every { screenTool.execute(any()) } returns ChotuResponse.ActionCompleted("First result", 1)
        intentEngine.processIntent("back")
        
        // When - second command
        val result = intentEngine.processIntent("home")
        
        // Then - should succeed
        assertTrue(result is ChotuResponse.ActionCompleted)
    }

    @Test
    fun `stop clears execution state for new commands`() = runTest {
        // Given - start slow operation
        every { screenTool.execute(any()) } coAnswers { 
            delay(1000) 
            ChotuResponse.ActionCompleted("Slow", 1)
        }
        
        val first = intentEngine.processIntent("open WhatsApp")
        assertTrue(first is ChotuResponse.ConfirmationRequired || first is ChotuResponse.ActionCompleted)
        
        // Stop
        intentEngine.stop()
        
        // When - new command
        every { screenTool.execute(any()) } returns ChotuResponse.ActionCompleted("After stop", 1)
        val second = intentEngine.processIntent("back")
        
        // Then - should succeed
        assertTrue(second is ChotuResponse.ActionCompleted)
    }

    // ==========================================================================
    // Command Timeout Handling Tests
    // ==========================================================================

    @Test
    fun `long running command can be cancelled`() = runTest {
        // Given - a command that takes time
        every { screenTool.execute(any()) } coAnswers { 
            delay(5000) 
            ChotuResponse.ActionCompleted("Done", 1)
        }
        
        // When - start command and stop
        val job = launch { intentEngine.processIntent("open WhatsApp") }
        delay(100) // Let it start
        intentEngine.stop()
        advanceUntilIdle()
        
        // Then - should not crash and state should be clean
        // New commands should work
        every { screenTool.execute(any()) } returns ChotuResponse.ActionCompleted("After cancel", 1)
        val newCommand = intentEngine.processIntent("back")
        assertTrue(newCommand is ChotuResponse.ActionCompleted)
    }

    @Test
    fun `execution guard blocks on health issues`() = runTest {
        // Given - health guard blocks
        every { healthGuard.check() } returns HealthStatus.BLOCKED
        
        val result = executionGuard.check(ScreenContext())
        
        // Then
        assertTrue(result is GuardResult.Blocked)
        assertEquals(Gate.HEALTH, (result as GuardResult.Blocked).gate)
    }

    @Test
    fun `execution guard blocks on sensitive screens`() = runTest {
        // Given - screen guard blocks
        every { screenGuard.check(any(), any()) } returns ScreenSafety.DANGEROUS
        
        val context = ScreenContext(isSensitive = true)
        val result = executionGuard.check(context)
        
        // Then
        assertTrue(result is GuardResult.Blocked)
        assertEquals(Gate.SAFETY, (result as GuardResult.Blocked).gate)
    }

    @Test
    fun `execution guard blocks when step limit exceeded`() = runTest {
        // Given - intent guard blocks
        every { intentGuard.check() } returns IntentSafety.EXCEEDED
        
        val result = executionGuard.check(ScreenContext())
        
        // Then
        assertTrue(result is GuardResult.Blocked)
        assertEquals(Gate.INTENT, (result as GuardResult.Blocked).gate)
    }

    @Test
    fun `execution guard allows when all guards pass`() = runTest {
        // Given - all guards pass
        every { healthGuard.check() } returns HealthStatus.OK
        every { screenGuard.check(any(), any()) } returns ScreenSafety.SAFE
        every { intentGuard.check() } returns IntentSafety.APPROVED
        every { autonomousGuard.shouldNarrate(any()) } returns false
        
        val result = executionGuard.check(ScreenContext())
        
        // Then
        assertTrue(result is GuardResult.Allowed)
    }

    @Test
    fun `execution guard cascade order is respected`() = runTest {
        // Given - health blocks but screen would also block
        every { healthGuard.check() } returns HealthStatus.BLOCKED
        every { screenGuard.check(any(), any()) } returns ScreenSafety.DANGEROUS
        
        val result = executionGuard.check(ScreenContext())
        
        // Then - should block at HEALTH gate first (cascade order)
        assertTrue(result is GuardResult.Blocked)
        assertEquals(Gate.HEALTH, (result as GuardResult.Blocked).gate)
    }

    // ==========================================================================
    // Intent Type Routing Tests
    // ==========================================================================

    @Test
    fun `ASK intent routes to ChotuAgentLoop`() = runTest {
        // ASK intents now require LLM processing via ChotuAgentLoop
        val result = intentEngine.processIntent("what is the weather")
        
        // Should return error directing to ChotuAgentLoop
        assertTrue(result is ChotuResponse.Error)
        val error = result as ChotuResponse.Error
        assertTrue(error.message.contains("LLM processing") || error.message.contains("ChotuAgentLoop"))
    }

    @Test
    fun `QUERY intent routes to appropriate tool`() = runTest {
        // Given
        every { memoryTool.execute(any()) } returns ChotuResponse.Answer("Search results")
        
        // When
        val result = intentEngine.processIntent("search for pizza")
        
        // Then
        assertTrue(result is ChotuResponse.Answer)
        verify { memoryTool.execute(any()) }
    }

    @Test
    fun `ACTION intent routes to screen tool`() = runTest {
        // Given
        every { screenTool.execute(any()) } returns ChotuResponse.ActionCompleted("Done", 1)
        
        // When - low risk action
        val result = intentEngine.processIntent("back")
        
        // Then
        assertTrue(result is ChotuResponse.ActionCompleted)
        verify { screenTool.execute(any()) }
    }

    // ==========================================================================
    // Event Bus Integration Tests
    // ==========================================================================

    @Test
    fun `command execution emits events to EventBus`() = runTest {
        // Given
        every { screenTool.execute(any()) } returns ChotuResponse.ActionCompleted("Done", 1)
        
        // When
        intentEngine.processIntent("back")
        
        // Then - eventBus should have received calls
        verify { eventBus.emit(any<ChotuEvent>()) }
    }

    @Test
    fun `task events are emitted during execution`() = runTest {
        // Given - track events
        val emittedEvents = mutableListOf<ChotuEvent>()
        every { eventBus.emit(capture(emittedEvents)) } returns Unit
        
        // When
        intentEngine.processIntent("back")
        
        // Then
        // EventBus.emit should have been called
        verify(atLeast = 1) { eventBus.emit(any<ChotuEvent>()) }
    }

    // ==========================================================================
    // Edge Cases
    // ==========================================================================

    @Test
    fun `unknown intent falls back to LLM processing`() = runTest {
        // Given - no matching task in memory
        every { memorySystem.episodic.getRecentTasks() } returns EpisodicDbResult.Success(emptyList())
        
        // When
        val result = intentEngine.processIntent("do something random")
        
        // Then - should fall back to ASK intent (which now returns error directing to LLM)
        assertTrue(result is ChotuResponse.Error)
    }

    @Test
    fun `memory recall handles database errors gracefully`() = runTest {
        // Given - memory system returns error
        every { memorySystem.episodic.getRecentTasks() } returns 
            EpisodicDbResult.Error("Database error")
        
        // When
        val result = intentEngine.processIntent("what is this")
        
        // Then - should fall back to ASK intent (which now returns error directing to LLM)
        assertTrue(result is ChotuResponse.Error)
    }

    @Test
    fun `coordinate parsing sanitizes input`() {
        // Given - malicious coordinate input
        val parsed = intentEngine.parseCoordinates("100; rm -rf /")
        
        // Then - should not parse the malicious part
        assertNotNull(parsed)
        assertEquals(100, parsed!!.first)
        // The second value should be parsed as 0 (empty after sanitization)
    }

    @Test
    fun `shell injection is prevented in sanitizeInput`() {
        // Given - malicious input
        val malicious = "test; rm -rf /"
        
        // When
        val sanitized = intentEngine.sanitizeInput(malicious)
        
        // Then - dangerous characters should be removed
        assertNotNull(sanitized)
        assertFalse(sanitized!!.contains(";"))
        assertFalse(sanitized.contains("rm"))
        assertFalse(sanitized.contains("-"))
    }

    @Test
    fun `input length is limited to prevent DoS`() {
        // Given - very long input
        val longInput = "a".repeat(1000)
        
        // When
        val sanitized = intentEngine.sanitizeInput(longInput)
        
        // Then - should be truncated to 256 chars
        assertNotNull(sanitized)
        assertEquals(256, sanitized!!.length)
    }

    // ==========================================================================
    // Cleanup Tests
    // ==========================================================================

    @Test
    fun `destroy cleans up resources properly`() = runTest {
        // When
        intentEngine.destroy()
        
        // Then - should not crash
        // New commands should still work (engine can be recreated)
        every { screenTool.execute(any()) } returns ChotuResponse.ActionCompleted("After destroy", 1)
        val newEngine = IntentEngine(
            eventBus = eventBus,
            memorySystem = memorySystem,
            screenTool = screenTool,
            memoryTool = memoryTool,
            systemTool = systemTool
        )
        val result = newEngine.processIntent("back")
        assertTrue(result is ChotuResponse.ActionCompleted)
    }
}
