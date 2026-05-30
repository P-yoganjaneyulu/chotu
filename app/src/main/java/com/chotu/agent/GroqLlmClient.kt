package com.chotu.agent

import android.util.Log
import com.chotu.agent.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "GroqLlmClient"

@Singleton
class GroqLlmClient @Inject constructor(
    private val okHttpClient: OkHttpClient
) {
    
    companion object {
        private const val BASE_URL = "https://api.groq.com/openai/v1"
        private const val DEFAULT_MODEL = "meta-llama/llama-4-scout-17b-16e-instruct"
        private const val MAX_RETRIES = 3
        private const val INITIAL_DELAY_MS = 1000L
        private const val MAX_DELAY_MS = 10000L
    }

    private var model = DEFAULT_MODEL

    fun setModel(newModel: String) {
        model = newModel
    }
    
    private val json = Json { 
        ignoreUnknownKeys = true
        isLenient = true
    }
    
    /**
     * Send a chat request to Groq with function calling support.
     * Implements retry with exponential backoff for transient failures.
     */
    suspend fun chat(
        apiKey: String,
        messages: List<AgentMessage>,
        tools: List<ToolEntry>? = null,
        temperature: Float = 0.7f
    ): LlmResponse = withContext(Dispatchers.IO) {
        var lastError: Exception? = null
        var delayMs = INITIAL_DELAY_MS
        
        repeat(MAX_RETRIES) { attempt ->
            try {
                val result = executeRequest(apiKey, messages, tools, temperature)
                // Check for empty response
                if (result is LlmResponse.Success && result.content.isBlank()) {
                    Log.w(TAG, "Empty response from LLM on attempt ${attempt + 1}")
                    if (attempt < MAX_RETRIES - 1) {
                        delay(delayMs)
                        delayMs = (delayMs * 2).coerceAtMost(MAX_DELAY_MS)
                        return@repeat
                    }
                    return@withContext LlmResponse.Error("Empty response from AI. Please try again.")
                }
                return@withContext result
            } catch (e: Exception) {
                lastError = e
                Log.w(TAG, "Request failed (attempt ${attempt + 1}/$MAX_RETRIES): ${e.message}")
                
                if (attempt < MAX_RETRIES - 1) {
                    delay(delayMs)
                    delayMs = (delayMs * 2).coerceAtMost(MAX_DELAY_MS)
                }
            }
        }
        
        LlmResponse.Error(lastError?.message ?: "Request failed after $MAX_RETRIES attempts")
    }
    
    /**
     * Execute the actual HTTP request.
     */
    private fun executeRequest(
        apiKey: String,
        messages: List<AgentMessage>,
        tools: List<ToolEntry>?,
        temperature: Float
    ): LlmResponse {
        val payload = buildJsonObject {
            put("model", model)
            put("messages", JsonArray(messages.map { it.toJsonElement() }))
            put("temperature", JsonPrimitive(temperature))
            put("max_tokens", JsonPrimitive(1024))
            
            tools?.let { 
                put("tools", JsonArray(it.map { tool -> tool.toJsonElement() }))
                put("tool_choice", JsonPrimitive("auto"))
            }
        }
        
        val request = Request.Builder()
            .url("$BASE_URL/chat/completions")
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()
        
        val response = okHttpClient.newCall(request).execute()
        return response.use {
            val body = it.body?.string() ?: ""
            
            if (!it.isSuccessful) {
                Log.e(TAG, "Groq API error: ${it.code} - $body")
                val errorMessage = try {
                    val errorJson = Json.parseToJsonElement(body).jsonObject
                    errorJson["error"]?.jsonObject?.get("message")?.jsonPrimitive?.content
                        ?: "API error: ${it.code}"
                } catch (e: Exception) {
                    "API error: ${it.code}"
                }
                return@use LlmResponse.Error(errorMessage)
            }
            
            parseResponse(body)
        }
    }
    
    private fun parseResponse(body: String): LlmResponse {
        return try {
            val responseJson = Json.parseToJsonElement(body).jsonObject
            val choice = responseJson["choices"]?.jsonArray?.firstOrNull()?.jsonObject
                ?: return LlmResponse.Error("No choices in response")
            
            val finishReason = choice["finish_reason"]?.jsonPrimitive?.content
            val message = choice["message"]?.jsonObject
            
            when (finishReason) {
                "stop" -> {
                    val content = message?.get("content")?.jsonPrimitive?.content ?: ""
                    LlmResponse.Success(content = content)
                }
                "tool_calls" -> {
                    val toolCalls = message?.get("tool_calls")?.jsonArray
                        ?.map { element -> 
                            val obj = element.jsonObject
                            ToolCall(
                                id = obj["id"]?.jsonPrimitive?.content ?: "",
                                function = ToolCallFunction(
                                    name = obj["function"]?.jsonObject?.get("name")?.jsonPrimitive?.content ?: "",
                                    arguments = obj["function"]?.jsonObject?.get("arguments")?.jsonPrimitive?.content ?: "{}"
                                )
                            )
                        } ?: emptyList()
                    LlmResponse.ToolCalls(toolCalls)
                }
                else -> LlmResponse.Error("Unknown finish reason: $finishReason")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse response", e)
            LlmResponse.Error("Parse error: ${e.message}")
        }
    }
}

sealed class LlmResponse {
    data class Success(val content: String) : LlmResponse()
    data class ToolCalls(val toolCalls: List<ToolCall>) : LlmResponse()
    data class Error(val message: String) : LlmResponse()
}

// Extension functions
private fun AgentMessage.toJsonElement(): JsonElement = buildJsonObject {
    put("role", role.name)
    content?.let { put("content", it) }
    toolCallId?.let { put("tool_call_id", it) }
    name?.let { put("name", it) }
    toolCalls?.let { 
        put("tool_calls", JsonArray(it.map { tc -> tc.toJsonElement() }))
    }
}

private fun ToolCall.toJsonElement(): JsonElement = buildJsonObject {
    put("id", id)
    put("type", JsonPrimitive("function"))
    put("function", buildJsonObject {
        put("name", function.name)
        put("arguments", function.arguments)
    })
}

private fun ToolEntry.toJsonElement(): JsonElement = buildJsonObject {
    put("type", JsonPrimitive("function"))
    put("function", buildJsonObject {
        put("name", name)
        put("description", description)
        put("parameters", buildJsonObject {
            put("type", parameters.type)
            put("properties", buildJsonObject {
                parameters.properties.forEach { (key, prop) ->
                    put(key, buildJsonObject {
                        put("type", prop.type)
                        put("description", prop.description)
                        prop.enum?.let { enumList: List<*> ->
                            put("enum", JsonArray(enumList.map { e -> JsonPrimitive(e?.toString() ?: "") }))
                        }
                    })
                }
            })
            put("required", JsonArray(parameters.required.map { JsonPrimitive(it) }))
        })
    })
}
