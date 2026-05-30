package com.chotu.core.macro

import com.chotu.BaseCoroutinesTest
import com.chotu.core.eventbus.EventBus
import com.chotu.macro.domain.model.ActionType
import com.chotu.macro.domain.model.Macro
import com.chotu.macro.domain.model.MacroStep
import com.chotu.macro.playback.GestureExecutor
import com.chotu.macro.playback.PlaybackOptions
import com.chotu.macro.playback.PlaybackResult
import com.chotu.macro.playback.PlaybackState
import com.chotu.macro.service.MacroRecorder
import com.chotu.macro.service.RecordingState
import com.chotu.macro.service.RecordingEvent
import com.chotu.macro.service.SensitiveDataFilter
import com.chotu.macro.playback.MacroPlayer
import com.chotu.macro.data.repository.MacroRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for Macro recording and playback functionality.
 * Tests MacroRecorder and MacroPlayer components.
 */
class MacroTest : BaseCoroutinesTest() {

    // ==========================================================================
    // MacroRecorder Tests
    // ==========================================================================

    private lateinit var macroRecorder: MacroRecorder
    private lateinit var macroRepository: MacroRepository
    private lateinit var sensitiveDataFilter: SensitiveDataFilter

    @Before
    fun setupRecorder() {
        macroRepository = mockk(relaxed = true)
        sensitiveDataFilter = mockk(relaxed = true)
        every { sensitiveDataFilter.isSensitiveField(any()) } returns false
        macroRecorder = MacroRecorder(macroRepository, sensitiveDataFilter)
    }

    @Test
    fun `recording starts successfully`() {
        // When we start recording
        macroRecorder.startRecording("Test Macro")
        
        // Then state should be RECORDING
        val state = macroRecorder.state.value
        assertEquals(RecordingState.Status.RECORDING, state.status)
        assertEquals("Test Macro", state.macroName)
        assertEquals(0, state.stepCount)
    }

    @Test
    fun `recording starts with auto-generated name when not provided`() {
        // When we start recording without a name
        macroRecorder.startRecording()
        
        // Then state should have auto-generated name
        val state = macroRecorder.state.value
        assertEquals(RecordingState.Status.RECORDING, state.status)
        assertNotNull(state.macroName)
        assertTrue(state.macroName!!.startsWith("Macro "))
    }

    @Test
    fun `recording generates unique macro ID`() {
        macroRecorder.startRecording("First")
        val firstId = macroRecorder.state.value.macroId
        assertNotNull(firstId)
        
        macroRecorder.startRecording("Second")
        val secondId = macroRecorder.state.value.macroId
        assertNotNull(secondId)
        
        // IDs should be different
        assertTrue(firstId != secondId)
    }

    @Test
    fun `recording can be stopped`() {
        macroRecorder.startRecording("Test")
        assertTrue(macroRecorder.isRecording())
        
        // Stop recording
        val steps = macroRecorder.stopRecording()
        
        // Should return empty list initially
        assertTrue(steps.isEmpty())
        
        // State should be STOPPED
        val state = macroRecorder.state.value
        assertEquals(RecordingState.Status.STOPPED, state.status)
        
        // isRecording should return false
        assertFalse(macroRecorder.isRecording())
    }

    @Test
    fun `recording can be paused and resumed`() {
        macroRecorder.startRecording("Test")
        
        // Pause
        macroRecorder.pauseRecording()
        assertEquals(RecordingState.Status.PAUSED, macroRecorder.state.value.status)
        assertTrue(macroRecorder.isRecording()) // Still recording, just paused
        
        // Resume
        macroRecorder.resumeRecording()
        assertEquals(RecordingState.Status.RECORDING, macroRecorder.state.value.status)
    }

