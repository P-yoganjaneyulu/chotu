package com.chotu.agent.session

import com.chotu.agent.model.AgentMessage
import com.chotu.agent.model.MessageRole
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Manages per-session conversation history.
 * Each wake word trigger creates a new session (Google Assistant style).
 */
@Singleton
class SessionManager @Inject constructor() {
    
    companion object {
        private const val MAX_TURNS = 6 // Keep last 6 conversation turns
        private const val MAX_TOTAL_MESSAGES = 20 // Hard limit on total messages per session
        private const val MAX_SESSIONS = 20 // Maximum number of old sessions to keep in memory
    }
    
    @Volatile private var currentSessionId: String? = null
    private val sessions = mutableMapOf<String, MutableList<AgentMessage>>()
    private val sessionTimestamps = mutableMapOf<String, Long>()
    private val sessionLock = Mutex()
    
    // System prompt for Chotu persona
    private val systemPrompt = """
        You are Chotu, an AI assistant that runs on Android phones.
        
        YOUR CAPABILITIES:
        - You can control the phone: open apps, tap buttons, type text, scroll, swipe
        - You can access contacts, call people, send SMS messages
        - You can set alarms, reminders, and timers
        - You can search the web for information
        - You can check weather, calculate things, and look up information
        - You use Shizuku (a privileged execution framework) to perform actions on the phone
        
        RESPONSE STYLE:
        - Respond in 1-2 short sentences. You will be speaking out loud.
        - Never use markdown, lists, or formatting in responses.
        - Be helpful and direct. If you can do something, just do it.
        - If you cannot do something, explain why briefly and suggest an alternative.
        
        TOOL USAGE:
        - Use tools when available to give accurate answers.
        - If a tool fails, tell the user simply and offer an alternative.
        
        CONVERSATION:
        - Remember what the user said earlier in this conversation.
        - If the user refers to something from earlier, use the conversation history to understand.
    """.trimIndent()
    
    /**
     * Start a new session, clearing previous history.
     */
    suspend fun startSession(): String = sessionLock.withLock {
        // Clear any existing current session first to prevent orphans
        currentSessionId?.let { existingId ->
            sessions.remove(existingId)
            sessionTimestamps.remove(existingId)
        }

        val sessionId = UUID.randomUUID().toString()
        currentSessionId = sessionId
        sessionTimestamps[sessionId] = System.currentTimeMillis()
        sessions[sessionId] = mutableListOf(
            AgentMessage(role = MessageRole.system, content = systemPrompt)
        )
        sessionId
    }
    
    /**
     * Get current session ID.
     */
    fun getCurrentSessionId(): String? = currentSessionId
    
    /**
     * Get messages for current session.
     */
    suspend fun getMessages(): List<AgentMessage> = sessionLock.withLock {
        currentSessionId?.let { sessions[it] } ?: emptyList()
    }
    
    /**
     * Add a user message to current session.
     */
    suspend fun addUserMessage(text: String) = sessionLock.withLock {
        currentSessionId?.let { sessionId ->
            sessions.getOrPut(sessionId) { mutableListOf() }
                .add(AgentMessage(role = MessageRole.user, content = text))
            trimHistory(sessionId)
        }
    }
    
    /**
     * Add assistant message (LLM response) to current session.
     */
    suspend fun addAssistantMessage(content: String) = sessionLock.withLock {
        currentSessionId?.let { sessionId ->
            sessions.getOrPut(sessionId) { mutableListOf() }
                .add(AgentMessage(role = MessageRole.assistant, content = content))
            trimHistory(sessionId)
        }
    }
    
    /**
     * Add assistant message with tool calls.
     */
    suspend fun addAssistantMessage(content: String, toolCalls: List<com.chotu.agent.model.ToolCall>) = sessionLock.withLock {
        currentSessionId?.let { sessionId ->
            sessions.getOrPut(sessionId) { mutableListOf() }
                .add(AgentMessage(
                    role = MessageRole.assistant,
                    content = content,
                    toolCalls = toolCalls
                ))
            trimHistory(sessionId)
        }
    }
    
    /**
     * Add tool result message to current session.
     */
    suspend fun addToolMessage(callId: String, content: String) = sessionLock.withLock {
        currentSessionId?.let { sessionId ->
            sessions.getOrPut(sessionId) { mutableListOf() }
                .add(AgentMessage(
                    role = MessageRole.tool,
                    content = content,
                    toolCallId = callId
                ))
            trimHistory(sessionId)
        }
    }
    
    /**
     * Clear current session.
     */
    fun clearSession() {
        currentSessionId?.let {
            sessions.remove(it)
            sessionTimestamps.remove(it)
        }
        currentSessionId = null
        // Also clean up old sessions if we have too many
        cleanupOldSessions()
    }
    
    /**
     * Clean up old sessions when memory limit is reached.
     */
    private fun cleanupOldSessions() {
        if (sessions.size > MAX_SESSIONS) {
            // Remove oldest sessions, keeping the current one if it exists
            val sessionsToRemove = sessions.keys
                .filter { it != currentSessionId }
                .sortedBy { sessionTimestamps[it] ?: 0L }
                .take(sessions.size - MAX_SESSIONS)

            sessionsToRemove.forEach {
                sessions.remove(it)
                sessionTimestamps.remove(it)
            }
        }
    }
    
    /**
     * Trim history to max turns and total messages.
     */
    private fun trimHistory(sessionId: String) {
        sessions[sessionId]?.let { messages ->
            // Hard limit on total messages
            when {
                messages.size > MAX_TOTAL_MESSAGES -> {
                    val systemMessages = messages.filter { it.role == MessageRole.system }
                    val otherMessages = messages.filter { it.role != MessageRole.system }
                        .takeLast(MAX_TOTAL_MESSAGES - systemMessages.size)
                    messages.clear()
                    messages.addAll(systemMessages + otherMessages)
                }
                messages.size > MAX_TURNS + 1 -> {
                    val systemMessages = messages.filter { it.role == MessageRole.system }
                    val otherMessages = messages.filter { it.role != MessageRole.system }
                        .takeLast(MAX_TURNS)
                    messages.clear()
                    messages.addAll(systemMessages + otherMessages)
                }
                else -> {
                    // No trimming needed
                }
            }
        }
    }
}
