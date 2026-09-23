package com.example.core.workflow

import com.example.core.artifact.Artifact
import com.example.core.capability.CapabilityId
import com.example.core.context.ContextEnvelope
import com.example.core.model.fleet.CostClass
import com.example.core.model.fleet.ExecutionLocation
import com.example.core.model.fleet.ModelCapabilityType
import com.example.core.model.fleet.QualityClass
import com.example.core.model.task.ExecutionPolicy
import com.example.core.model.task.ModelTask
import kotlinx.coroutines.flow.StateFlow
import java.util.UUID

/**
 * Status of a workflow execution with formal state machine transitions.
 */
enum class WorkflowStatus {
    CREATED,
    PLANNED,
    READY,
    PENDING, // Backward compatibility alias for READY
    RUNNING,
    PAUSED,
    WAITING_APPROVAL,
    PAUSED_FOR_APPROVAL, // Backward compatibility alias for WAITING_APPROVAL
    WAITING_RESOURCE,
    COMPLETED,
    FAILED,
    CANCELLED;

    /**
     * Enforces valid workflow state machine transitions.
     */
    fun canTransitionTo(target: WorkflowStatus): Boolean {
        if (this == target) return true
        return when (this) {
            CREATED -> target in setOf(PLANNED, READY, RUNNING, CANCELLED, FAILED)
            PLANNED -> target in setOf(READY, RUNNING, CANCELLED, FAILED)
            READY, PENDING -> target in setOf(RUNNING, CANCELLED, FAILED, PAUSED)
            RUNNING -> target in setOf(
                PAUSED,
                WAITING_APPROVAL,
                PAUSED_FOR_APPROVAL,
                WAITING_RESOURCE,
                COMPLETED,
                FAILED,
                CANCELLED
            )
            PAUSED -> target in setOf(RUNNING, CANCELLED, FAILED)
            WAITING_APPROVAL, PAUSED_FOR_APPROVAL -> target in setOf(RUNNING, CANCELLED, FAILED, PAUSED)
            WAITING_RESOURCE -> target in setOf(RUNNING, CANCELLED, FAILED, PAUSED)
            COMPLETED -> false // Terminal
            FAILED -> target in setOf(READY, RUNNING, CANCELLED) // Allowed on retry/restart
            CANCELLED -> false // Terminal
        }
    }
}

/**
 * Explicit types for workflow steps.
 */
enum class WorkflowStepType {
    MODEL,
    TOOL,
    AGENT,
    ROUTE,
    BRANCH,
    WAIT,
    APPROVAL,
    TRANSFORM,
    VALIDATE,
    FINALIZE,
    LOOP
}

/**
 * Explicit statuses for workflow steps.
 */
enum class WorkflowStepStatus {
    PENDING,
    RUNNING,
    COMPLETED,
    FAILED,
    SKIPPED,
    WAITING_APPROVAL
}

/**
 * Execution safety limits preventing unbounded agentic execution, infinite loops, and runaway resource usage.
 */
data class WorkflowSafetyLimits(
    val maxWorkflowSteps: Int = 25,
    val maxRetriesPerStep: Int = 3,
    val maxTotalRetries: Int = 10,
    val maxModelCalls: Int = 50,
    val maxCapabilityCalls: Int = 50,
    val maxWorkflowDurationMs: Long = 300_000L, // 5 minutes
    val maxParallelism: Int = 4,
    val maxBranching: Int = 5,
    val maxRecursiveDepth: Int = 3
)

/**
 * Execution record tracking individual step history and auditability.
 */
data class WorkflowExecutionRecord(
    val stepId: String,
    val status: String,
    val outputSummary: String,
    val durationMs: Long = 0,
    val timestamp: Long = System.currentTimeMillis()
)

/**
 * Persistent state of a running or completed workflow.
 * Maintained entirely by Morph independent of any model.
 */