    @Test
    fun `recording discard clears state`() {
        macroRecorder.startRecording("Test")
        macroRecorder.stopRecording()
        
        // Discard
        macroRecorder.discardRecording()
        
        val state = macroRecorder.state.value
        assertEquals(RecordingState.Status.IDLE, state.status)
        assertNull(state.macroName)
        assertEquals(0, state.stepCount)
    }

    @Test
    fun `recording without service sets error state`() {
        // Don't attach service - it should fail
        val recorder = MacroRecorder(mockk(relaxed = true), mockk(relaxed = true))
        
        // Start should fail
        recorder.startRecording("Test")
        
        val state = recorder.state.value
        assertEquals(RecordingState.Status.ERROR, state.status)
        assertNotNull(state.error)
    }

    @Test
    fun `isRecording returns correct state`() {
        assertFalse(macroRecorder.isRecording())
        
        macroRecorder.startRecording("Test")
        assertTrue(macroRecorder.isRecording())
        
        macroRecorder.stopRecording()
        assertFalse(macroRecorder.isRecording())
        
        macroRecorder.startRecording("Test2")
        assertTrue(macroRecorder.isRecording())
        
        macroRecorder.discardRecording()
        assertFalse(macroRecorder.isRecording())
    }

    @Test
    fun `recording emits RecordingStarted event`() = runTest {
        val receivedEvents = mutableListOf<RecordingEvent>()
        
        launch {
            macroRecorder.events.collect { receivedEvents.add(it) }
        }
        
        macroRecorder.startRecording("Test")
        advanceUntilIdle()
        
        assertTrue(receivedEvents.any { it is RecordingEvent.RecordingStarted })
    }

    @Test
    fun `recording emits RecordingStopped event`() = runTest {
        val receivedEvents = mutableListOf<RecordingEvent>()
        
        launch {
            macroRecorder.events.collect { receivedEvents.add(it) }
        }
        
        macroRecorder.startRecording("Test")
        macroRecorder.stopRecording()
        advanceUntilIdle()
        
        assertTrue(receivedEvents.any { it is RecordingEvent.RecordingStopped })
    }

    // ==========================================================================
    // MacroPlayback Tests
    // ==========================================================================

    private lateinit var macroPlayer: MacroPlayer
    private lateinit var mockRepository: MacroRepository
    private lateinit var mockGestureExecutor: GestureExecutor

    @Before
    fun setupPlayer() {
        mockRepository = mockk(relaxed = true)
        mockGestureExecutor = mockk(relaxed = true)
        every { mockGestureExecutor.executeStep(any(), any()) } returns 
            GestureExecutor.StepExecutionResult.Success
        
        macroPlayer = MacroPlayer(mockRepository, mockGestureExecutor)
    }

    @Test
    fun `playback starts with valid macro`() = runTest {
        val macro = createTestMacro("Test", listOf(
            createTestStep(0, ActionType.TAP, 100, 200),
            createTestStep(1, ActionType.TAP, 150, 250)
        ))
        
        val result = macroPlayer.play(macro)
        
        // Result should indicate started (not necessarily completed yet)
        assertEquals(2, result.totalSteps)
        assertEquals(macro, result.macro)
        
        // State should be PLAYING
        val state = macroPlayer.state.value
        assertEquals(PlaybackState.Status.PLAYING, state.status)
        assertEquals(macro, state.currentMacro)
        assertEquals(2, state.totalSteps)
    }

    @Test
    fun `playback executes all steps`() = runTest {
        val steps = listOf(
            createTestStep(0, ActionType.TAP, 100, 100),
            createTestStep(1, ActionType.TAP, 200, 200),
            createTestStep(2, ActionType.TAP, 300, 300)
        )
        val macro = createTestMacro("Three Steps", steps)
        
        every { mockGestureExecutor.executeStep(any(), any()) } returns 
            GestureExecutor.StepExecutionResult.Success
        
        val result = macroPlayer.play(macro)
        
        // Verify all steps were executed
        verify(exactly = 3) { 
            mockGestureExecutor.executeStep(any(), any()) 
        }
    }

