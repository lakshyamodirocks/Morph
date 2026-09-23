package com.example.core.conversation

import java.util.UUID

/**
 * Thread containing a sequential stream of messages.
 */
data class ConversationThread(
    val id: String = UUID.randomUUID().toString(),
    val sessionId: String,
    val title: String = "Main Thread",
    val messages: List<ChatMessage> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * Top-level conversation session grouping threads and metadata.
 */
data class ConversationSession(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "Initial Session",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val activeThreadId: String? = null,
    val metadata: Map<String, String> = emptyMap()
)
