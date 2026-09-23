package com.example.core.context

import com.example.core.conversation.ChatMessage
import com.example.core.event.EventBus
import com.example.core.event.HostEvent
import com.example.core.model.ModelToolDeclaration
import java.util.UUID

/**
 * Explicit file context included for a specific task.
 */
data class FileContext(
    val path: String,
    val content: String,
    val isTruncated: Boolean = false,
    val isExplicitlyReferenced: Boolean = false,
    val priority: Int = 0
)

/**
 * Explicit artifact reference passed to a model.
 */
data class ArtifactReference(
    val uri: String,
    val name: String,
    val mimeType: String = "application/json",
    val summary: String? = null,
    val isRequired: Boolean = false
)

/**
 * Explicit architectural or task decision context.
 */
data class DecisionContext(
    val id: String,
    val summary: String
)

/**
 * Selected memory item scoped to a specific task.
 */
data class MemoryItemContext(
    val key: String,
    val value: String,
    val category: String = "general",
    val scope: String = "PROJECT",
    val priority: Int = 0
)

/**
 * Selected conversation turn explicitly chosen for a task.
 */
data class SelectedMessageContext(
    val role: String,
    val content: String
)

/**
 * Budget constraints governing maximum context payload for a task.
 * Prevents context bloat, high latency, and runaway token usage.
 */
data class ContextBudget(
    val maxTokens: Int = 4096,
    val maxFiles: Int = 5,
    val maxArtifacts: Int = 5,
    val maxMemoryItems: Int = 5,
    val maxMessages: Int = 4,
    val maxFileContentChars: Int = 4000,
    val maxTotalChars: Int = 32000
)

/**
 * Provider-neutral, strictly budgeted Context Envelope.
 * Models receive ONLY what is explicitly curated for the given task.
 *
 * Invariant: Never contains the entire workspace, full chat history,
 * or arbitrary unrelated persistent memories.
 */
data class ContextEnvelope(
    val contextId: String = UUID.randomUUID().toString(),
    val taskId: String,
    val workflowId: String? = null,
    val projectId: String? = null,
    val userIntent: String? = null,
    val taskObjective: String? = null,
    val relevantFiles: List<FileContext> = emptyList(),
    val requirements: List<String> = emptyList(),
    val references: List<ArtifactReference> = emptyList(),
    val previousDecisions: List<DecisionContext> = emptyList(),
    val constraints: List<String> = emptyList(),
    val executionConstraints: List<String> = emptyList(),
    val privacyRequirements: List<String> = emptyList(),
    val availableCapabilities: List<String> = emptyList(),
    val expectedOutput: String? = null,
    val selectedMessages: List<SelectedMessageContext> = emptyList(),
    val selectedMemories: List<MemoryItemContext> = emptyList(),
    val systemInstruction: String? = null,
    val tools: List<ModelToolDeclaration> = emptyList(),
    val currentWorkflowStep: String? = null,
    val workflowStateSummary: String? = null,
    val provenanceReferences: List<String> = emptyList(),
    val metadata: Map<String, String> = emptyMap(),
    val isTruncated: Boolean = false,
    val truncationDetails: List<String> = emptyList()
) {
    /**
     * Total number of discrete contextual items included.
     */
    fun totalItemsCount(): Int {
        return relevantFiles.size +
                requirements.size +
                references.size +
                previousDecisions.size +
                constraints.size +
                executionConstraints.size +
                privacyRequirements.size +
                selectedMessages.size +
                selectedMemories.size +
                tools.size
    }

    /**
     * Builds a structured, formatted context block suitable for prompt prefixing or model system context.
     */
    fun toPromptContext(): String {
        val sb = StringBuilder()

        if (projectId != null) {
            sb.appendLine("[Project: $projectId | Task: $taskId]")
        }

        if (!userIntent.isNullOrBlank()) {
            sb.appendLine("\n### User Intent:\n$userIntent")
        }

        if (!taskObjective.isNullOrBlank()) {
            sb.appendLine("\n### Task Objective:\n$taskObjective")
        }

        if (requirements.isNotEmpty()) {
            sb.appendLine("\n### Requirements:")
            requirements.forEach { sb.appendLine("- $it") }
        }

        if (constraints.isNotEmpty() || executionConstraints.isNotEmpty()) {
            sb.appendLine("\n### Constraints:")
            constraints.forEach { sb.appendLine("- $it") }
            executionConstraints.forEach { sb.appendLine("- [Execution] $it") }
        }

        if (privacyRequirements.isNotEmpty()) {
            sb.appendLine("\n### Privacy & Compliance Requirements:")
            privacyRequirements.forEach { sb.appendLine("- [Privacy] $it") }
        }

        if (previousDecisions.isNotEmpty()) {
            sb.appendLine("\n### Architectural Decisions:")
            previousDecisions.forEach { sb.appendLine("- [${it.id}] ${it.summary}") }
        }

        if (references.isNotEmpty()) {
            sb.appendLine("\n### Referenced Artifacts:")
            references.forEach {
                val summaryText = if (it.summary != null) " - ${it.summary}" else ""
                sb.appendLine("- ${it.name} (${it.uri})$summaryText")
            }
        }

        if (selectedMemories.isNotEmpty()) {
            sb.appendLine("\n### Relevant Context Memory:")
            selectedMemories.forEach { sb.appendLine("- [${it.key}]: ${it.value}") }
        }

        if (relevantFiles.isNotEmpty()) {
            sb.appendLine("\n### Relevant Files:")
            relevantFiles.forEach { file ->
                val trunc = if (file.isTruncated) " [Truncated]" else ""
                sb.appendLine("--- File: ${file.path}$trunc ---")
                sb.appendLine(file.content)
                sb.appendLine("--- End File ---")
            }
        }

        if (expectedOutput != null) {
            sb.appendLine("\n### Expected Output Type: $expectedOutput")
        }

        return sb.toString().trim()
    }
}

