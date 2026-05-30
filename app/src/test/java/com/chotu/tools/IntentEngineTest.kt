package com.chotu.tools

import com.chotu.BaseCoroutinesTest
import com.chotu.core.eventbus.EventBus
import com.chotu.core.memory.EpisodicDbResult
import com.chotu.core.memory.EpisodicMemory
import com.chotu.core.memory.MemorySystem
import com.chotu.core.memory.TaskHistoryEntity
import com.chotu.core.response.ChotuResponse
import com.chotu.core.response.RiskLevel
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for IntentEngine.
 * Tests intent parsing, risk assessment, and shell injection prevention.
 */
class IntentEngineTest : BaseCoroutinesTest() {

    private lateinit var intentEngine: IntentEngine
    private lateinit var eventBus: EventBus
    private lateinit var memorySystem: MemorySystem
    private lateinit var screenTool: ScreenTool
    private lateinit var memoryTool: MemoryTool
    private lateinit var systemTool: SystemTool

    @Before
    override fun setUp() {
        super.setUp()
        
        eventBus = mockk(relaxed = true)
        memorySystem = mockk(relaxed = true)
        screenTool = mockk(relaxed = true)
        memoryTool = mockk(relaxed = true)
        systemTool = mockk(relaxed = true)
        
        intentEngine = IntentEngine(
            eventBus = eventBus,
            memorySystem = memorySystem,
            screenTool = screenTool,
            memoryTool = memoryTool,
            systemTool = systemTool
        )
    }

    // ==========================================================================
    // Intent Parsing Tests
    // ==========================================================================

    @Test
    fun `parseIntent recognizes open command`() = runTest {
        val result = intentEngine.parseIntent("open WhatsApp")
        
        assertEquals(IntentType.ACTION, result.type)
        assertEquals("open_app", result.action)
        assertEquals("WhatsApp", result.target)
    }

    @Test
    fun `parseIntent recognizes launch command`() = runTest {
        val result = intentEngine.parseIntent("launch settings")
        
        assertEquals(IntentType.ACTION, result.type)
        assertEquals("open_app", result.action)
        assertEquals("settings", result.target)
    }

    @Test
    fun `parseIntent recognizes tap command`() = runTest {
        val result = intentEngine.parseIntent("tap login button")
        
        assertEquals(IntentType.ACTION, result.type)
        assertEquals("tap", result.action)
        assertEquals("login button", result.target)
    }

    @Test
    fun `parseIntent recognizes click command`() = runTest {
        val result = intentEngine.parseIntent("click submit")
        
        assertEquals(IntentType.ACTION, result.type)
        assertEquals("tap", result.action)
        assertEquals("submit", result.target)
    }

    @Test
    fun `parseIntent recognizes back command`() = runTest {
        val result = intentEngine.parseIntent("back")
        
        assertEquals(IntentType.ACTION, result.type)
        assertEquals("back", result.action)
    }

    @Test
    fun `parseIntent recognizes go back command`() = runTest {
        val result = intentEngine.parseIntent("go back")
        
        assertEquals(IntentType.ACTION, result.type)
        assertEquals("back", result.action)
    }

    @Test
    fun `parseIntent recognizes home command`() = runTest {
        val result = intentEngine.parseIntent("home")
        
        assertEquals(IntentType.ACTION, result.type)
        assertEquals("home", result.action)
    }

    @Test
    fun `parseIntent recognizes type command`() = runTest {
        val result = intentEngine.parseIntent("type hello world")
        
        assertEquals(IntentType.ACTION, result.type)
        assertEquals("type", result.action)
        assertEquals("hello world", result.text)
    }

    @Test
    fun `parseIntent recognizes enter command`() = runTest {
        val result = intentEngine.parseIntent("enter user123")
        
        assertEquals(IntentType.ACTION, result.type)
        assertEquals("type", result.action)
        assertEquals("user123", result.text)
    }

    @Test
    fun `parseIntent recognizes screenshot command`() = runTest {
        val result = intentEngine.parseIntent("take screenshot")
        
        assertEquals(IntentType.ACTION, result.type)
        assertEquals("screenshot", result.action)
    }

    @Test
    fun `parseIntent recognizes search command`() = runTest {
        val result = intentEngine.parseIntent("search for pizza")
        
        assertEquals(IntentType.QUERY, result.type)
        assertEquals("search", result.action)
        assertEquals("pizza", result.target)
    }

