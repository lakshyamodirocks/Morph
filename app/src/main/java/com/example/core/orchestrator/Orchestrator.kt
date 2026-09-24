package com.example.core.orchestrator

import com.example.core.capability.Capability
import com.example.core.capability.CapabilityId
import com.example.core.capability.CapabilityRegistry
import com.example.core.capability.CapabilityToolAdapter
import com.example.core.capability.ModelToolExecutionBridge
import com.example.core.capability.ToolErrorClassification
import com.example.core.conversation.ChatMessage
import com.example.core.conversation.ConversationCore
import com.example.core.event.EventBus
import com.example.core.event.HostEvent
import com.example.core.model.ModelProvider
import com.example.core.model.ModelRequest
import com.example.core.model.ModelResponseChunk
import com.example.core.model.ModelRouter
import com.example.core.model.ModelToolCall
import com.example.core.model.ProviderClassification
import com.example.core.operation.Actor
import com.example.core.operation.Operation
import com.example.core.operation.OperationEngine
import com.example.core.operation.OperationType
import com.example.core.provider.CapabilityResult
import com.example.core.provider.ExecutionContext
import com.example.core.security.AuthorizationDecision
import com.example.core.security.SecurityManager
import com.example.core.workspace.WorkspaceManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Primary Orchestrator interface for Blank AI Host.
 */
interface Orchestrator {
    val currentPlan: StateFlow<ExecutionPlan?>
    val isBusy: StateFlow<Boolean>

    suspend fun processUserIntent(
        userPrompt: String,
        providedTokens: Set<String> = emptySet()
    ): OrchestratorResult

    suspend fun executeCapabilityDirectly(
        capabilityId: CapabilityId,
        parameters: Map<String, Any?> = emptyMap(),
        providedTokens: Set<String> = emptySet()
    ): CapabilityResult
}

/**
 * Default implementation of the host Orchestrator.
 */
