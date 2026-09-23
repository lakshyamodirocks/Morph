package com.example.core.conversation

/**
 * Polymorphic content parts supported inside conversation messages.
 */
sealed interface MessageContent {
    data class Text(val text: String) : MessageContent

    data class ToolCall(
        val callId: String,
        val capabilityId: String,
        val argumentsJson: String
    ) : MessageContent

    data class ToolResult(
        val callId: String,
        val capabilityId: String,
        val resultJson: String,
        val isError: Boolean = false
    ) : MessageContent

    data class UiAction(
        val actionId: String,
        val documentId: String,
        val description: String
    ) : MessageContent

    data class SystemNotice(
        val level: NoticeLevel,
        val message: String
    ) : MessageContent {
        enum class NoticeLevel { INFO, WARNING, SECURITY_ALERT }
    }
}
