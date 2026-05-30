package com.chotu.agent

import android.util.Log
import com.chotu.agent.executor.ToolExecutor
import com.chotu.agent.index.ToolSearchIndex
import com.chotu.agent.model.ToolResult
import com.chotu.agent.session.SessionManager
import com.chotu.core.response.ChotuResponse
import com.chotu.voice.PreferencesManager
import com.chotu.voice.VoiceManager
import com.chotu.voice.VoiceState
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "ChotuAgentLoop"

@Singleton
class ChotuAgentLoop @Inject constructor(
    private val groqClient: GroqLlmClient,
    private val toolSearchIndex: ToolSearchIndex,
    private val toolExecutor: ToolExecutor,
    private val sessionManager: SessionManager,
    private val voiceManager: VoiceManager,
    private val preferencesManager: PreferencesManager
) {
    companion object {
        private const val MAX_ITERATIONS = 8
        private const val MAX_TOOLS_PER_CALL = 5
    }
    
    private val _state = MutableStateFlow(AgentState.IDLE)
    val state: StateFlow<AgentState> = _state.asStateFlow()
    
    @Volatile private var isInterrupted = false

    /**
     * Process a user query through the LLM agent loop.
     * Session is managed externally - this method assumes a session is already active.
     */
    suspend fun process(query: String): ChotuResponse = withContext(Dispatchers.IO) {
        _state.value = AgentState.PROCESSING
        isInterrupted = false
        
        Log.d(TAG, "=== Agent Loop Start ===")
        Log.d(TAG, "Query: $query")
        
        try {
            // Add user message to existing session (session is managed by ViewModel)
            sessionManager.addUserMessage(query)
            
            // Search for relevant tools
            val tools = toolSearchIndex.search(query, limit = MAX_TOOLS_PER_CALL)
            Log.d(TAG, "Found ${tools.size} relevant tools")
            
            // Execute agent loop
            var iterations = 0
            var lastResponse: String? = null
            
            while (iterations < MAX_ITERATIONS) {
                iterations++
                
                // Check if coroutine is still active - prevents hanging on cancellation
                coroutineContext.ensureActive()
                
                if (isInterrupted) {
                    Log.d(TAG, "Agent loop interrupted at iteration $iterations")
                    _state.value = AgentState.IDLE
                    return@withContext ChotuResponse.Error(
                        message = "Processing interrupted.",
                        recoverable = true
                    )
                }
                
                val apiKey = preferencesManager.getGroqLlmApiKey()
                Log.d(TAG, "Iteration $iterations: API key present: ${apiKey.isNotBlank()}")
                
                if (apiKey.isBlank()) {
                    _state.value = AgentState.IDLE
                    Log.w(TAG, "Groq API key not configured")
                    return@withContext ChotuResponse.Error(
                        message = "Groq API key not configured. Please go to Account > Settings to add your API key.",
                        recoverable = true
                    )
                }
                
                val messages = sessionManager.getMessages()
                Log.d(TAG, "Sending ${messages.size} messages to LLM")
                
                val response = groqClient.chat(apiKey, messages, tools)
                Log.d(TAG, "LLM response type: ${response::class.simpleName}")
                
                when (response) {
                    is LlmResponse.Success -> {
                        lastResponse = response.content
                        sessionManager.addAssistantMessage(response.content)
                        Log.d(TAG, "Got success response, length: ${response.content.length}")
                        break
                    }
                    is LlmResponse.ToolCalls -> {
                        Log.d(TAG, "Got ${response.toolCalls.size} tool calls")
                        sessionManager.addAssistantMessage("", response.toolCalls)
                        
                        // Execute tool calls
                        val results = response.toolCalls.map { toolCall ->
                            try {
                                toolExecutor.execute(toolCall)
                            } catch (e: Exception) {
                                Log.e(TAG, "Tool execution failed for ${toolCall.id}", e)
                                ToolResult(callId = toolCall.id, success = false, error = e.message ?: "Tool execution failed")
                            }
                        }
                        
                        // Add results to session
                        results.forEach { result ->
                            Log.d(TAG, "Tool ${result.callId}: ${if (result.success) "success" else "failed"} - ${if (result.success) result.result else result.error}")
                            val content = if (result.success) {
                                result.result ?: "Done"
                            } else {
                                "Error: ${result.error}"
                            }
                            sessionManager.addToolMessage(result.callId, content)
                        }
                    }
                    is LlmResponse.Error -> {
                        Log.w(TAG, "LLM error: ${response.message}")
                        _state.value = AgentState.IDLE
                        return@withContext ChotuResponse.Error(
                            message = getUserFriendlyError(response.message),
                            recoverable = true
                        )
                    }
                }
            }
            
            _state.value = AgentState.IDLE
            Log.d(TAG, "Agent loop completed successfully")
            
            lastResponse?.let {
                ChotuResponse.Answer(text = it, language = "en")
            } ?: ChotuResponse.Error(
                message = "I couldn't process that. Please try again.",
                recoverable = true
            )
            
        } catch (e: Exception) {
            Log.e(TAG, "Agent loop failed", e)
            _state.value = AgentState.IDLE
            
            ChotuResponse.Error(
                message = getUserFriendlyError(e.message ?: ""),
                recoverable = true
            )
        }
    }
    
    private fun getUserFriendlyError(message: String): String = when {
        message.contains("timeout", ignoreCase = true) ||
        message.contains("timed out", ignoreCase = true) -> "Request timed out. Please try again."
        message.contains("network", ignoreCase = true) ||
        message.contains("connection", ignoreCase = true) -> "No internet connection. Please check your network."
        else -> "I couldn't process that. Please try again."
    }

    /**
     * Interrupt current processing.
     * Does NOT clear session - session persists for conversation continuity.
     */
    fun interrupt() {
        isInterrupted = true
        _state.value = AgentState.IDLE
    }
    
    /**
     * Check if agent is currently processing.
     */
    fun isProcessing(): Boolean = _state.value == AgentState.PROCESSING
    
    /**
     * Clear the current session. Call this when user starts a new chat.
     */
    suspend fun clearSession() {
        sessionManager.clearSession()
    }
    
    /**
     * Start a new session. Call this when user enters chat screen.
     */
    suspend fun startSession(): String {
        return sessionManager.startSession()
    }
}

enum class AgentState {
    IDLE,
    PROCESSING
}