    @Test
    fun `playback stops successfully`() {
        val macro = createTestMacro("Test", listOf(
            createTestStep(0, ActionType.TAP, 100, 100)
        ))
        
        every { mockGestureExecutor.executeStep(any(), any()) } returns 
            GestureExecutor.StepExecutionResult.Success
        
        // Start playback
        runTest {
            macroPlayer.play(macro)
        }
        
        // Stop playback
        macroPlayer.stop()
        
        val state = macroPlayer.state.value
        assertEquals(PlaybackState.Status.IDLE, state.status)
        assertNull(state.currentMacro)
    }

    @Test
    fun `playback with empty macro returns error`() = runTest {
        val emptyMacro = createTestMacro("Empty", emptyList())
        
        val result = macroPlayer.play(emptyMacro)
        
        assertFalse(result.success)
        assertEquals(0, result.totalSteps)
        assertNotNull(result.error)
    }

    @Test
    fun `playback handles step failure with continueOnError`() = runTest {
        val steps = listOf(
            createTestStep(0, ActionType.TAP, 100, 100),
            createTestStep(1, ActionType.TAP, 200, 200),
            createTestStep(2, ActionType.TAP, 300, 300)
        )
        val macro = createTestMacro("With Errors", steps)
        
        // First and third succeed, second fails
        every { mockGestureExecutor.executeStep(match { it.stepIndex == 0 }, any()) } returns 
            GestureExecutor.StepExecutionResult.Success
        every { mockGestureExecutor.executeStep(match { it.stepIndex == 1 }, any()) } returns 
            GestureExecutor.StepExecutionResult.NotFound
        every { mockGestureExecutor.executeStep(match { it.stepIndex == 2 }, any()) } returns 
            GestureExecutor.StepExecutionResult.Success
        
        val options = PlaybackOptions(continueOnError = true)
        val result = macroPlayer.play(macro, options)
        
        // Should continue despite error
        assertTrue(result.success)
        assertEquals(3, result.completedSteps)
    }

    @Test
    fun `playback respects speed option`() = runTest {
        val macro = createTestMacro("Speed Test", listOf(
            createTestStep(0, ActionType.WAIT, delayBeforeMs = 100)
        ))
        
        every { mockGestureExecutor.executeStep(any(), any()) } returns 
            GestureExecutor.StepExecutionResult.Success
        
        val fastOptions = PlaybackOptions(speed = 2.0f)
        macroPlayer.play(macro, fastOptions)
        
        // Verify options were passed
        verify { mockGestureExecutor.executeStep(any(), fastOptions) }
    }

    @Test
    fun `playback emits playback events`() = runTest {
        val receivedEvents = mutableListOf<Any>()
        
        launch {
            macroPlayer.events.collect { receivedEvents.add(it) }
        }
        
        val macro = createTestMacro("Events Test", listOf(
            createTestStep(0, ActionType.TAP, 100, 100)
        ))
        
        every { mockGestureExecutor.executeStep(any(), any()) } returns 
            GestureExecutor.StepExecutionResult.Success
        
        macroPlayer.play(macro)
        advanceUntilIdle()
        
        // Should have started and completed events
        assertTrue(receivedEvents.isNotEmpty())
    }

    // ==========================================================================
    // Macro Repository Tests
    // ==========================================================================

    @Test
    fun `MacroRepository generates unique IDs`() {
        val id1 = MacroRepository.generateMacroId()
        val id2 = MacroRepository.generateMacroId()
        
        assertNotNull(id1)
        assertNotNull(id2)
        assertTrue(id1 != id2)
        assertEquals(36, id1.length) // UUID format
    }

    @Test
    fun `Macro model calculates step count correctly`() {
        val macro = createTestMacro("Test", listOf(
            createTestStep(0, ActionType.TAP),
            createTestStep(1, ActionType.TYPE),
            createTestStep(2, ActionType.SCROLL)
        ))
        
        assertEquals(3, macro.stepCount)
        assertFalse(macro.isEmpty())
        assertTrue(macro.isNotEmpty())
    }