data class WorkflowState(
    val workflowId: String,
    val status: WorkflowStatus = WorkflowStatus.PENDING,
    val currentStepId: String? = null,
    val completedStepIds: Set<String> = emptySet(),
    val artifacts: Map<String, Artifact> = emptyMap(),
    val variables: Map<String, Any?> = emptyMap(),
    val history: List<WorkflowExecutionRecord> = emptyList(),
    val pendingApprovalStepId: String? = null,
    val errorMessage: String? = null,
    val modelCallCount: Int = 0,
    val capabilityCallCount: Int = 0,
    val totalRetriesCount: Int = 0,
    val startedAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    /**
     * Safely transitions to a new status with validation.
     * Throws IllegalStateException if transition is disallowed by state machine invariants.
     */
    fun transitionTo(newStatus: WorkflowStatus): WorkflowState {
        if (!status.canTransitionTo(newStatus)) {
            throw IllegalStateException("Invalid workflow state transition: cannot transition from $status to $newStatus")
        }
        return copy(status = newStatus, updatedAt = System.currentTimeMillis())
    }
}

/**
 * Single step within an agentic workflow.
 * Can execute either a ModelTask or a system Capability, with conditional branching,
 * artifact production, dependencies, and fallback.
 */
data class WorkflowStep(
    val stepId: String,
    val title: String,
    val type: WorkflowStepType = WorkflowStepType.MODEL,
    val objective: String = title,
    val description: String = "",
    val modelTask: ModelTask? = null,
    val capabilityId: CapabilityId? = null,
    val capabilityParams: Map<String, Any?> = emptyMap(),
    val dependsOnStepIds: Set<String> = emptySet(),
    val inputArtifacts: List<String> = emptyList(),
    val outputArtifacts: List<String> = emptyList(),
    val condition: ((WorkflowState) -> Boolean)? = null,
    val artifactProducerKey: String? = null,
    val artifactType: String = "GenericArtifact",
    val fallbackStepId: String? = null,
    val requiresApproval: Boolean = false,
    val maxRetries: Int = 1,
    val timeoutMs: Long = 60_000L,
    val loopMaxIterations: Int = 1
) {
    val dependencies: Set<String> get() = dependsOnStepIds
}

/**
 * Complete agentic workflow definition.
 */
