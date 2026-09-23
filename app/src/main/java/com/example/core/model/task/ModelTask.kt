package com.example.core.model.task

import com.example.core.context.ContextEnvelope
import com.example.core.model.GenerationParameters
import com.example.core.model.ModelRequest
import com.example.core.model.fleet.CostClass
import com.example.core.model.fleet.ExecutionLocation
import com.example.core.model.fleet.ModelCapabilityType
import com.example.core.model.fleet.QualityClass
import java.util.UUID

/**
 * Execution policy governing constraints for a model task.
 */
data class ExecutionPolicy(
    val requireOffline: Boolean = false,
    val requireRemote: Boolean = false,
    val latencyCritical: Boolean = false,
    val maxCostClass: CostClass? = null,
    val minQualityClass: QualityClass? = null
) {
    companion object {
        val DEFAULT = ExecutionPolicy()
        val OFFLINE_STRICT = ExecutionPolicy(requireOffline = true)
        val REMOTE_STRICT = ExecutionPolicy(requireRemote = true)
        val LATENCY_CRITICAL = ExecutionPolicy(latencyCritical = true)
    }
}

/**
 * Fallback policy if the primary candidate model fails or is unavailable.
 */
enum class FallbackPolicy {
    ALLOW_FALLBACK,
    STRICT_FAIL,
    ALLOW_DEGRADED
}

/**
 * Structured model task abstraction.
 * Decouples the Orchestrator and Workflow Engine from vendor-specific request objects.
 */
data class ModelTask(
    val taskId: String = UUID.randomUUID().toString(),
    val taskType: String = "TEXT_GENERATION",
    val input: String,
    val contextEnvelope: ContextEnvelope? = null,
    val requestedCapabilities: Set<ModelCapabilityType> = setOf(ModelCapabilityType.TEXT_GENERATION),
    val constraints: List<String> = emptyList(),
    val priority: Int = 0,
    val executionPolicy: ExecutionPolicy = ExecutionPolicy.DEFAULT,
    val preferredLocation: ExecutionLocation? = null,
    val fallbackPolicy: FallbackPolicy = FallbackPolicy.ALLOW_FALLBACK,
    val authorizationContext: String = "morph.system",
    val expectedOutputType: String = "TEXT",
    val preferredModelId: String? = null,
    val parameters: GenerationParameters = GenerationParameters()
) {
    /**
     * Converts this structured task into an executable ModelRequest
     * while cleanly scoping context from the ContextEnvelope.
     */
    fun toModelRequest(): ModelRequest {
        val promptBuilder = StringBuilder()

        // 1. Prepend structured context envelope if available
        if (contextEnvelope != null) {
            val ctxString = contextEnvelope.toPromptContext()
            if (ctxString.isNotBlank()) {
                promptBuilder.appendLine(ctxString)
                promptBuilder.appendLine("\n--- Task Instruction ---")
            }
        }

        promptBuilder.append(input)

        // 2. Derive system instruction
        val sysInstruction = contextEnvelope?.systemInstruction

        // 3. Derive tools
        val tools = contextEnvelope?.tools ?: emptyList()

        return ModelRequest(
            prompt = promptBuilder.toString(),
            systemInstruction = sysInstruction,
            conversationHistory = emptyList(), // History is selectively represented in ContextEnvelope
            tools = tools,
            parameters = parameters,
            preferredModelId = preferredModelId,
            requireOffline = executionPolicy.requireOffline
        )
    }
}