    @Test
    fun `parseIntent recognizes what is question`() = runTest {
        val result = intentEngine.parseIntent("what is the weather")
        
        assertEquals(IntentType.ASK, result.type)
        assertNotNull(result.target)
        assertTrue(result.target!!.contains("what is"))
    }

    @Test
    fun `parseIntent recognizes how to question`() = runTest {
        val result = intentEngine.parseIntent("how to cook rice")
        
        assertEquals(IntentType.ASK, result.type)
        assertNotNull(result.target)
        assertTrue(result.target!!.contains("how to"))
    }

    @Test
    fun `parseIntent recognizes question mark`() = runTest {
        val result = intentEngine.parseIntent("Where is the nearest hospital?")
        
        assertEquals(IntentType.ASK, result.type)
    }

    @Test
    fun `parseIntent recognizes remember command`() = runTest {
        val result = intentEngine.parseIntent("remember my PIN is 1234")
        
        assertEquals(IntentType.QUERY, result.type)
        assertEquals("remember", result.action)
        assertNotNull(result.text)
        assertTrue(result.text!!.contains("1234"))
    }

    @Test
    fun `parseIntent handles unknown command with task recall`() = runTest {
        // Setup mock to return a matching task
        val mockTask = TaskHistoryEntity(
            taskId = "task-1",
            goal = "Send message to John",
            success = true,
            stepsExecuted = 3,
            durationMs = 5000
        )
        
        every { memorySystem.episodic.getRecentTasks() } returns EpisodicDbResult.Success(listOf(mockTask))
        
        val result = intentEngine.parseIntent("Send message to John")
        
        assertEquals(IntentType.ACTION, result.type)
        assertEquals("recall_task", result.action)
        assertEquals("Send message to John", result.target)
    }

    // ==========================================================================
    // Risk Assessment Tests
    // ==========================================================================

    @Test
    fun `assessRisk returns HIGH for opening settings`() {
        val intent = ParsedIntent(IntentType.ACTION, "open_app", "settings")
        
        val risk = intentEngine.assessRisk(intent)
        
        assertEquals(RiskLevel.HIGH, risk)
    }

    @Test
    fun `assessRisk returns HIGH for opening password app`() {
        val intent = ParsedIntent(IntentType.ACTION, "open_app", "password manager")
        
        val risk = intentEngine.assessRisk(intent)
        
        assertEquals(RiskLevel.HIGH, risk)
    }

    @Test
    fun `assessRisk returns HIGH for opening bank app`() {
        val intent = ParsedIntent(IntentType.ACTION, "open_app", "SBI Banking")
        
        val risk = intentEngine.assessRisk(intent)
        
        assertEquals(RiskLevel.HIGH, risk)
    }

    @Test
    fun `assessRisk returns HIGH for opening payment app`() {
        val intent = ParsedIntent(IntentType.ACTION, "open_app", "PhonePe payment")
        
        val risk = intentEngine.assessRisk(intent)
        
        assertEquals(RiskLevel.HIGH, risk)
    }

    @Test
    fun `assessRisk returns HIGH for opening credential app`() {
        val intent = ParsedIntent(IntentType.ACTION, "open_app", "credential vault")
        
        val risk = intentEngine.assessRisk(intent)
        
        assertEquals(RiskLevel.HIGH, risk)
    }

    @Test
    fun `assessRisk returns MEDIUM for open app action`() {
        val intent = ParsedIntent(IntentType.ACTION, "open_app", "WhatsApp")
        
        val risk = intentEngine.assessRisk(intent)
        
        assertEquals(RiskLevel.MEDIUM, risk)
    }

    @Test
    fun `assessRisk returns MEDIUM for type action`() {
        val intent = ParsedIntent(IntentType.ACTION, "type", text = "some text")
        
        val risk = intentEngine.assessRisk(intent)
        
        assertEquals(RiskLevel.MEDIUM, risk)
    }

    @Test
    fun `assessRisk returns LOW for non-sensitive actions`() {
        val intent = ParsedIntent(IntentType.ACTION, "back")
        
        val risk = intentEngine.assessRisk(intent)
        
        assertEquals(RiskLevel.LOW, risk)
    }

    @Test
    fun `assessRisk returns LOW for home action`() {
        val intent = ParsedIntent(IntentType.ACTION, "home")
        
        val risk = intentEngine.assessRisk(intent)
        
        assertEquals(RiskLevel.LOW, risk)
    }

