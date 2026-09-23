package com.example.core.event

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Decoupled reactive event bus for host lifecycle and execution events.
 */
interface EventBus {
    val events: SharedFlow<HostEvent>
    val recentEvents: StateFlow<List<HostEvent>>

    suspend fun publish(event: HostEvent)
    fun tryPublish(event: HostEvent): Boolean
}

/**
 * Default implementation of EventBus backed by SharedFlow with rolling history.
 */
class DefaultEventBus(
    private val bufferSize: Int = 100
) : EventBus {

    private val _events = MutableSharedFlow<HostEvent>(
        replay = 10,
        extraBufferCapacity = 64
    )
    override val events: SharedFlow<HostEvent> = _events.asSharedFlow()

    private val _recentEvents = MutableStateFlow<List<HostEvent>>(emptyList())
    override val recentEvents: StateFlow<List<HostEvent>> = _recentEvents.asStateFlow()

    override suspend fun publish(event: HostEvent) {
        _events.emit(event)
        val current = _recentEvents.value
        _recentEvents.value = (listOf(event) + current).take(bufferSize)
    }

    override fun tryPublish(event: HostEvent): Boolean {
        val emitted = _events.tryEmit(event)
        val current = _recentEvents.value
        _recentEvents.value = (listOf(event) + current).take(bufferSize)
        return emitted
    }
}
