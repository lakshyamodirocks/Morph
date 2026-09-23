package com.example.core.conversation

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

/**
 * Interface representing the core conversation state and history engine.
 */
interface ConversationCore {
    val activeSession: StateFlow<ConversationSession?>
    val activeThread: StateFlow<ConversationThread?>

    suspend fun createSession(title: String): ConversationSession
    suspend fun selectSession(sessionId: String): Boolean
    suspend fun appendMessage(message: ChatMessage): ChatMessage
    suspend fun clearHistory()
}

/**
 * Thread-safe memory-backed implementation of ConversationCore.
 */
class DefaultConversationCore : ConversationCore {
    private val mutex = Mutex()

    private val _sessions = MutableStateFlow<Map<String, ConversationSession>>(emptyMap())
    private val _threads = MutableStateFlow<Map<String, ConversationThread>>(emptyMap())

    private val _activeSession = MutableStateFlow<ConversationSession?>(null)
    override val activeSession: StateFlow<ConversationSession?> = _activeSession.asStateFlow()

    private val _activeThread = MutableStateFlow<ConversationThread?>(null)
    override val activeThread: StateFlow<ConversationThread?> = _activeThread.asStateFlow()

    init {
        // Initialize default session
        val defaultSession = ConversationSession(id = "default-session", title = "Blank Host Session")
        val defaultThread = ConversationThread(id = "default-thread", sessionId = defaultSession.id)
        val sessionWithThread = defaultSession.copy(activeThreadId = defaultThread.id)

        _sessions.value = mapOf(sessionWithThread.id to sessionWithThread)
        _threads.value = mapOf(defaultThread.id to defaultThread)
        _activeSession.value = sessionWithThread
        _activeThread.value = defaultThread
    }

    override suspend fun createSession(title: String): ConversationSession = mutex.withLock {
        val session = ConversationSession(title = title)
        val thread = ConversationThread(sessionId = session.id)
        val linkedSession = session.copy(activeThreadId = thread.id)

        _sessions.value += (linkedSession.id to linkedSession)
        _threads.value += (thread.id to thread)
        _activeSession.value = linkedSession
        _activeThread.value = thread
        linkedSession
    }

    override suspend fun selectSession(sessionId: String): Boolean = mutex.withLock {
        val session = _sessions.value[sessionId] ?: return false
        _activeSession.value = session
        val threadId = session.activeThreadId
        _activeThread.value = threadId?.let { _threads.value[it] }
        true
    }

    override suspend fun appendMessage(message: ChatMessage): ChatMessage = mutex.withLock {
        val currentThread = _activeThread.value ?: run {
            val session = _activeSession.value ?: createSession("Default Session")
            val newThread = ConversationThread(sessionId = session.id)
            _threads.value += (newThread.id to newThread)
            _activeThread.value = newThread
            newThread
        }

        val updatedMessages = currentThread.messages + message
        val updatedThread = currentThread.copy(
            messages = updatedMessages,
            updatedAt = System.currentTimeMillis()
        )
        _threads.value += (updatedThread.id to updatedThread)
        _activeThread.value = updatedThread

        _activeSession.value?.let { session ->
            val updatedSession = session.copy(updatedAt = System.currentTimeMillis())
            _sessions.value += (updatedSession.id to updatedSession)
            _activeSession.value = updatedSession
        }

        message
    }

    override suspend fun clearHistory(): Unit = mutex.withLock {
        val currentThread = _activeThread.value ?: return
        val clearedThread = currentThread.copy(messages = emptyList(), updatedAt = System.currentTimeMillis())
        _threads.value += (clearedThread.id to clearedThread)
        _activeThread.value = clearedThread
    }
}