/**
 * Context Builder interface for deterministic, budgeted context envelope construction.
 */
interface ContextBuilder {
    fun build(
        taskId: String,
        projectId: String? = null,
        budget: ContextBudget = ContextBudget(),
        requirements: List<String> = emptyList(),
        constraints: List<String> = emptyList(),
        expectedOutput: String? = null,
        systemInstruction: String? = null,
        relevantFilePaths: List<String> = emptyList(),
        fileContentResolver: ((String) -> String?)? = null,
        artifacts: List<ArtifactReference> = emptyList(),
        memories: List<MemoryItemContext> = emptyList(),
        recentMessages: List<ChatMessage> = emptyList(),
        previousDecisions: List<DecisionContext> = emptyList(),
        tools: List<ModelToolDeclaration> = emptyList(),
        workflowStateSummary: String? = null,
        userIntent: String? = null,
        taskObjective: String? = null,
        workflowId: String? = null,
        executionConstraints: List<String> = emptyList(),
        privacyRequirements: List<String> = emptyList(),
        availableCapabilities: List<String> = emptyList(),
        currentWorkflowStep: String? = null
    ): ContextEnvelope
}

/**
 * Default implementation enforcing strict budgeting rules, priority-based pruning,
 * explicit reference preservation, and event emission.
 */
