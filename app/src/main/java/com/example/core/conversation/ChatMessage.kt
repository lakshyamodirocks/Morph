package com.example.core.conversation

import java.util.UUID

/**
 * Roles for conversation participants in Blank AI Host.
 */
enum class MessageRole {
    USER,
    ASSISTANT,
    SYSTEM,
    TOOL
}

/**
 * Immutable message representation within the conversation core.
 */
data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: MessageRole,
    val contents: List<MessageContent>,
    val timestamp: Long = System.currentTimeMillis(),
    val metadata: Map<String, String> = emptyMap()
) {
    fun textSummary(): String {
        return contents.filterIsInstance<MessageContent.Text>().joinToString("\n") { it.text }
    }

    companion object {
        fun user(text: String): ChatMessage = ChatMessage(
            role = MessageRole.USER,
            contents = listOf(MessageContent.Text(text))
        )

        fun assistant(text: String): ChatMessage = ChatMessage(
            role = MessageRole.ASSISTANT,
            contents = listOf(MessageContent.Text(text))
        )

        fun system(text: String): ChatMessage = ChatMessage(
            role = MessageRole.SYSTEM,
            contents = listOf(MessageContent.Text(text))
        )

        fun toolResult(callId: String, capabilityId: String, resultJson: String): ChatMessage = ChatMessage(
            role = MessageRole.TOOL,
            contents = listOf(MessageContent.ToolResult(callId, capabilityId, resultJson))
        )

        fun assistantToolCall(callId: String, capabilityId: String, argumentsJson: String): ChatMessage = ChatMessage(
            role = MessageRole.ASSISTANT,
            contents = listOf(MessageContent.ToolCall(callId, capabilityId, argumentsJson))
        )
    }
}