class DefaultOrchestrator(
    private val conversationCore: ConversationCore,
    private val capabilityRegistry: CapabilityRegistry,
    private val modelRouter: ModelRouter,
    private val securityManager: SecurityManager,
    private val eventBus: EventBus,
    private val operationEngine: OperationEngine,
    private val workspaceManager: WorkspaceManager,
    private val toolExecutionBridge: ModelToolExecutionBridge = ModelToolExecutionBridge(capabilityRegistry, securityManager, eventBus)
) : Orchestrator {

    private val mutex = Mutex()

    private val _currentPlan = MutableStateFlow<ExecutionPlan?>(null)
    override val currentPlan: StateFlow<ExecutionPlan?> = _currentPlan.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    override val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    override suspend fun processUserIntent(
        userPrompt: String,
        providedTokens: Set<String>
    ): OrchestratorResult = mutex.withLock {
        _isBusy.value = true
        try {
            // 1. Record User Message in Conversation Core
            val activeSessionId = conversationCore.activeSession.value?.id ?: "session-default"
            conversationCore.appendMessage(ChatMessage.user(userPrompt))
            eventBus.publish(HostEvent.UserMessage(userPrompt, activeSessionId))

            // 2. Determine Intent & Create Execution Plan
            val plan = createPlanForIntent(userPrompt)
            _currentPlan.value = plan

            val results = mutableListOf<String>()

            for (step in plan.steps) {
                if (step.capabilityId != null) {
                    val cap = capabilityRegistry.getCapability(step.capabilityId)
                    if (cap != null) {
                        // Authorization check
                        val auth = securityManager.checkCapabilityAuthorization(
                            capability = cap,
                            caller = "orchestrator",
                            providedTokens = providedTokens
                        )

                        when (auth) {
                            is AuthorizationDecision.RequiresUserConfirmation -> {
                                eventBus.publish(
                                    HostEvent.PermissionRequested(
                                        permissions = listOf("User confirmation required for ${cap.name}"),
                                        rationale = auth.message
                                    )
                                )
                                return OrchestratorResult.AuthorizationRequired(
                                    message = auth.message,
                                    confirmationToken = auth.confirmationToken,
                                    pendingStep = step
                                )
                            }
                            is AuthorizationDecision.MissingAndroidPermissions -> {
                                eventBus.publish(
                                    HostEvent.PermissionRequested(
                                        permissions = auth.missingPermissions,
                                        rationale = auth.rationale
                                    )
                                )
                                return OrchestratorResult.Error(
                                    message = "Execution halted: Missing required permissions: ${auth.missingPermissions.joinToString()}"
                                )
                            }
                            is AuthorizationDecision.Denied -> {
                                return OrchestratorResult.Error("Capability ${cap.name} denied: ${auth.reason}")
                            }
                            AuthorizationDecision.Granted -> {
                                // Execute capability
                                eventBus.publish(
                                    HostEvent.ToolRequested(
                                        capabilityId = cap.id.value,
                                        toolCallId = step.id,
                                        parameters = step.inputParameters
                                    )
                                )

                                val provider = capabilityRegistry.getBoundProvider(cap.id)
                                if (provider != null) {
                                    val execContext = ExecutionContext(caller = "orchestrator", traceId = plan.planId)
                                    val outcome = provider.execute(cap.id, step.inputParameters, execContext)
                                    when (outcome) {
                                        is CapabilityResult.Success -> {
                                            eventBus.publish(
                                                HostEvent.ToolExecuted(
                                                    capabilityId = cap.id.value,
                                                    toolCallId = step.id,
                                                    success = true,
                                                    summary = outcome.rawText
                                                )
                                            )
                                            results.add(outcome.rawText)
                                        }
                                        is CapabilityResult.Failure -> {
                                            eventBus.publish(
                                                HostEvent.ToolExecuted(
                                                    capabilityId = cap.id.value,
                                                    toolCallId = step.id,
                                                    success = false,
                                                    summary = outcome.error
                                                )
                                            )
                                            results.add("Step failed: ${outcome.error}")
                                        }
                                        is CapabilityResult.StreamChunk -> {
                                            results.add(outcome.chunkText)
                                        }
                                    }
                                } else {
                                    results.add("No bound provider found for capability ${cap.id}")
                                }
                            }
                        }
                    }
                }
            }

            // 3. Model Loop with Capability Tools (Section 8, 10)
            val currentThread = conversationCore.activeThread.value
            val workingHistory = (currentThread?.messages?.dropLast(1) ?: emptyList()).toMutableList()
            val availableTools = CapabilityToolAdapter.toModelTools(capabilityRegistry)

            val maxTurns = 4
            var turn = 0
            var finalGeneratedText = ""
            var lastModelProvider: ModelProvider? = null

            while (turn < maxTurns) {
                turn++
                val modelReq = ModelRequest(
                    prompt = if (turn == 1) userPrompt else "",
                    conversationHistory = workingHistory,
                    tools = availableTools
                )
                val modelProvider = modelRouter.route(modelReq) ?: break
                lastModelProvider = modelProvider

                val modelId = modelProvider.listModels().firstOrNull()?.id ?: "default-model"
                eventBus.publish(
                    HostEvent.ModelStarted(
                        modelId = modelId,
                        providerId = modelProvider.providerId,
                        promptPreview = userPrompt.take(50)
                    )
                )

                val responseBuilder = StringBuilder()
                val toolCalls = mutableListOf<ModelToolCall>()
                var streamError: ModelResponseChunk.Error? = null

                modelProvider.generateStream(modelReq).collect { chunk ->
                    when (chunk) {
                        is ModelResponseChunk.Chunk -> {
                            responseBuilder.append(chunk.text)
                        }
                        is ModelResponseChunk.ToolCall -> {
                            toolCalls.add(chunk.toolCall)
                        }
                        is ModelResponseChunk.Error -> {
                            streamError = chunk
                        }
                        else -> Unit
                    }
                }

                if (streamError != null) {
                    eventBus.publish(HostEvent.Error("ModelProvider", streamError!!.message, streamError!!.throwable))
                    eventBus.publish(HostEvent.ModelFinished(modelId = modelId, success = false))
                    val errorNotice = "Model provider error (${modelProvider.name}): ${streamError!!.message}"
                    conversationCore.appendMessage(ChatMessage.system(errorNotice))
                    return OrchestratorResult.Error(errorNotice, streamError!!.throwable)
                }

                eventBus.publish(HostEvent.ModelFinished(modelId = modelId, success = true))
                val turnText = responseBuilder.toString().trim()
                if (turnText.isNotEmpty()) {
                    finalGeneratedText = turnText
                }

                if (toolCalls.isEmpty()) {
                    // Model finished generating without requesting any further tools
                    break
                }

                // Process returned tool calls
                var authRequiredResult: OrchestratorResult.AuthorizationRequired? = null
                for (toolCall in toolCalls) {
                    workingHistory.add(
                        ChatMessage.assistantToolCall(
                            callId = toolCall.callId,
                            capabilityId = toolCall.functionName,
                            argumentsJson = toolCall.argumentsJson
                        )
                    )

                    val toolResult = toolExecutionBridge.executeToolCall(
                        toolCall = toolCall,
                        caller = "orchestrator",
                        traceId = plan.planId,
                        providedTokens = providedTokens
                    )

                    if (toolResult.errorClassification == ToolErrorClassification.AUTHORIZATION_REQUIRED) {
                        val capId = toolResult.capabilityId
                        val cap = capabilityRegistry.getCapability(capId)
                        val auth = securityManager.checkCapabilityAuthorization(
                            capability = cap ?: Capability(capId, capId.value, ""),
                            caller = "orchestrator",
                            providedTokens = providedTokens
                        )
                        val token = if (auth is AuthorizationDecision.RequiresUserConfirmation) auth.confirmationToken else ""
                        authRequiredResult = OrchestratorResult.AuthorizationRequired(
                            message = toolResult.errorMessage ?: "User authorization required",
                            confirmationToken = token,
                            pendingStep = ExecutionStep(
                                id = toolCall.callId,
                                description = "Execute ${toolCall.functionName}",
                                capabilityId = capId
                            )
                        )
                        break
                    }

                    val summary = if (toolResult.success) {
                        toolResult.rawOutput.ifEmpty { "Tool execution completed successfully" }
                    } else {
                        "Tool execution failed: ${toolResult.errorMessage}"
                    }
                    results.add("[Tool ${toolCall.functionName}]: $summary")

                    workingHistory.add(
                        ChatMessage.toolResult(
                            callId = toolCall.callId,
                            capabilityId = toolCall.functionName,
                            resultJson = toolResult.toResultJson()
                        )
                    )
                }

                if (authRequiredResult != null) {
                    return authRequiredResult
                }
            }

            if (lastModelProvider != null) {
                val extraInfo = if (results.isNotEmpty()) "\n\n[Tool Execution Results]:\n" + results.joinToString("\n") else ""
                val fullResponse = if (finalGeneratedText.isNotEmpty()) "$finalGeneratedText$extraInfo" else extraInfo.ifEmpty { "Model completed turn." }

                if (lastModelProvider.classification == ProviderClassification.REAL) {
                    conversationCore.appendMessage(ChatMessage.assistant(fullResponse))
                } else {
                    conversationCore.appendMessage(ChatMessage.system("Provider [${lastModelProvider.name}] (STUB): $fullResponse"))
                }

                OrchestratorResult.Completed(
                    responseText = fullResponse,
                    plan = plan,
                    executedStepsCount = plan.steps.size
                )
            } else {
                eventBus.publish(
                    HostEvent.HostStatus(
                        status = "NO_MODEL_PROVIDER",
                        message = "No available model provider could be resolved for prompt."
                    )
                )

                val notice = if (results.isNotEmpty()) {
                    "Execution complete (${results.size} step(s)). No model provider connected for synthesis:\n" + results.joinToString("\n")
                } else {
                    "No model provider is currently connected. ModelRouter could not resolve an active provider."
                }

                conversationCore.appendMessage(ChatMessage.system(notice))

                OrchestratorResult.Completed(
                    responseText = notice,
                    plan = plan,
                    executedStepsCount = plan.steps.size
                )
            }
        } catch (t: Throwable) {
            eventBus.publish(HostEvent.Error("Orchestrator", t.message ?: "Unknown error", t))
            OrchestratorResult.Error("Orchestration error: ${t.message}", t)
        } finally {
            _isBusy.value = false
        }
    }

    override suspend fun executeCapabilityDirectly(
        capabilityId: CapabilityId,
        parameters: Map<String, Any?>,
        providedTokens: Set<String>
    ): CapabilityResult {
        val cap = capabilityRegistry.getCapability(capabilityId)
            ?: return CapabilityResult.Failure("Capability not registered: $capabilityId")

        val auth = securityManager.checkCapabilityAuthorization(cap, "direct_call", providedTokens)
        if (auth !is AuthorizationDecision.Granted) {
            return CapabilityResult.Failure("Authorization failed: $auth")
        }

        val provider = capabilityRegistry.getBoundProvider(capabilityId)
            ?: return CapabilityResult.Failure("No provider bound for $capabilityId")

        val context = ExecutionContext(caller = "direct")
        return provider.execute(capabilityId, parameters, context)
    }

    private fun createPlanForIntent(prompt: String): ExecutionPlan {
        val trimmed = prompt.trim().lowercase()

        // Check if prompt invokes specific commands or capabilities
        val steps = mutableListOf<ExecutionStep>()

        if (trimmed.startsWith("files.read") || trimmed.contains("read file")) {
            val path = prompt.substringAfter("files.read").trim().ifEmpty { "/workspace/projects/README.md" }
            steps.add(
                ExecutionStep(
                    description = "Read workspace file at $path",
                    capabilityId = CapabilityId.FILES_READ,
                    inputParameters = mapOf("path" to path)
                )
            )
        } else if (trimmed.startsWith("files.write") || trimmed.contains("write file")) {
            steps.add(
                ExecutionStep(
                    description = "Write file in workspace",
                    capabilityId = CapabilityId.FILES_WRITE,
                    inputParameters = mapOf("path" to "/workspace/projects/notes.txt", "content" to "Created by Blank AI Host Orchestrator")
                )
            )
        } else if (trimmed.contains("flashlight") || trimmed.contains("torch")) {
            val enable = !trimmed.contains("off")
            steps.add(
                ExecutionStep(
                    description = "Toggle flashlight $enable",
                    capabilityId = CapabilityId.DEVICE_FLASHLIGHT,
                    inputParameters = mapOf("enabled" to enable)
                )
            )
        }

        return ExecutionPlan(
            intent = prompt,
            steps = steps
        )
    }
}
