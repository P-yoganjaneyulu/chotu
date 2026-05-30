package com.chotu.ui.model

import java.util.UUID

/**
 * Represents a single message in a chat session.
 * Used for displaying conversation bubbles in the chat screen.
 */
data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val isUser: Boolean,
    val timestamp: Long = System.currentTimeMillis(),
    val type: MessageType = MessageType.NORMAL
)

enum class MessageType {
    NORMAL,     // Regular message
    ERROR,      // Error message (red styling)
    TYPING      // Typing indicator (animated dots)
}
