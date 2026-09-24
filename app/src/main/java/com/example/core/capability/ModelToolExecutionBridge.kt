package com.example.core.capability

import com.example.core.event.EventBus
import com.example.core.event.HostEvent
import com.example.core.model.ModelToolCall
import com.example.core.provider.CapabilityResult
import com.example.core.provider.ExecutionContext
import com.example.core.security.AuthorizationDecision
import com.example.core.security.SecurityManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Executes model-requested tool calls through Morph's strict security and capability boundaries.
 * Invariant: MODEL != AUTHORITY.
 * A model-generated tool call must pass through:
 * 1. Capability resolution (model addressability check)
 * 2. Schema argument validation
 * 3. SecurityManager authorization
 * 4. Bound CapabilityProvider execution
 */
class ModelToolExecutionBridge(
    private val capabilityRegistry: CapabilityRegistry,
    private val securityManager: SecurityManager,
    private val eventBus: EventBus
) {

    suspend fun executeToolCall(
        toolCall: ModelToolCall,
        caller: String = "model.tool_execution_bridge",
        traceId: String = toolCall.callId,
        providedTokens: Set<String> = emptySet(),
        timeoutMs: Long = 30_000L,
        isCancelled: () -> Boolean = { false }
    ): ToolExecutionResult {
        val startTime = System.currentTimeMillis()

        // Publish tool request event
        eventBus.publish(
            HostEvent.ModelToolRequested(
                toolCallId = toolCall.callId,
                functionName = toolCall.functionName,
                argumentsJson = toolCall.argumentsJson
            )
        )

        // 1. Resolve Capability
        val capabilityId = CapabilityToolAdapter.resolveCapabilityId(toolCall.functionName, capabilityRegistry)
        val capability = capabilityRegistry.getCapability(capabilityId)

        if (capability == null || !capability.isModelAddressable) {
            val error = "Tool '${toolCall.functionName}' (resolved as '$capabilityId') is not a registered, model-addressable capability"
            eventBus.publish(
                HostEvent.ModelToolRejected(
                    toolCallId = toolCall.callId,
                    reason = error,
                    errorClassification = ToolErrorClassification.INVALID_TOOL.name
                )
            )
            return ToolExecutionResult.failure(
                toolCallId = toolCall.callId,
                capabilityId = capabilityId,
                errorClassification = ToolErrorClassification.INVALID_TOOL,
                message = error,
                durationMs = System.currentTimeMillis() - startTime
            )
        }

        // 2. Check lifecycle state
        if (capability.lifecycleState != CapabilityState.AVAILABLE) {
            val error = "Capability '${capability.id.value}' is currently ${capability.lifecycleState.name} (unavailable)"
            eventBus.publish(
                HostEvent.ModelToolRejected(
                    toolCallId = toolCall.callId,
                    reason = error,
                    errorClassification = ToolErrorClassification.CAPABILITY_UNAVAILABLE.name
                )
            )
            return ToolExecutionResult.failure(
                toolCallId = toolCall.callId,
                capabilityId = capability.id,
                errorClassification = ToolErrorClassification.CAPABILITY_UNAVAILABLE,
                message = error,
                durationMs = System.currentTimeMillis() - startTime
            )
        }

        // 3. Validate arguments against schema
        val validation = CapabilityArgumentValidator.validate(capability, toolCall.argumentsJson)
        val validatedParams = when (validation) {
            is CapabilityArgumentValidator.ValidationResult.Valid -> validation.parsedMap
            is CapabilityArgumentValidator.ValidationResult.Invalid -> {
                eventBus.publish(
                    HostEvent.ModelToolRejected(
                        toolCallId = toolCall.callId,
                        reason = validation.reason,
                        errorClassification = validation.classification.name
                    )
                )
                return ToolExecutionResult.failure(
                    toolCallId = toolCall.callId,
                    capabilityId = capability.id,
                    errorClassification = validation.classification,
                    message = validation.reason,
                    durationMs = System.currentTimeMillis() - startTime
                )
            }
        }

        eventBus.publish(
            HostEvent.ModelToolValidated(
                toolCallId = toolCall.callId,
                capabilityId = capability.id.value
            )
        )

        // 4. Security authorization
        val authDecision = securityManager.checkCapabilityAuthorization(
            capability = capability,
            caller = caller,
            providedTokens = providedTokens
        )

        when (authDecision) {
            is AuthorizationDecision.RequiresUserConfirmation -> {
                eventBus.publish(
                    HostEvent.CapabilityAuthorizationRequested(
                        capabilityId = capability.id.value,
                        riskLevel = capability.riskLevel.name,
                        message = authDecision.message
                    )
                )
                return ToolExecutionResult.failure(
                    toolCallId = toolCall.callId,
                    capabilityId = capability.id,
                    errorClassification = ToolErrorClassification.AUTHORIZATION_REQUIRED,
                    message = authDecision.message,
                    durationMs = System.currentTimeMillis() - startTime
                ).copy(authorizationStatus = "REQUIRES_USER_CONFIRMATION")
            }
            is AuthorizationDecision.MissingAndroidPermissions -> {
                val reason = "Missing Android permissions: ${authDecision.missingPermissions.joinToString()}"
                eventBus.publish(
                    HostEvent.CapabilityAuthorizationDenied(
                        capabilityId = capability.id.value,
                        reason = reason
                    )
                )
                return ToolExecutionResult.failure(
                    toolCallId = toolCall.callId,
                    capabilityId = capability.id,
                    errorClassification = ToolErrorClassification.PERMISSION_DENIED,
                    message = reason,
                    durationMs = System.currentTimeMillis() - startTime
                ).copy(authorizationStatus = "PERMISSION_DENIED")
            }
            is AuthorizationDecision.Denied -> {
                eventBus.publish(
                    HostEvent.CapabilityAuthorizationDenied(
                        capabilityId = capability.id.value,
                        reason = authDecision.reason
                    )
                )
                return ToolExecutionResult.failure(
                    toolCallId = toolCall.callId,
                    capabilityId = capability.id,
                    errorClassification = ToolErrorClassification.AUTHORIZATION_DENIED,
                    message = authDecision.reason,
                    durationMs = System.currentTimeMillis() - startTime
                ).copy(authorizationStatus = "DENIED")
            }
            AuthorizationDecision.Granted -> {
                eventBus.publish(
                    HostEvent.CapabilityAuthorizationGranted(
                        capabilityId = capability.id.value,
                        token = providedTokens.firstOrNull() ?: "granted"
                    )
                )
            }
        }

        // 5. Check cancellation
        if (isCancelled()) {
            return ToolExecutionResult.failure(
                toolCallId = toolCall.callId,
                capabilityId = capability.id,
                errorClassification = ToolErrorClassification.CANCELLED,
                message = "Execution cancelled before capability invocation",
                durationMs = System.currentTimeMillis() - startTime
            )
        }

        // 6. Provider execution
        val provider = capabilityRegistry.getBoundProvider(capability.id)
        if (provider == null) {
            val error = "No provider bound for capability ${capability.id.value}"
            eventBus.publish(
                HostEvent.ModelToolExecutionFailed(
                    toolCallId = toolCall.callId,
                    capabilityId = capability.id.value,
                    error = error
                )
            )
            return ToolExecutionResult.failure(
                toolCallId = toolCall.callId,
                capabilityId = capability.id,
                errorClassification = ToolErrorClassification.PROVIDER_ERROR,
                message = error,
                durationMs = System.currentTimeMillis() - startTime
            )
        }

        eventBus.publish(
            HostEvent.ModelToolExecutionStarted(
                toolCallId = toolCall.callId,
                capabilityId = capability.id.value
            )
        )

        val execContext = ExecutionContext(caller = caller, traceId = traceId)

        return try {
            val outcome = withTimeoutOrNull(timeoutMs) {
                provider.execute(capability.id, validatedParams, execContext)
            }

            if (outcome == null) {
                eventBus.publish(
                    HostEvent.ModelToolExecutionFailed(
                        toolCallId = toolCall.callId,
                        capabilityId = capability.id.value,
                        error = "Capability execution timed out after ${timeoutMs}ms"
                    )
                )
                return ToolExecutionResult.failure(
                    toolCallId = toolCall.callId,
                    capabilityId = capability.id,
                    errorClassification = ToolErrorClassification.TIMEOUT,
                    message = "Execution timed out after ${timeoutMs}ms",
                    durationMs = System.currentTimeMillis() - startTime
                )
            }

            when (outcome) {
                is CapabilityResult.Success -> {
                    val duration = System.currentTimeMillis() - startTime
                    eventBus.publish(
                        HostEvent.ModelToolExecutionFinished(
                            toolCallId = toolCall.callId,
                            capabilityId = capability.id.value,
                            success = true,
                            summary = outcome.rawText
                        )
                    )
                    ToolExecutionResult(
                        toolCallId = toolCall.callId,
                        capabilityId = capability.id,
                        success = true,
                        rawOutput = outcome.rawText,
                        executionDurationMs = duration,
                        authorizationStatus = "GRANTED"
                    )
                }
                is CapabilityResult.Failure -> {
                    val duration = System.currentTimeMillis() - startTime
                    eventBus.publish(
                        HostEvent.ModelToolExecutionFailed(
                            toolCallId = toolCall.callId,
                            capabilityId = capability.id.value,
                            error = outcome.error
                        )
                    )
                    ToolExecutionResult.failure(
                        toolCallId = toolCall.callId,
                        capabilityId = capability.id,
                        errorClassification = ToolErrorClassification.EXECUTION_ERROR,
                        message = outcome.error,
                        durationMs = duration
                    )
                }
                is CapabilityResult.StreamChunk -> {
                    val duration = System.currentTimeMillis() - startTime
                    ToolExecutionResult(
                        toolCallId = toolCall.callId,
                        capabilityId = capability.id,
                        success = true,
                        rawOutput = outcome.chunkText,
                        executionDurationMs = duration,
                        authorizationStatus = "GRANTED"
                    )
                }
            }
        } catch (ce: CancellationException) {
            ToolExecutionResult.failure(
                toolCallId = toolCall.callId,
                capabilityId = capability.id,
                errorClassification = ToolErrorClassification.CANCELLED,
                message = "Tool execution cancelled",
                durationMs = System.currentTimeMillis() - startTime
            )
        } catch (t: Throwable) {
            val error = t.message ?: "Unknown capability execution exception"
            eventBus.publish(
                HostEvent.ModelToolExecutionFailed(
                    toolCallId = toolCall.callId,
                    capabilityId = capability.id.value,
                    error = error
                )
            )
            ToolExecutionResult.failure(
                toolCallId = toolCall.callId,
                capabilityId = capability.id,
                errorClassification = ToolErrorClassification.EXECUTION_ERROR,
                message = error,
                durationMs = System.currentTimeMillis() - startTime
            )
        }
    }
}
