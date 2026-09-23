package com.example.core.provider

import com.example.core.capability.CapabilityId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * Execution context provided when invoking a capability through a provider.
 */
data class ExecutionContext(
    val caller: String = "orchestrator",
    val traceId: String = java.util.UUID.randomUUID().toString(),
    val workspaceRoot: String = "/workspace",
    val cancellationSignal: Boolean = false,
    val environmentParams: Map<String, Any> = emptyMap()
)

/**
 * Encapsulates output data returned from capability execution.
 */
sealed interface CapabilityResult {
    data class Success(val data: Map<String, Any?> = emptyMap(), val rawText: String = "") : CapabilityResult
    data class Failure(val error: String, val throwable: Throwable? = null) : CapabilityResult
    data class StreamChunk(val chunkText: String, val isFinal: Boolean = false) : CapabilityResult
}

/**
 * Contract for all capability providers in Blank AI Host.
 * Multiple providers may implement the same capability.
 */
interface CapabilityProvider {
    val providerId: ProviderId
    val name: String
    val description: String
    val supportedCapabilities: Set<CapabilityId>

    /**
     * Checks if this provider is supported and available in the current runtime environment.
     */
    fun isAvailable(context: ExecutionContext): Boolean

    /**
     * Executes the capability.
     */
    suspend fun execute(
        capabilityId: CapabilityId,
        input: Map<String, Any?>,
        context: ExecutionContext
    ): CapabilityResult

    /**
     * Stream execution for streaming capabilities (e.g. model responses, screen monitoring).
     */
    fun stream(
        capabilityId: CapabilityId,
        input: Map<String, Any?>,
        context: ExecutionContext
    ): Flow<CapabilityResult> = flowOf(CapabilityResult.Failure("Streaming not supported by this provider"))
}