    @Test
    fun `assessRisk returns LOW for screenshot action`() {
        val intent = ParsedIntent(IntentType.ACTION, "screenshot")
        
        val risk = intentEngine.assessRisk(intent)
        
        assertEquals(RiskLevel.LOW, risk)
    }

    // ==========================================================================
    // Input Sanitization Tests (Shell Injection Prevention)
    // ==========================================================================

    @Test
    fun `sanitizeInput blocks shell metacharacter semicolon`() {
        val result = intentEngine.sanitizeInput("test;rm -rf /")
        
        assertNotNull(result)
        assertFalse(result!!.contains(";"))
        assertFalse(result.contains("rm"))
    }

    @Test
    fun `sanitizeInput blocks shell metacharacter ampersand`() {
        val result = intentEngine.sanitizeInput("test & echo hack")
        
        assertNotNull(result)
        assertFalse(result!!.contains("&"))
    }

    @Test
    fun `sanitizeInput blocks shell metacharacter pipe`() {
        val result = intentEngine.sanitizeInput("test | cat /etc/passwd")
        
        assertNotNull(result)
        assertFalse(result!!.contains("|"))
    }

    @Test
    fun `sanitizeInput blocks shell metacharacter dollar`() {
        val result = intentEngine.sanitizeInput("test \$HOME")
        
        assertNotNull(result)
        assertFalse(result!!.contains("\$"))
    }

    @Test
    fun `sanitizeInput blocks backticks`() {
        val result = intentEngine.sanitizeInput("test `whoami`")
        
        assertNotNull(result)
        assertFalse(result!!.contains("`"))
    }

    @Test
    fun `sanitizeInput blocks backslash`() {
        val result = intentEngine.sanitizeInput("test\\ncommand")
        
        assertNotNull(result)
        assertFalse(result!!.contains("\\"))
    }

    @Test
    fun `sanitizeInput blocks single quote`() {
        val result = intentEngine.sanitizeInput("test' OR '1'='1")
        
        assertNotNull(result)
        assertFalse(result!!.contains("'"))
    }

    @Test
    fun `sanitizeInput blocks double quote`() {
        val result = intentEngine.sanitizeInput("test\"; DROP TABLE")
        
        assertNotNull(result)
        assertFalse(result!!.contains("\""))
    }

    @Test
    fun `sanitizeInput replaces dangerous chars with underscore`() {
        val result = intentEngine.sanitizeInput("a;b|c`$")
        
        assertNotNull(result)
        assertTrue(result!!.contains("_"))
        // Should not contain any of the original dangerous characters
        assertFalse(result.contains(";"))
        assertFalse(result.contains("|"))
        assertFalse(result.contains("`"))
        assertFalse(result.contains("\$"))
    }

    @Test
    fun `sanitizeInput handles null input`() {
        val result = intentEngine.sanitizeInput(null)
        
        assertEquals(null, result)
    }

    @Test
    fun `sanitizeInput handles empty string`() {
        val result = intentEngine.sanitizeInput("")
        
        assertEquals("", result)
    }

    @Test
    fun `sanitizeInput preserves safe characters`() {
        val result = intentEngine.sanitizeInput("Hello World 123")
        
        assertEquals("Hello_World_123", result)
    }

    @Test
    fun `sanitizeInput limits length to 256`() {
        val longInput = "a".repeat(500)
        val result = intentEngine.sanitizeInput(longInput)
        
        assertNotNull(result)
        assertEquals(256, result!!.length)
    }

    @Test
    fun `sanitizeInput handles newlines by replacing with underscore`() {
        val result = intentEngine.sanitizeInput("line1\nline2")
        
        assertNotNull(result)
        assertFalse(result!!.contains("\n"))
    }

    @Test
    fun `sanitizeInput handles carriage return`() {
        val result = intentEngine.sanitizeInput("line1\rline2")
        
        assertNotNull(result)
        assertFalse(result!!.contains("\r"))
    }

    // ==========================================================================
    // Coordinate Parsing Tests
    // ==========================================================================

    @Test
    fun `parseCoordinates parses comma separated`() {
        val result = intentEngine.parseCoordinates("100, 200")
        
        assertNotNull(result)
        assertEquals(100, result!!.first)
        assertEquals(200, result.second)
    }

    @Test
    fun `parseCoordinates parses space separated`() {
        val result = intentEngine.parseCoordinates("150 250")
        
        assertNotNull(result)
        assertEquals(150, result!!.first)
        assertEquals(250, result.second)
    }

