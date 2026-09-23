package com.example.core.orchestrator

import com.example.core.capability.CapabilityId
import com.example.core.security.RiskLevel
import java.util.UUID

enum class StepStatus {
    PENDING,
    EXECUTING,
    COMPLETED,
    FAILED,
    AWAITING_AUTHORIZATION
}

/**
 * Single step within an execution plan created by the orchestrator.
 */
data class ExecutionStep(
    val id: String = UUID.randomUUID().toString(),
    val description: String,
    val capabilityId: CapabilityId? = null,
    val inputParameters: Map<String, Any?> = emptyMap(),
    val riskLevel: RiskLevel = RiskLevel.LOW,
    val status: StepStatus = StepStatus.PENDING,
    val resultSummary: String? = null
)

/**
 * Deconstructed plan for fulfilling user or system intent.
 */
data class ExecutionPlan(
    val planId: String = UUID.randomUUID().toString(),
    val intent: String,
    val steps: List<ExecutionStep> = emptyList(),
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * Result returned from orchestrator processing.
 */
sealed interface OrchestratorResult {
    data class Completed(
        val responseText: String,
        val plan: ExecutionPlan? = null,
        val executedStepsCount: Int = 0
    ) : OrchestratorResult

    data class AuthorizationRequired(
        val message: String,
        val confirmationToken: String,
        val pendingStep: ExecutionStep
    ) : OrchestratorResult

    data class Error(
        val message: String,
        val throwable: Throwable? = null
    ) : OrchestratorResult
}
