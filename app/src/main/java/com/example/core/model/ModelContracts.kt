package com.example.core.model

import com.example.core.conversation.ChatMessage
import com.example.core.model.fleet.ExecutionLocation
import com.example.core.model.fleet.ModelCapabilityType
import com.example.core.model.fleet.ModelProfile
import kotlinx.coroutines.flow.Flow

/**
 * Explicit classification of provider implementation maturity.
 * Truthfully distinguishes between real inference, partial implementations,
 * and diagnostic/test stubs.
 */
enum class ProviderClassification {
    REAL,
    PARTIAL,
    STUB,
    UNIMPLEMENTED,
    NOT_APPLICABLE
}

/**
 * Model specifications and capabilities.
 */
data class ModelDescriptor(
    val id: String,
    val name: String,
    val providerId: String,
    val contextWindowTokens: Int = 8192,
    val isLocal: Boolean = false,
    val supportsMultimodal: Boolean = false,
    val supportsStreaming: Boolean = true,
    val supportsTools: Boolean = false
)

/**
 * Structured generation parameters for model requests.
 */
data class GenerationParameters(
    val temperature: Float = 0.7f,
    val topP: Float? = null,
    val topK: Int? = null,
    val maxOutputTokens: Int? = null,
    val stopSequences: List<String> = emptyList()
)

/**
 * Tool definition contract for model function calling.
 */
data class ModelToolDeclaration(
    val name: String,
    val description: String,
    val parametersJsonSchema: String = "{}",
    val capabilityId: com.example.core.capability.CapabilityId = com.example.core.capability.CapabilityId(name),
    val riskLevel: com.example.core.security.RiskLevel = com.example.core.security.RiskLevel.LOW,
    val requiresUserAuthorization: Boolean = (riskLevel == com.example.core.security.RiskLevel.HIGH || riskLevel == com.example.core.security.RiskLevel.CRITICAL),
    val isAvailable: Boolean = true,
    val executionMode: com.example.core.capability.ExecutionMode = com.example.core.capability.ExecutionMode.ASYNC
)

/**
 * Tool call invocation returned by a model.
 */
data class ModelToolCall(
    val callId: String,
    val functionName: String,
    val argumentsJson: String
)

/**
 * Multimodal input part for future media capabilities.
 */
sealed interface ModelContentPart {
    data class Text(val text: String) : ModelContentPart
    data class Media(val mimeType: String, val base64Data: String) : ModelContentPart
}

/**
 * Comprehensive model generation request.
 */
data class ModelRequest(
    val prompt: String,
    val systemInstruction: String? = null,
    val conversationHistory: List<ChatMessage> = emptyList(),
    val multimodalParts: List<ModelContentPart> = emptyList(),
    val tools: List<ModelToolDeclaration> = emptyList(),
    val parameters: GenerationParameters = GenerationParameters(),
    val preferredModelId: String? = null,
    val requireOffline: Boolean = false,
    val metadata: Map<String, String> = emptyMap()
) {
    /**
     * Backward-compatible convenience constructor.
     */
    constructor(
        prompt: String,
        systemInstruction: String? = null,
        temperature: Float = 0.7f,
        preferredModelId: String? = null,
        requireOffline: Boolean = false
    ) : this(
        prompt = prompt,
        systemInstruction = systemInstruction,
        conversationHistory = emptyList(),
        multimodalParts = emptyList(),
        tools = emptyList(),
        parameters = GenerationParameters(temperature = temperature),
        preferredModelId = preferredModelId,
        requireOffline = requireOffline,
        metadata = emptyMap()
    )

    val temperature: Float get() = parameters.temperature
}

/**
 * Streaming response chunk emitted by ModelProvider.
 */
sealed interface ModelResponseChunk {
    val text: String
    val isDone: Boolean
    val metadata: Map<String, String> get() = emptyMap()

    data class Chunk(
        override val text: String,
        override val isDone: Boolean = false,
        override val metadata: Map<String, String> = emptyMap()
    ) : ModelResponseChunk

    data class ToolCall(
        val toolCall: ModelToolCall,
        override val isDone: Boolean = false,
        override val metadata: Map<String, String> = emptyMap()
    ) : ModelResponseChunk {
        override val text: String = ""
    }

    data class Error(
        val message: String,
        val throwable: Throwable? = null,
        override val metadata: Map<String, String> = emptyMap()
    ) : ModelResponseChunk {
        override val text: String = ""
        override val isDone: Boolean = true
    }
}

/**
 * Swappable interface for AI Model Providers.
 * Vendor-neutral contract supporting cloud, local, and on-device runtimes.
 */
interface ModelProvider {
    val providerId: String
    val name: String
    val classification: ProviderClassification
    val isAvailable: Boolean

    fun listModels(): List<ModelDescriptor>
    fun generateStream(request: ModelRequest): Flow<ModelResponseChunk>

    /**
     * Exposes provider-neutral ModelProfile fleet descriptors.
     * Defaults to mapping from legacy ModelDescriptor for backward compatibility.
     */
    fun listProfiles(): List<ModelProfile> = listModels().map { descriptor ->
        ModelProfile(
            modelId = descriptor.id,
            displayName = descriptor.name,
            providerId = providerId,
            contextWindowTokens = descriptor.contextWindowTokens,
            executionLocation = if (descriptor.isLocal) ExecutionLocation.LOCAL_OFFLINE else ExecutionLocation.REMOTE_API,
            availability = isAvailable,
            supportedCapabilities = buildSet {
                add(ModelCapabilityType.TEXT_GENERATION)
                if (descriptor.supportsMultimodal) add(ModelCapabilityType.VISION)
                if (descriptor.supportsTools) add(ModelCapabilityType.STRUCTURED_OUTPUT)
            }
        )
    }
}