    @Test
    fun `parseCoordinates parses with parentheses`() {
        val result = intentEngine.parseCoordinates("(300, 400)")
        
        assertNotNull(result)
        assertEquals(300, result!!.first)
        assertEquals(400, result.second)
    }

    @Test
    fun `parseCoordinates sanitizes dangerous input`() {
        val result = intentEngine.parseCoordinates("100; rm -rf /")
        
        assertNotNull(result)
        assertEquals(100, result!!.first)
        // Second value should be 0 since rm was stripped
        assertEquals(0, result.second)
    }

    @Test
    fun `parseCoordinates handles null input`() {
        val result = intentEngine.parseCoordinates(null)
        
        assertEquals(null, result)
    }

    @Test
    fun `parseCoordinates handles invalid format`() {
        val result = intentEngine.parseCoordinates("not coordinates")
        
        assertEquals(null, result)
    }

    @Test
    fun `parseCoordinates handles single number`() {
        val result = intentEngine.parseCoordinates("100")
        
        assertEquals(null, result)
    }

    @Test
    fun `parseCoordinates handles too many numbers`() {
        val result = intentEngine.parseCoordinates("100, 200, 300")
        
        assertNotNull(result)
        // Should take first two numbers
        assertEquals(100, result!!.first)
        assertEquals(200, result.second)
    }

    // ==========================================================================
    // Process Intent Tests
    // ==========================================================================

    @Test
    fun `processIntent ASK intent returns error directing to LLM`() = runTest {
        // ASK intents now require ChotuAgentLoop for LLM processing
        val result = intentEngine.processIntent("what is the weather")
        
        assertTrue(result is ChotuResponse.Error)
        val error = result as ChotuResponse.Error
        assertTrue(error.message.contains("LLM processing"))
    }

    @Test
    fun `processIntent requests confirmation for HIGH risk action`() = runTest {
        val result = intentEngine.processIntent("open settings")
        
        assertTrue(result is ChotuResponse.ConfirmationRequired)
        val confirmation = result as ChotuResponse.ConfirmationRequired
        assertEquals(RiskLevel.HIGH, confirmation.riskLevel)
    }

    @Test
    fun `processIntent prevents concurrent execution`() = runTest {
        every { screenTool.execute(any()) } coAnswers { 
            kotlinx.coroutines.delay(1000) 
            ChotuResponse.ActionCompleted("done", 1)
        }
        
        // Start first request (a QUERY intent that executes screenTool)
        val first = intentEngine.processIntent("open WhatsApp")
        
        // Second request should fail immediately
        val second = intentEngine.processIntent("open settings")
        
        assertTrue(first is ChotuResponse.ConfirmationRequired || first is ChotuResponse.ActionCompleted)
        assertTrue(second is ChotuResponse.Error)
        assertEquals("Already executing a task", (second as ChotuResponse.Error).message)
    }

    @Test
    fun `processIntent handles CONFIRM intent`() = runTest {
        val result = intentEngine.processIntent("yes")
        
        // Should return error since there's no pending confirmation
        assertTrue(result is ChotuResponse.Error)
    }

    // ==========================================================================
    // Confirm Tests
    // ==========================================================================

    @Test
    fun `confirm with true resolves pending confirmation`() = runTest {
        intentEngine.confirm(true)
        
        // If we reach here without exception, the test passes
        // The actual behavior is tested through processIntent
    }

    @Test
    fun `confirm with false resolves pending confirmation`() = runTest {
        intentEngine.confirm(false)
        
        // If we reach here without exception, the test passes
    }

    // ==========================================================================
    // Stop and Destroy Tests
    // ==========================================================================

    @Test
    fun `stop clears execution state`() = runTest {
        intentEngine.stop()
        
        // After stop, should be able to process new intents
        every { screenTool.execute(any()) } returns ChotuResponse.ActionCompleted("test", 1)
        
        val result = intentEngine.processIntent("back")
        assertTrue(result is ChotuResponse.ActionCompleted)
    }

    @Test
    fun `destroy cleans up resources`() = runTest {
        intentEngine.destroy()
        
        // After destroy, should still handle new intents
        every { screenTool.execute(any()) } returns ChotuResponse.ActionCompleted("test", 1)
        
        val result = intentEngine.processIntent("back")
        // Should not crash
        assertTrue(result is ChotuResponse.ActionCompleted)
    }
}
