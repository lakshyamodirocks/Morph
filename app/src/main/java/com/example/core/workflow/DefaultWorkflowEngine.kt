package com.example.core.workflow

import com.example.core.artifact.Artifact
import com.example.core.artifact.ArtifactProvenance
import com.example.core.artifact.ArtifactStore
import com.example.core.capability.CapabilityRegistry
import com.example.core.context.ContextEnvelope
import com.example.core.event.EventBus
import com.example.core.event.HostEvent
import com.example.core.model.ModelResponseChunk
import com.example.core.model.ModelRouter
import com.example.core.model.ModelRoutingResult
import com.example.core.provider.CapabilityResult
import com.example.core.provider.ExecutionContext
import com.example.core.security.AuthorizationDecision
import com.example.core.security.SecurityManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

/**
 * Production implementation of the Morph Agentic Workflow Engine.
 * Coordinates multi-step agentic workflows with branching, dependencies,
 * artifact exchange, human-in-the-loop approvals, and capability authorization.
 */
class DefaultWorkflowEngine(
    private val capabilityRegistry: CapabilityRegistry,
    private val securityManager: SecurityManager,
    private val modelRouter: ModelRouter,
    private val artifactStore: ArtifactStore,
    private val eventBus: EventBus
) : WorkflowEngine {

    private val mutex = Mutex()
    private val workflows = ConcurrentHashMap<String, WorkflowState>()
    private val approvedSteps = ConcurrentHashMap<String, MutableSet<String>>()
    private val cancelledWorkflowIds = ConcurrentHashMap.newKeySet<String>()
    private val pausedWorkflowIds = ConcurrentHashMap.newKeySet<String>()

    private val _activeWorkflows = MutableStateFlow<Map<String, WorkflowState>>(emptyMap())
    override val activeWorkflows: StateFlow<Map<String, WorkflowState>> = _activeWorkflows.asStateFlow()

    override suspend fun executeWorkflow(
        workflow: Workflow,
        state: WorkflowState?,
        providedTokens: Set<String>
    ): WorkflowResult = mutex.withLock {
        // 1. Safety limit: Max workflow steps
        val limits = workflow.safetyLimits
        if (workflow.steps.size > limits.maxWorkflowSteps) {
            val err = "Workflow exceeds maximum allowed steps (${workflow.steps.size} > ${limits.maxWorkflowSteps})"
            val failedState = (state ?: WorkflowState(workflowId = workflow.id)).transitionTo(WorkflowStatus.FAILED)
                .copy(errorMessage = err)
            updateWorkflowState(failedState)
            eventBus.publish(HostEvent.WorkflowFailed(workflow.id, err))
            return@withLock WorkflowResult.Failure(workflow.id, null, failedState, err)
        }

        var currentState = state ?: workflows[workflow.id] ?: WorkflowState(
            workflowId = workflow.id,
            variables = workflow.initialState,
            startedAt = System.currentTimeMillis()
        )

        // Clear pause/cancellation tracking on run/resume
        cancelledWorkflowIds.remove(workflow.id)
        pausedWorkflowIds.remove(workflow.id)

        try {
            currentState = currentState.transitionTo(WorkflowStatus.RUNNING)
        } catch (e: IllegalStateException) {
            return@withLock WorkflowResult.Failure(workflow.id, null, currentState, e.message ?: "Invalid state transition")
        }
        updateWorkflowState(currentState)

        eventBus.publish(HostEvent.WorkflowStarted(workflow.id, workflow.name))

        val stepMap = workflow.steps.associateBy { it.stepId }

        for (step in workflow.steps) {
            // Periodic check for Morph-owned cancellation
            if (cancelledWorkflowIds.contains(workflow.id) || currentState.status == WorkflowStatus.CANCELLED) {
                currentState = currentState.copy(status = WorkflowStatus.CANCELLED)
                updateWorkflowState(currentState)
                eventBus.publish(HostEvent.WorkflowCancelled(workflow.id))
                return@withLock WorkflowResult.Cancelled(workflow.id, currentState)
            }

            // Periodic check for Morph-owned pause
            if (pausedWorkflowIds.contains(workflow.id)) {
                currentState = currentState.transitionTo(WorkflowStatus.PAUSED)
                updateWorkflowState(currentState)
                eventBus.publish(HostEvent.WorkflowPaused(workflow.id, step.stepId, "Paused by user"))
                return@withLock WorkflowResult.Paused(workflow.id, currentState, "Workflow execution paused")
            }

            // Safety limit: Max workflow duration
            val elapsed = System.currentTimeMillis() - currentState.startedAt
            if (elapsed > limits.maxWorkflowDurationMs) {
                val err = "Workflow exceeded maximum execution duration limit of ${limits.maxWorkflowDurationMs}ms"
                currentState = currentState.transitionTo(WorkflowStatus.FAILED).copy(errorMessage = err)
                updateWorkflowState(currentState)
                eventBus.publish(HostEvent.WorkflowFailed(workflow.id, err))
                return@withLock WorkflowResult.Failure(workflow.id, step.stepId, currentState, err)
            }

            // Check if already completed in resumed state
            if (currentState.completedStepIds.contains(step.stepId)) {
                continue
            }

            // Check step dependencies
            val depsSatisfied = step.dependsOnStepIds.all { currentState.completedStepIds.contains(it) }
            if (!depsSatisfied) {
                val errorMsg = "Dependencies not satisfied for step '${step.title}'. Missing: ${step.dependsOnStepIds - currentState.completedStepIds}"
                currentState = currentState.transitionTo(WorkflowStatus.FAILED).copy(errorMessage = errorMsg)
                updateWorkflowState(currentState)
                eventBus.publish(HostEvent.WorkflowFailed(workflow.id, errorMsg))
                return@withLock WorkflowResult.Failure(workflow.id, step.stepId, currentState, errorMsg)
            }

            // Check condition for branching
            if (step.condition != null && !step.condition.invoke(currentState)) {
                // Condition not met, skip step and mark completed
                currentState = currentState.copy(
                    completedStepIds = currentState.completedStepIds + step.stepId,
                    history = currentState.history + WorkflowExecutionRecord(
                        stepId = step.stepId,
                        status = "SKIPPED",
                        outputSummary = "Condition evaluated to false"
                    )
                )
                updateWorkflowState(currentState)
                continue
            }

            // Check human approval requirement
            val approvedSet = approvedSteps.getOrPut(workflow.id) { mutableSetOf() }
            if (step.requiresApproval && !approvedSet.contains(step.stepId)) {
                currentState = currentState.transitionTo(WorkflowStatus.PAUSED_FOR_APPROVAL).copy(
                    currentStepId = step.stepId,
                    pendingApprovalStepId = step.stepId
                )
                updateWorkflowState(currentState)
                eventBus.publish(HostEvent.WorkflowPaused(workflow.id, step.stepId, "Human approval required for step: ${step.title}"))
                return@withLock WorkflowResult.PausedForApproval(workflow.id, step.stepId, currentState, "Approval required for ${step.title}")
            }

            // Execute the step
            currentState = currentState.copy(currentStepId = step.stepId)
            updateWorkflowState(currentState)
            eventBus.publish(HostEvent.WorkflowStepStarted(workflow.id, step.stepId, step.title))

            val startTime = System.currentTimeMillis()

            // Retry loop bounded by safety limits
            val maxRetries = step.maxRetries.coerceAtMost(limits.maxRetriesPerStep)
            var attempts = 0
            var stepExecutionResult: StepExecutionResult

            do {
                attempts++

                // Safety limits for model calls / capability calls
                if (step.modelTask != null && currentState.modelCallCount >= limits.maxModelCalls) {
                    val err = "Maximum model calls limit reached (${limits.maxModelCalls})"
                    currentState = currentState.transitionTo(WorkflowStatus.FAILED).copy(errorMessage = err)
                    updateWorkflowState(currentState)
                    eventBus.publish(HostEvent.WorkflowFailed(workflow.id, err))
                    return@withLock WorkflowResult.Failure(workflow.id, step.stepId, currentState, err)
                }

                if (step.capabilityId != null && currentState.capabilityCallCount >= limits.maxCapabilityCalls) {
                    val err = "Maximum capability calls limit reached (${limits.maxCapabilityCalls})"
                    currentState = currentState.transitionTo(WorkflowStatus.FAILED).copy(errorMessage = err)
                    updateWorkflowState(currentState)
                    eventBus.publish(HostEvent.WorkflowFailed(workflow.id, err))
                    return@withLock WorkflowResult.Failure(workflow.id, step.stepId, currentState, err)
                }

                stepExecutionResult = executeSingleStep(step, currentState, workflow.id, providedTokens)

                if (step.modelTask != null) {
                    currentState = currentState.copy(modelCallCount = currentState.modelCallCount + 1)
                }
                if (step.capabilityId != null) {
                    currentState = currentState.copy(capabilityCallCount = currentState.capabilityCallCount + 1)
                }

                if (stepExecutionResult.success) break

                if (attempts <= maxRetries) {
                    currentState = currentState.copy(totalRetriesCount = currentState.totalRetriesCount + 1)
                }
            } while (attempts <= maxRetries)

            val duration = System.currentTimeMillis() - startTime

            if (stepExecutionResult.success) {
                var updatedArtifacts = currentState.artifacts

                // Save produced artifact if declared
                if (step.artifactProducerKey != null && stepExecutionResult.producedContent != null) {
                    val artifact = Artifact(
                        type = step.artifactType,
                        name = "${step.title} Output",
                        uri = "artifact://${workflow.id}/${step.stepId}",
                        content = stepExecutionResult.producedContent,
                        sourceTask = step.modelTask?.taskId,
                        sourceWorkflow = workflow.id,
                        sourceModel = stepExecutionResult.executedModelId,
                        provenance = ArtifactProvenance(
                            sourceModel = stepExecutionResult.executedModelId,
                            sourceTask = step.modelTask?.taskId,
                            sourceWorkflow = workflow.id,
                            executionLocation = stepExecutionResult.executedLocation,
                            timestamp = System.currentTimeMillis(),
                            inputReferences = step.inputArtifacts
                        ),
                        producerTaskId = step.modelTask?.taskId,
                        producerStepId = step.stepId,
                        metadata = mapOf("workflowId" to workflow.id, "summary" to stepExecutionResult.outputSummary)
                    )
                    artifactStore.saveArtifact(artifact)
                    updatedArtifacts = updatedArtifacts + (step.artifactProducerKey to artifact)
                    eventBus.publish(HostEvent.ArtifactCreated(artifact.id, artifact.name, artifact.uri))
                }

                currentState = currentState.copy(
                    completedStepIds = currentState.completedStepIds + step.stepId,
                    artifacts = updatedArtifacts,
                    history = currentState.history + WorkflowExecutionRecord(
                        stepId = step.stepId,
                        status = "SUCCESS",
                        outputSummary = stepExecutionResult.outputSummary,
                        durationMs = duration
                    )
                )
                updateWorkflowState(currentState)
                eventBus.publish(HostEvent.WorkflowStepFinished(workflow.id, step.stepId, true, stepExecutionResult.outputSummary))
            } else {
                // Step failed — check if fallback step is configured
                if (step.fallbackStepId != null && stepMap.containsKey(step.fallbackStepId)) {
                    val fallbackStep = stepMap.getValue(step.fallbackStepId)
                    eventBus.publish(HostEvent.WorkflowStepStarted(workflow.id, fallbackStep.stepId, "[FALLBACK] ${fallbackStep.title}"))
                    val fallbackResult = executeSingleStep(fallbackStep, currentState, workflow.id, providedTokens)

                    if (fallbackResult.success) {
                        currentState = currentState.copy(
                            completedStepIds = currentState.completedStepIds + step.stepId + fallbackStep.stepId,
                            history = currentState.history +
                                    WorkflowExecutionRecord(step.stepId, "FAILED_FALLBACK_TRIGGERED", stepExecutionResult.error ?: "Failed") +
                                    WorkflowExecutionRecord(fallbackStep.stepId, "SUCCESS", fallbackResult.outputSummary)
                        )
                        updateWorkflowState(currentState)
                        eventBus.publish(HostEvent.WorkflowStepFinished(workflow.id, fallbackStep.stepId, true, fallbackResult.outputSummary))
                        continue
                    }
                }

                val failureError = stepExecutionResult.error ?: "Step execution failed"
                currentState = currentState.transitionTo(WorkflowStatus.FAILED).copy(
                    errorMessage = failureError,
                    history = currentState.history + WorkflowExecutionRecord(
                        stepId = step.stepId,
                        status = "FAILED",
                        outputSummary = failureError,
                        durationMs = duration
                    )
                )
                updateWorkflowState(currentState)
                eventBus.publish(HostEvent.WorkflowFailed(workflow.id, failureError))
                return@withLock WorkflowResult.Failure(workflow.id, step.stepId, currentState, failureError)
            }
        }

        currentState = currentState.transitionTo(WorkflowStatus.COMPLETED).copy(
            currentStepId = null,
            pendingApprovalStepId = null
        )
        updateWorkflowState(currentState)
        eventBus.publish(HostEvent.WorkflowCompleted(workflow.id, currentState.completedStepIds.size))

        return@withLock WorkflowResult.Success(workflow.id, currentState, currentState.completedStepIds.size)
    }

    override suspend fun approveStep(
        workflowId: String,
        stepId: String,
        workflow: Workflow,
        providedTokens: Set<String>
    ): WorkflowResult {
        approvedSteps.getOrPut(workflowId) { mutableSetOf() }.add(stepId)
        val currentState = workflows[workflowId]?.copy(pendingApprovalStepId = null)
        return executeWorkflow(workflow, currentState, providedTokens)
    }

    override suspend fun pauseWorkflow(workflowId: String, reason: String): Boolean = mutex.withLock {
        pausedWorkflowIds.add(workflowId)
        val current = workflows[workflowId] ?: return false
        val paused = try {
            current.transitionTo(WorkflowStatus.PAUSED)
        } catch (e: IllegalStateException) {
            return false
        }
        updateWorkflowState(paused)
        eventBus.publish(HostEvent.WorkflowPaused(workflowId, current.currentStepId ?: "", reason))
        true
    }

    override suspend fun resumeWorkflow(
        workflowId: String,
        workflow: Workflow,
        providedTokens: Set<String>
    ): WorkflowResult {
        pausedWorkflowIds.remove(workflowId)
        eventBus.publish(HostEvent.WorkflowResumed(workflowId))
        val current = workflows[workflowId]
        return executeWorkflow(workflow, current, providedTokens)
    }

    override suspend fun cancelWorkflow(workflowId: String): Boolean = mutex.withLock {
        cancelledWorkflowIds.add(workflowId)
        val current = workflows[workflowId] ?: return false
        val cancelled = try {
            current.transitionTo(WorkflowStatus.CANCELLED)
        } catch (e: IllegalStateException) {
            return false
        }
        updateWorkflowState(cancelled)
        eventBus.publish(HostEvent.WorkflowCancelled(workflowId))
        true
    }

    override suspend fun retryStep(
        workflowId: String,
        stepId: String,
        workflow: Workflow,
        providedTokens: Set<String>
    ): WorkflowResult {
        val resetState = mutex.withLock {
            val current = workflows[workflowId] ?: return WorkflowResult.Failure(
                workflowId, stepId, WorkflowState(workflowId), "Workflow $workflowId not found"
            )
            val state = current.copy(
                status = WorkflowStatus.READY,
                completedStepIds = current.completedStepIds - stepId,
                errorMessage = null
            )
            updateWorkflowState(state)
            state
        }
        return executeWorkflow(workflow, resetState, providedTokens)
    }

    private suspend fun executeSingleStep(
        step: WorkflowStep,
        state: WorkflowState,
        workflowId: String,
        providedTokens: Set<String>
    ): StepExecutionResult {
        // 1. ModelTask execution branch
        if (step.modelTask != null) {
            // Enrich context envelope with declared input artifacts or workflow artifacts
            val enrichedEnvelope = enrichTaskContext(step.modelTask.contextEnvelope, state, step, workflowId)
            val taskToRun = step.modelTask.copy(contextEnvelope = enrichedEnvelope)

            eventBus.publish(HostEvent.ModelTaskCreated(taskToRun.taskId, taskToRun.taskType))
            eventBus.publish(HostEvent.ModelRoutingStarted(taskToRun.taskId, 1))

            val routingResult = modelRouter.route(taskToRun)
            return when (routingResult) {
                is ModelRoutingResult.Selected -> {
                    eventBus.publish(
                        HostEvent.ModelSelected(
                            taskId = taskToRun.taskId,
                            modelId = routingResult.profile.modelId,
                            providerId = routingResult.provider.providerId,
                            isFallback = routingResult.isFallback
                        )
                    )

                    val modelRequest = taskToRun.toModelRequest()
                    val responseBuilder = StringBuilder()
                    var streamError: String? = null

                    routingResult.provider.generateStream(modelRequest).collect { chunk ->
                        when (chunk) {
                            is ModelResponseChunk.Chunk -> {
                                responseBuilder.append(chunk.text)
                                eventBus.publish(HostEvent.ModelStreamChunk(routingResult.profile.modelId, chunk.text, chunk.isDone))
                            }
                            is ModelResponseChunk.Error -> {
                                streamError = chunk.message
                            }
                            else -> Unit
                        }
                    }

                    if (streamError != null) {
                        eventBus.publish(HostEvent.ModelFailed(routingResult.profile.modelId, streamError!!))
                        StepExecutionResult(success = false, error = "Model error: $streamError")
                    } else {
                        val output = responseBuilder.toString().trim()
                        StepExecutionResult(
                            success = true,
                            outputSummary = "Generated ${output.length} characters with ${routingResult.profile.displayName}",
                            producedContent = output,
                            executedModelId = routingResult.profile.modelId,
                            executedLocation = routingResult.profile.executionLocation.name
                        )
                    }
                }
                is ModelRoutingResult.Unavailable -> {
                    StepExecutionResult(success = false, error = "Routing failed: ${routingResult.reason}")
                }
            }
        }

        // 2. System Capability execution branch
        if (step.capabilityId != null) {
            val capability = capabilityRegistry.getCapability(step.capabilityId)
                ?: return StepExecutionResult(success = false, error = "Capability not registered: ${step.capabilityId}")

            eventBus.publish(
                HostEvent.CapabilityRequested(
                    capabilityId = step.capabilityId.value,
                    caller = "workflow.$workflowId",
                    parameters = step.capabilityParams
                )
            )

            val authDecision = securityManager.checkCapabilityAuthorization(
                capability = capability,
                caller = "workflow.$workflowId",
                providedTokens = providedTokens
            )

            if (authDecision !is AuthorizationDecision.Granted) {
                eventBus.publish(
                    HostEvent.CapabilityDenied(
                        capabilityId = step.capabilityId.value,
                        reason = "Authorization failed: $authDecision"
                    )
                )
                return StepExecutionResult(success = false, error = "Security authorization failed: $authDecision")
            }

            eventBus.publish(
                HostEvent.CapabilityApproved(
                    capabilityId = step.capabilityId.value,
                    token = providedTokens.firstOrNull() ?: "granted"
                )
            )

            val provider = capabilityRegistry.getBoundProvider(step.capabilityId)
                ?: return StepExecutionResult(success = false, error = "No provider bound for ${step.capabilityId}")

            val execContext = ExecutionContext(caller = "workflow", traceId = workflowId)
            val result = provider.execute(step.capabilityId, step.capabilityParams, execContext)

            return when (result) {
                is CapabilityResult.Success -> {
                    eventBus.publish(
                        HostEvent.CapabilityExecuted(
                            capabilityId = step.capabilityId.value,
                            success = true,
                            resultSummary = result.rawText
                        )
                    )
                    StepExecutionResult(
                        success = true,
                        outputSummary = result.rawText,
                        producedContent = result.rawText
                    )
                }
                is CapabilityResult.Failure -> {
                    eventBus.publish(
                        HostEvent.CapabilityExecuted(
                            capabilityId = step.capabilityId.value,
                            success = false,
                            resultSummary = result.error
                        )
                    )
                    StepExecutionResult(success = false, error = result.error)
                }
                is CapabilityResult.StreamChunk -> {
                    StepExecutionResult(success = true, outputSummary = result.chunkText, producedContent = result.chunkText)
                }
            }
        }

        return StepExecutionResult(success = true, outputSummary = "No-op step executed")
    }

    private fun enrichTaskContext(
        envelope: ContextEnvelope?,
        state: WorkflowState,
        step: WorkflowStep,
        workflowId: String
    ): ContextEnvelope {
        val baseEnvelope = envelope ?: ContextEnvelope(taskId = step.stepId, workflowId = workflowId)

        // Select only declared input artifacts, or all workflow artifacts if none specified
        val selectedArtifacts = if (step.inputArtifacts.isNotEmpty()) {
            state.artifacts.filterKeys { step.inputArtifacts.contains(it) }.values
        } else {
            state.artifacts.values
        }

        val availableArtifactRefs = selectedArtifacts.map { it.toReference() }
        val mergedReferences = (baseEnvelope.references + availableArtifactRefs).distinctBy { it.uri }

        return baseEnvelope.copy(
            workflowId = workflowId,
            currentWorkflowStep = step.stepId,
            taskObjective = step.objective,
            references = mergedReferences,
            workflowStateSummary = "Workflow: $workflowId | Step: ${step.title} | Completed Steps: ${state.completedStepIds.joinToString()}"
        )
    }

    private fun updateWorkflowState(state: WorkflowState) {
        workflows[state.workflowId] = state
        _activeWorkflows.value = workflows.toMap()
    }

    private data class StepExecutionResult(
        val success: Boolean,
        val outputSummary: String = "",
        val producedContent: String? = null,
        val error: String? = null,
        val executedModelId: String? = null,
        val executedLocation: String? = null
    )
}
