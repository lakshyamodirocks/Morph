package com.example.core.event

import java.util.UUID

/**
 * Standard events emitted across the Blank AI Host platform.
 */
sealed class HostEvent(
    val eventId: String = UUID.randomUUID().toString(),
    val timestamp: Long = System.currentTimeMillis()
) {
    data class UserMessage(val messageText: String, val sessionId: String) : HostEvent()
    data class ModelStarted(val modelId: String, val providerId: String, val promptPreview: String) : HostEvent()
    data class ModelFinished(val modelId: String, val tokensUsed: Int = 0, val success: Boolean = true) : HostEvent()
    data class ToolRequested(val capabilityId: String, val toolCallId: String, val parameters: Map<String, Any?>) : HostEvent()
    data class ToolApproved(val capabilityId: String, val toolCallId: String, val riskLevel: String) : HostEvent()
    data class ToolExecuted(val capabilityId: String, val toolCallId: String, val success: Boolean, val summary: String) : HostEvent()
    data class UiChanged(val documentId: String, val mutationType: String, val details: String) : HostEvent()
    data class FileChanged(val path: String, val operation: String) : HostEvent()
    data class AgentStarted(val agentRole: String, val taskDescription: String) : HostEvent()
    data class AgentFinished(val agentRole: String, val outcome: String) : HostEvent()
    data class AutomationTriggered(val ruleName: String, val triggerSource: String) : HostEvent()
    data class PermissionRequested(val permissions: List<String>, val rationale: String) : HostEvent()
    data class HostStatus(val status: String, val message: String) : HostEvent()
    data class Error(val source: String, val message: String, val throwable: Throwable? = null) : HostEvent()

    // Morph Model Fleet Events
    data class ModelTaskCreated(val taskId: String, val taskType: String) : HostEvent()
    data class ModelRoutingStarted(val taskId: String, val candidateCount: Int) : HostEvent()
    data class ModelSelected(val taskId: String, val modelId: String, val providerId: String, val isFallback: Boolean = false) : HostEvent()
    data class ModelStreaming(val modelId: String, val chunkPreview: String) : HostEvent()
    data class ModelFailed(val modelId: String, val error: String) : HostEvent()

    // Morph Agentic Workflow Events
    data class WorkflowCreated(val workflowId: String, val name: String, val stepCount: Int) : HostEvent()
    data class WorkflowStarted(val workflowId: String, val name: String) : HostEvent()
    data class WorkflowStepStarted(val workflowId: String, val stepId: String, val title: String) : HostEvent()
    data class WorkflowStepFinished(val workflowId: String, val stepId: String, val success: Boolean, val summary: String) : HostEvent()
    data class WorkflowPaused(val workflowId: String, val stepId: String, val reason: String) : HostEvent()
    data class WorkflowFailed(val workflowId: String, val error: String) : HostEvent()
    data class WorkflowCompleted(val workflowId: String, val stepsCompleted: Int) : HostEvent()

    // Morph Context Envelope & Artifact Events
    data class ContextBuilt(val taskId: String, val itemsCount: Int, val promptTokensEstimate: Int) : HostEvent()
    data class ContextTruncated(val taskId: String, val reason: String, val droppedCount: Int) : HostEvent()
    data class ArtifactCreated(val artifactId: String, val name: String, val uri: String) : HostEvent()
    data class ArtifactUpdated(val artifactId: String, val uri: String) : HostEvent()

    // Morph Extended Workflow & Capability Events
    data class WorkflowResumed(val workflowId: String) : HostEvent()
    data class WorkflowCancelled(val workflowId: String) : HostEvent()
    data class ModelStreamChunk(val modelId: String, val chunkText: String, val isDone: Boolean) : HostEvent()
    data class CapabilityRequested(val capabilityId: String, val caller: String, val parameters: Map<String, Any?>) : HostEvent()
    data class CapabilityApproved(val capabilityId: String, val token: String) : HostEvent()
    data class CapabilityDenied(val capabilityId: String, val reason: String) : HostEvent()
    data class CapabilityExecuted(val capabilityId: String, val success: Boolean, val resultSummary: String) : HostEvent()

    // Morph Model Tool-Calling Lifecycle Events
    data class ModelToolRequested(val toolCallId: String, val functionName: String, val argumentsJson: String) : HostEvent()
    data class ModelToolValidated(val toolCallId: String, val capabilityId: String) : HostEvent()
    data class ModelToolRejected(val toolCallId: String, val reason: String, val errorClassification: String) : HostEvent()
    data class CapabilityAuthorizationRequested(val capabilityId: String, val riskLevel: String, val message: String) : HostEvent()
    data class CapabilityAuthorizationGranted(val capabilityId: String, val token: String) : HostEvent()
    data class CapabilityAuthorizationDenied(val capabilityId: String, val reason: String) : HostEvent()
    data class ModelToolExecutionStarted(val toolCallId: String, val capabilityId: String) : HostEvent()
    data class ModelToolExecutionFinished(val toolCallId: String, val capabilityId: String, val success: Boolean, val summary: String) : HostEvent()
    data class ModelToolExecutionFailed(val toolCallId: String, val capabilityId: String, val error: String) : HostEvent()

    // External AI Communication Bridge Events
    data class ExternalTaskReceived(val requestId: String, val taskId: String, val source: String) : HostEvent()
    data class ExternalTaskCompleted(val requestId: String, val taskId: String, val status: String) : HostEvent()

    // Morph Knowledge Vault & Durable Memory Events
    data class VaultOpened(val vaultPath: String, val noteCount: Int) : HostEvent()
    data class NoteCreated(val noteId: String, val title: String, val folder: String) : HostEvent()
    data class NoteUpdated(val noteId: String, val title: String, val version: Int) : HostEvent()
    data class NoteDeleted(val noteId: String, val title: String) : HostEvent()
    data class NoteLinked(val sourceNoteId: String, val targetNoteId: String, val relationType: String) : HostEvent()
    data class MemoryProposed(val proposalKey: String, val scope: String, val proposedByModel: String?) : HostEvent()
    data class MemoryAccepted(val key: String, val scope: String) : HostEvent()
    data class MemoryRejected(val key: String, val reason: String) : HostEvent()
    data class MemoryConflictDetected(val key: String, val existingValue: String, val proposedValue: String) : HostEvent()
    data class VaultIndexed(val noteCount: Int, val linkCount: Int) : HostEvent()
    data class VaultSearchPerformed(val query: String, val matchCount: Int) : HostEvent()
    data class VaultPersistenceError(val path: String, val error: String) : HostEvent()
}