    @Test
    fun `Macro model calculates duration correctly`() {
        val macro = createTestMacro("Duration Test", listOf(
            createTestStep(0, ActionType.TAP, delayBeforeMs = 100),
            createTestStep(1, ActionType.WAIT, duration = 500),
            createTestStep(2, ActionType.TAP, delayBeforeMs = 200)
        ))
        
        // Duration = sum of delays + durations
        assertEquals(800L, macro.estimatedDurationMs)
    }

    @Test
    fun `Macro addStep creates new macro with step`() {
        val original = createTestMacro("Original", listOf(
            createTestStep(0, ActionType.TAP)
        ))
        
        val newStep = createTestStep(1, ActionType.TYPE)
        val updated = original.addStep(newStep)
        
        assertEquals(1, original.stepCount)
        assertEquals(2, updated.stepCount)
        assertEquals(newStep, updated.steps[1])
    }

    @Test
    fun `Macro removeStep removes step at index`() {
        val macro = createTestMacro("Remove Test", listOf(
            createTestStep(0, ActionType.TAP),
            createTestStep(1, ActionType.SCROLL),
            createTestStep(2, ActionType.HOME)
        ))
        
        val updated = macro.removeStep(1)
        
        assertEquals(3, macro.stepCount)
        assertEquals(2, updated.stepCount)
        assertEquals(ActionType.TAP, updated.steps[0].actionType)
        assertEquals(ActionType.HOME, updated.steps[1].actionType)
    }

    @Test
    fun `Macro getStep returns step at index`() {
        val macro = createTestMacro("Get Test", listOf(
            createTestStep(0, ActionType.TAP),
            createTestStep(1, ActionType.BACK)
        ))
        
        assertEquals(ActionType.TAP, macro.getStep(0)?.actionType)
        assertEquals(ActionType.BACK, macro.getStep(1)?.actionType)
        assertNull(macro.getStep(5)) // Out of bounds
    }

    // ==========================================================================
    // Guard Check Tests
    // ==========================================================================

    @Test
    fun `empty macro is detected correctly`() {
        val emptyMacro = createTestMacro("Empty", emptyList())
        val nonEmptyMacro = createTestMacro("Not Empty", listOf(
            createTestStep(0, ActionType.TAP)
        ))
        
        assertTrue(emptyMacro.isEmpty())
        assertFalse(nonEmptyMacro.isEmpty())
    }

    @Test
    fun `Macro toSummaryString formats correctly`() {
        val macro = createTestMacro("Test Macro", listOf(
            createTestStep(0, ActionType.TAP),
            createTestStep(1, ActionType.SCROLL)
        ))
        
        val summary = macro.toSummaryString()
        assertTrue(summary.contains("Test Macro"))
        assertTrue(summary.contains("2"))
        assertTrue(summary.contains("steps"))
    }

    // ==========================================================================
    // Test Helpers
    // ==========================================================================

    private fun createTestMacro(
        name: String,
        steps: List<MacroStep>
    ): Macro = Macro(
        id = MacroRepository.generateMacroId(),
        name = name,
        description = "Test macro",
        createdAt = System.currentTimeMillis(),
        updatedAt = System.currentTimeMillis(),
        steps = steps
    )

    private fun createTestStep(
        index: Int,
        actionType: ActionType,
        x: Int = 100,
        y: Int = 100,
        delayBeforeMs: Long = 0,
        duration: Long? = null
    ): MacroStep = MacroStep(
        id = index.toLong(),
        macroId = "test-macro",
        stepIndex = index,
        actionType = actionType,
        targetDescription = "Test element $index",
        targetPackage = "com.example.app",
        x = x,
        y = y,
        delayBeforeMs = delayBeforeMs,
        duration = duration
    )
}