class DefaultContextBuilder(
    private val eventBus: EventBus? = null
) : ContextBuilder {

    override fun build(
        taskId: String,
        projectId: String?,
        budget: ContextBudget,
        requirements: List<String>,
        constraints: List<String>,
        expectedOutput: String?,
        systemInstruction: String?,
        relevantFilePaths: List<String>,
        fileContentResolver: ((String) -> String?)?,
        artifacts: List<ArtifactReference>,
        memories: List<MemoryItemContext>,
        recentMessages: List<ChatMessage>,
        previousDecisions: List<DecisionContext>,
        tools: List<ModelToolDeclaration>,
        workflowStateSummary: String?,
        userIntent: String?,
        taskObjective: String?,
        workflowId: String?,
        executionConstraints: List<String>,
        privacyRequirements: List<String>,
        availableCapabilities: List<String>,
        currentWorkflowStep: String?
    ): ContextEnvelope {
        var isTruncated = false
        val truncationDetails = mutableListOf<String>()
        var totalCharsAccumulated = 0

        // 1. Curate relevant files with explicit reference prioritization
        val referenceHints = listOfNotNull(userIntent, taskObjective).joinToString(" ") + " " + requirements.joinToString(" ")
        val sortedPaths = relevantFilePaths.sortedWith(
            compareByDescending { path ->
                val fileName = path.substringAfterLast('/')
                referenceHints.contains(path, ignoreCase = true) || (fileName.isNotEmpty() && referenceHints.contains(fileName, ignoreCase = true))
            }
        )

        val fileContexts = mutableListOf<FileContext>()
        val pathsToInclude = sortedPaths.take(budget.maxFiles)
        if (sortedPaths.size > budget.maxFiles) {
            isTruncated = true
            val dropped = sortedPaths.size - budget.maxFiles
            truncationDetails.add("Files pruned to budget: $dropped low-priority file(s) dropped.")
        }

        for (path in pathsToInclude) {
            val content = fileContentResolver?.invoke(path) ?: ""
            val isExplicit = referenceHints.contains(path, ignoreCase = true) || referenceHints.contains(path.substringAfterLast('/'), ignoreCase = true)

            val remainingCharsBudget = (budget.maxTotalChars - totalCharsAccumulated).coerceAtLeast(0)
            val effectiveCharLimit = minOf(budget.maxFileContentChars, remainingCharsBudget)

            val (finalContent, fileTruncated) = if (content.length > effectiveCharLimit) {
                content.take(effectiveCharLimit) to true
            } else {
                content to false
            }

            if (fileTruncated) {
                isTruncated = true
                truncationDetails.add("File '$path' truncated from ${content.length} to ${finalContent.length} chars.")
            }

            totalCharsAccumulated += finalContent.length
            fileContexts.add(
                FileContext(
                    path = path,
                    content = finalContent,
                    isTruncated = fileTruncated,
                    isExplicitlyReferenced = isExplicit
                )
            )
        }

        // 2. Curate selected messages within budget
        val messageContexts = recentMessages.takeLast(budget.maxMessages).map {
            SelectedMessageContext(role = it.role.name, content = it.textSummary())
        }
        if (recentMessages.size > budget.maxMessages) {
            isTruncated = true
            val dropped = recentMessages.size - budget.maxMessages
            truncationDetails.add("Message history limited to last ${budget.maxMessages} turns ($dropped older turn(s) omitted).")
        }

        // 3. Curate artifacts within budget (preserve required artifacts first)
        val sortedArtifacts = artifacts.sortedWith(compareByDescending { it.isRequired })
        val limitedArtifacts = sortedArtifacts.take(budget.maxArtifacts)
        if (sortedArtifacts.size > budget.maxArtifacts) {
            isTruncated = true
            val dropped = sortedArtifacts.size - budget.maxArtifacts
            truncationDetails.add("Artifacts pruned to budget ($dropped lower priority artifact(s) omitted).")
        }

        // 4. Curate memories within budget (highest priority first)
        val sortedMemories = memories.sortedWith(compareByDescending { it.priority })
        val limitedMemories = sortedMemories.take(budget.maxMemoryItems)
        if (sortedMemories.size > budget.maxMemoryItems) {
            isTruncated = true
            val dropped = sortedMemories.size - budget.maxMemoryItems
            truncationDetails.add("Memories pruned to budget ($dropped excess item(s) omitted).")
        }

        val envelope = ContextEnvelope(
            taskId = taskId,
            workflowId = workflowId,
            projectId = projectId,
            userIntent = userIntent,
            taskObjective = taskObjective,
            relevantFiles = fileContexts,
            requirements = requirements,
            references = limitedArtifacts,
            previousDecisions = previousDecisions,
            constraints = constraints,
            executionConstraints = executionConstraints,
            privacyRequirements = privacyRequirements,
            availableCapabilities = availableCapabilities,
            expectedOutput = expectedOutput,
            selectedMessages = messageContexts,
            selectedMemories = limitedMemories,
            systemInstruction = systemInstruction,
            tools = tools,
            currentWorkflowStep = currentWorkflowStep,
            workflowStateSummary = workflowStateSummary,
            isTruncated = isTruncated,
            truncationDetails = truncationDetails
        )

        // 5. Emit events onto EventBus
        val estimatedTokens = (totalCharsAccumulated / 4) + (envelope.totalItemsCount() * 15)
        eventBus?.tryPublish(
            HostEvent.ContextBuilt(
                taskId = taskId,
                itemsCount = envelope.totalItemsCount(),
                promptTokensEstimate = estimatedTokens
            )
        )

        if (isTruncated) {
            eventBus?.tryPublish(
                HostEvent.ContextTruncated(
                    taskId = taskId,
                    reason = truncationDetails.joinToString("; "),
                    droppedCount = truncationDetails.size
                )
            )
        }

        return envelope
    }
}