data class Workflow(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val objective: String = name,
    val description: String = "",
    val steps: List<WorkflowStep>,
    val initialState: Map<String, Any?> = emptyMap(),
    val contextPolicy: String = "BUDGETED",
    val executionPolicy: String = "STANDARD",
    val approvalPolicy: String = "STANDARD",
    val safetyLimits: WorkflowSafetyLimits = WorkflowSafetyLimits(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val workflowId: String get() = id
}

/**
 * Outcome of executing a workflow or step.
 */
sealed interface WorkflowResult {
    data class Success(
        val workflowId: String,
        val state: WorkflowState,
        val completedStepsCount: Int
    ) : WorkflowResult

    data class PausedForApproval(
        val workflowId: String,
        val stepId: String,
        val state: WorkflowState,
        val rationale: String
    ) : WorkflowResult

    data class Paused(
        val workflowId: String,
        val state: WorkflowState,
        val reason: String
    ) : WorkflowResult

    data class Failure(
        val workflowId: String,
        val failedStepId: String?,
        val state: WorkflowState,
        val error: String
    ) : WorkflowResult

    data class Cancelled(
        val workflowId: String,
        val state: WorkflowState
    ) : WorkflowResult
}

/**
 * Core Morph Agentic Workflow Engine contract.
 * Invariant: Every execution is strictly governed by CapabilityRegistry,
 * SecurityManager, OperationEngine, and EventBus.
 */
interface WorkflowEngine {
    val activeWorkflows: StateFlow<Map<String, WorkflowState>>

    suspend fun executeWorkflow(
        workflow: Workflow,
        state: WorkflowState? = null,
        providedTokens: Set<String> = emptySet()
    ): WorkflowResult

    suspend fun approveStep(
        workflowId: String,
        stepId: String,
        workflow: Workflow,
        providedTokens: Set<String> = emptySet()
    ): WorkflowResult

    suspend fun pauseWorkflow(workflowId: String, reason: String = "User requested pause"): Boolean

    suspend fun resumeWorkflow(
        workflowId: String,
        workflow: Workflow,
        providedTokens: Set<String> = emptySet()
    ): WorkflowResult

    suspend fun cancelWorkflow(workflowId: String): Boolean

    suspend fun retryStep(
        workflowId: String,
        stepId: String,
        workflow: Workflow,
        providedTokens: Set<String> = emptySet()
    ): WorkflowResult
}

/**
 * Workflow Planner interface cleanly separating workflow structuring
 * ("What sequence of work is required?") from model routing ("Which model performs this task?")
 * and capability execution.
 */
interface WorkflowPlanner {
    fun planWorkflow(intent: String, context: ContextEnvelope? = null): Workflow
}

/**
 * Default implementation of WorkflowPlanner that decomposes high-level user intents
 * into sequenced, budgeted workflow steps with explicit dependencies and artifact handoffs.
 */
class DefaultWorkflowPlanner : WorkflowPlanner {
    override fun planWorkflow(intent: String, context: ContextEnvelope?): Workflow {
        val workflowId = "wf-${UUID.randomUUID().toString().take(8)}"
        val steps = mutableListOf<WorkflowStep>()

        // Step 1: Analysis & Requirement Extraction
        steps.add(
            WorkflowStep(
                stepId = "step_analysis",
                title = "Intent & Context Analysis",
                type = WorkflowStepType.MODEL,
                objective = "Analyze requirements and constraints for intent: $intent",
                modelTask = ModelTask(
                    taskId = "task_analysis_$workflowId",
                    input = "Analyze user intent and produce requirements: $intent",
                    contextEnvelope = context,
                    requestedCapabilities = setOf(ModelCapabilityType.TEXT_GENERATION),
                    executionPolicy = ExecutionPolicy(minQualityClass = QualityClass.STANDARD)
                ),
                artifactProducerKey = "analysis_spec",
                artifactType = "AppSpecification"
            )
        )

        // Step 2: Implementation / Execution Plan
        steps.add(
            WorkflowStep(
                stepId = "step_execution",
                title = "Plan Formulation & Execution",
                type = WorkflowStepType.MODEL,
                objective = "Formulate execution response based on analysis specification",
                dependsOnStepIds = setOf("step_analysis"),
                inputArtifacts = listOf("analysis_spec"),
                modelTask = ModelTask(
                    taskId = "task_exec_$workflowId",
                    input = "Using the analysis specification, produce the final result for: $intent",
                    requestedCapabilities = setOf(ModelCapabilityType.TEXT_GENERATION),
                    executionPolicy = ExecutionPolicy.DEFAULT
                ),
                artifactProducerKey = "final_output",
                artifactType = "FinalResult"
            )
        )

        // Step 3: Validation Step
        steps.add(
            WorkflowStep(
                stepId = "step_validate",
                title = "Output Validation & Review",
                type = WorkflowStepType.VALIDATE,
                objective = "Validate the final result against requirements",
                dependsOnStepIds = setOf("step_execution"),
                inputArtifacts = listOf("final_output"),
                modelTask = ModelTask(
                    taskId = "task_validate_$workflowId",
                    input = "Verify whether the output fulfills the requirements: $intent",
                    executionPolicy = ExecutionPolicy(maxCostClass = CostClass.FREE_LOCAL)
                ),
                artifactProducerKey = "validation_report",
                artifactType = "ReviewReport"
            )
        )

        return Workflow(
            id = workflowId,
            name = "Workflow for $intent",
            objective = intent,
            steps = steps
        )
    }
}
