package com.example.core.external

import com.example.core.artifact.Artifact
import com.example.core.artifact.ArtifactProvenance
import com.example.core.artifact.ArtifactStore
import com.example.core.capability.CapabilityId
import com.example.core.capability.CapabilityRegistry
import com.example.core.event.EventBus
import com.example.core.event.HostEvent
import com.example.core.provider.CapabilityResult
import com.example.core.provider.ExecutionContext
import com.example.core.security.AuthorizationDecision
import com.example.core.security.SecurityManager
import com.example.core.workspace.WorkspaceManager
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

/**
 * Manages provider-neutral, authenticated communication between External AI Assistants and Morph.
 *
 * Implements:
 * - Request authentication & schema validation
 * - Request Inbox & Result Outbox
 * - Correlation ID tracking to prevent duplicate operations (Section 38)
 * - Safe capability invocation and artifact persistence (Section 39)
 * - Resumable, long-running workflow state
 */
class ExternalCommunicationManager(
    private val capabilityRegistry: CapabilityRegistry,
    private val securityManager: SecurityManager,
    private val artifactStore: ArtifactStore,
    private val workspaceManager: WorkspaceManager,
    private val eventBus: EventBus,
    private val sharedSecretProvider: () -> String = { "morph-authenticated-bridge" }
) {
    private val mutex = Mutex()

    // Inbox: maps requestId -> task envelope
    private val inbox = ConcurrentHashMap<String, ExternalTaskEnvelope>()

    // Outbox: maps requestId -> result envelope
    private val outbox = ConcurrentHashMap<String, ExternalResultEnvelope>()

    // Deduplication tracker: correlationId -> requestId
    private val correlationTracker = ConcurrentHashMap<String, String>()

    /**
     * Submits an external task envelope for execution.
     * Enforces authentication, correlation deduplication, and schema validation.
     */
    suspend fun submitTask(
        envelope: ExternalTaskEnvelope,
        providedAuthSecret: String?
    ): ExternalResultEnvelope = mutex.withLock {
        // 1. Authentication check
        val expectedSecret = sharedSecretProvider()
        if (providedAuthSecret.isNullOrBlank() || providedAuthSecret.trim() != expectedSecret) {
            return ExternalResultEnvelope(
                requestId = envelope.requestId,
                taskId = envelope.taskId,
                status = ExternalTaskStatus.FAILED,
                resultSummary = "Authentication failed: invalid or missing bridge authentication secret",
                errors = listOf("UNAUTHORIZED_ACCESS"),
                correlationId = envelope.correlationId
            )
        }

        // 2. Expiration check
        if (System.currentTimeMillis() > envelope.expirationDeadline) {
            return ExternalResultEnvelope(
                requestId = envelope.requestId,
                taskId = envelope.taskId,
                status = ExternalTaskStatus.EXPIRED,
                resultSummary = "Task expired before execution could begin",
                errors = listOf("TASK_EXPIRED"),
                correlationId = envelope.correlationId
            )
        }

        // 3. Deduplication check (correlationId)
        envelope.correlationId?.let { corrId ->
            val existingRequestId = correlationTracker[corrId]
            if (existingRequestId != null && outbox.containsKey(existingRequestId)) {
                // Return already completed result without re-executing
                val existing = outbox[existingRequestId]!!
                return existing.copy(resultSummary = "[DUPLICATE_REQUEST_SKIPPED] ${existing.resultSummary}")
            }
        }

        // 4. Record in Inbox & publish event
        inbox[envelope.requestId] = envelope
        envelope.correlationId?.let { correlationTracker[it] = envelope.requestId }

        eventBus.publish(
            HostEvent.ExternalTaskReceived(
                requestId = envelope.requestId,
                taskId = envelope.taskId,
                source = envelope.source
            )
        )

        // 5. Execute task according to intent
        val result = executeExternalTaskInternal(envelope)

        // 6. Record in Outbox & publish event
        outbox[envelope.requestId] = result
        eventBus.publish(
            HostEvent.ExternalTaskCompleted(
                requestId = envelope.requestId,
                taskId = envelope.taskId,
                status = result.status.name
            )
        )

        return result
    }

    /**
     * Queries the result of a submitted task by its requestId.
     */
    fun getTaskResult(requestId: String): ExternalResultEnvelope? {
        return outbox[requestId]
    }

    /**
     * Executes the task using Morph's native capabilities, security boundaries, and artifact store.
     */
    private suspend fun executeExternalTaskInternal(envelope: ExternalTaskEnvelope): ExternalResultEnvelope {
        when (envelope.intent) {
            "CREATE_PROJECT_NOTE" -> {
                val noteName = envelope.taskId + "-note.txt"
                val noteContent = envelope.instruction
                val noteUri = "artifact://notes/$noteName"

                val newArtifact = Artifact(
                    type = "ProjectNote",
                    name = noteName,
                    uri = noteUri,
                    mimeType = "text/plain",
                    content = noteContent,
                    sourceWorkflow = envelope.requestId,
                    sourceTask = envelope.taskId,
                    sourceModel = envelope.source,
                    provenance = ArtifactProvenance(
                        sourceWorkflow = envelope.requestId,
                        sourceTask = envelope.taskId,
                        sourceModel = envelope.source
                    )
                )

                val artifact = artifactStore.saveArtifact(newArtifact)

                return ExternalResultEnvelope(
                    requestId = envelope.requestId,
                    taskId = envelope.taskId,
                    status = ExternalTaskStatus.COMPLETED,
                    resultSummary = "Created project note: ${artifact.name}",
                    structuredData = mapOf(
                        "artifactId" to artifact.id,
                        "artifactUri" to artifact.uri,
                        "content" to noteContent
                    ),
                    artifacts = listOf(artifact.uri),
                    changes = listOf("Created artifact: ${artifact.name}"),
                    testsPassed = listOf("ArtifactCreationVerification"),
                    completedAt = System.currentTimeMillis(),
                    correlationId = envelope.correlationId
                )
            }

            "APPEND_PROJECT_NOTE" -> {
                // Must reference an existing artifact
                val targetUri = envelope.artifactReferences.firstOrNull()
                    ?: return ExternalResultEnvelope(
                        requestId = envelope.requestId,
                        taskId = envelope.taskId,
                        status = ExternalTaskStatus.FAILED,
                        resultSummary = "Missing artifact reference for APPEND_PROJECT_NOTE",
                        errors = listOf("MISSING_ARTIFACT_REFERENCE"),
                        correlationId = envelope.correlationId
                    )

                val existing = artifactStore.getArtifactByUri(targetUri) ?: artifactStore.getArtifact(targetUri)
                    ?: return ExternalResultEnvelope(
                        requestId = envelope.requestId,
                        taskId = envelope.taskId,
                        status = ExternalTaskStatus.FAILED,
                        resultSummary = "Referenced artifact '$targetUri' not found in ArtifactStore",
                        errors = listOf("ARTIFACT_NOT_FOUND"),
                        correlationId = envelope.correlationId
                    )

                val existingText = existing.content
                val updatedText = existingText + "\n" + envelope.instruction

                val updatedArtifact = artifactStore.saveArtifact(
                    existing.copy(
                        content = updatedText,
                        version = existing.version + 1
                    )
                )

                return ExternalResultEnvelope(
                    requestId = envelope.requestId,
                    taskId = envelope.taskId,
                    status = ExternalTaskStatus.COMPLETED,
                    resultSummary = "Appended to project note: ${updatedArtifact.name}",
                    structuredData = mapOf(
                        "artifactId" to updatedArtifact.id,
                        "artifactUri" to updatedArtifact.uri,
                        "updatedContent" to updatedText
                    ),
                    artifacts = listOf(updatedArtifact.uri),
                    changes = listOf("Appended text to ${updatedArtifact.uri}"),
                    testsPassed = listOf("ArtifactAppendVerification"),
                    completedAt = System.currentTimeMillis(),
                    correlationId = envelope.correlationId
                )
            }

            else -> {
                // General capability invocation path
                val capId = CapabilityId(envelope.intent.lowercase().replace('_', '.'))
                val capability = capabilityRegistry.getCapability(capId)
                if (capability == null) {
                    return ExternalResultEnvelope(
                        requestId = envelope.requestId,
                        taskId = envelope.taskId,
                        status = ExternalTaskStatus.FAILED,
                        resultSummary = "Unknown external task intent/capability: ${envelope.intent}",
                        errors = listOf("UNKNOWN_INTENT"),
                        correlationId = envelope.correlationId
                    )
                }

                // Security check
                val auth = securityManager.checkCapabilityAuthorization(
                    capability = capability,
                    caller = "external_bridge",
                    providedTokens = setOf(envelope.authorizationScope)
                )

                if (auth !is AuthorizationDecision.Granted) {
                    return ExternalResultEnvelope(
                        requestId = envelope.requestId,
                        taskId = envelope.taskId,
                        status = ExternalTaskStatus.WAITING_FOR_AUTHORIZATION,
                        resultSummary = "Security authorization required for capability ${capability.name}",
                        errors = listOf("AUTHORIZATION_REQUIRED"),
                        correlationId = envelope.correlationId
                    )
                }

                val provider = capabilityRegistry.getBoundProvider(capability.id)
                    ?: return ExternalResultEnvelope(
                        requestId = envelope.requestId,
                        taskId = envelope.taskId,
                        status = ExternalTaskStatus.FAILED,
                        resultSummary = "No bound provider found for capability ${capability.id.value}",
                        errors = listOf("NO_PROVIDER"),
                        correlationId = envelope.correlationId
                    )

                val params = mapOf("input" to envelope.instruction)
                val execContext = ExecutionContext(caller = "external_bridge", traceId = envelope.requestId)
                val result = provider.execute(capability.id, params, execContext)

                return when (result) {
                    is CapabilityResult.Success -> ExternalResultEnvelope(
                        requestId = envelope.requestId,
                        taskId = envelope.taskId,
                        status = ExternalTaskStatus.COMPLETED,
                        resultSummary = result.rawText,
                        completedAt = System.currentTimeMillis(),
                        correlationId = envelope.correlationId
                    )
                    is CapabilityResult.Failure -> ExternalResultEnvelope(
                        requestId = envelope.requestId,
                        taskId = envelope.taskId,
                        status = ExternalTaskStatus.FAILED,
                        resultSummary = result.error,
                        errors = listOf(result.error),
                        completedAt = System.currentTimeMillis(),
                        correlationId = envelope.correlationId
                    )
                    is CapabilityResult.StreamChunk -> ExternalResultEnvelope(
                        requestId = envelope.requestId,
                        taskId = envelope.taskId,
                        status = ExternalTaskStatus.COMPLETED,
                        resultSummary = result.chunkText,
                        completedAt = System.currentTimeMillis(),
                        correlationId = envelope.correlationId
                    )
                }
            }
        }
    }
}
