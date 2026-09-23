package com.example.core.model.fleet

/**
 * Specialized model capability types supported across the Morph model fleet.
 * A single model profile may advertise multiple supported capabilities.
 */
enum class ModelCapabilityType {
    TEXT_GENERATION,
    REASONING,
    VISION,
    IMAGE_GENERATION,
    SPEECH_TO_TEXT,
    TEXT_TO_SPEECH,
    AUDIO_ANALYSIS,
    EMBEDDING,
    CODE_GENERATION,
    CODE_ANALYSIS,
    AGENTIC_PLANNING,
    CLASSIFICATION,
    ROUTING,
    STRUCTURED_OUTPUT
}

/**
 * Execution location where inference occurs.
 * Invariant: LOCAL_OFFLINE guarantees zero network dependency for inference.
 */
enum class ExecutionLocation {
    LOCAL_OFFLINE,
    LOCAL_ONLINE,
    REMOTE_API,
    HYBRID
}

/**
 * Operational latency classification.
 */
enum class LatencyClass {
    LOW,        // Suitable for real-time interactions, typing assistance
    BALANCED,   // Standard interactive turn
    BATCH       // Deep reasoning, heavy generation, background workflows
}

/**
 * Model output quality tier.
 */
enum class QualityClass {
    DRAFT,
    STANDARD,
    ADVANCED,
    FRONTIER
}

/**
 * Cost classification of model execution.
 */
enum class CostClass {
    FREE_LOCAL, // On-device weights, zero API expense
    LOW_COST,   // Economical API tier
    PREMIUM     // High-cost frontier tier
}

/**
 * Operational health of a model runtime or endpoint.
 */
enum class ModelHealthState {
    HEALTHY,
    DEGRADED,
    UNAVAILABLE,
    UNKNOWN
}

/**
 * Detailed provider and endpoint health lifecycle states.
 */
enum class ProviderHealth {
    AVAILABLE,
    UNAVAILABLE,
    CONFIGURATION_REQUIRED,
    LOADING,
    OFFLINE,
    RATE_LIMITED,
    ERROR,
    DISABLED
}

/**
 * Model execution provenance tracking record.
 * Details exactly which model, provider, version, and location performed inference.
 */
data class ModelExecutionProvenance(
    val modelId: String,
    val providerId: String,
    val modelVersion: String = "1.0",
    val taskId: String,
    val workflowId: String? = null,
    val timestamp: Long = System.currentTimeMillis(),
    val contextReferences: List<String> = emptyList(),
    val executionLocation: ExecutionLocation = ExecutionLocation.REMOTE_API
)

/**
 * Provider-neutral descriptor of an AI model within the Morph fleet.
 * Fully decouples Morph from any specific vendor, cloud service, or local runtime.
 */
data class ModelProfile(
    val modelId: String,
    val displayName: String,
    val providerId: String,
    val runtimeId: String = "native",
    val version: String = "1.0",
    val supportedCapabilities: Set<ModelCapabilityType> = setOf(ModelCapabilityType.TEXT_GENERATION),
    val executionLocation: ExecutionLocation = ExecutionLocation.REMOTE_API,
    val availability: Boolean = true,
    val offlineSupport: Boolean = (executionLocation == ExecutionLocation.LOCAL_OFFLINE),
    val streamingSupport: Boolean = true,
    val structuredOutputSupport: Boolean = false,
    val toolCallingSupport: Boolean = false,
    val estimatedMemoryRequirementMb: Int? = null,
    val contextWindowTokens: Int = 8192,
    val latencyClass: LatencyClass = LatencyClass.BALANCED,
    val qualityClass: QualityClass = QualityClass.STANDARD,
    val costClass: CostClass = CostClass.LOW_COST,
    val specialization: String? = null,
    val supportedTaskTypes: Set<String> = setOf("TEXT_GENERATION"),
    val supportedInputTypes: Set<String> = setOf("text"),
    val supportedOutputTypes: Set<String> = setOf("text"),
    val configuration: Map<String, Any?> = emptyMap(),
    val metadata: Map<String, String> = emptyMap(),
    val healthState: ModelHealthState = ModelHealthState.HEALTHY
) {
    /**
     * Helper to verify if this profile satisfies a given capability requirement.
     */
    fun supports(capability: ModelCapabilityType): Boolean =
        supportedCapabilities.contains(capability)

    /**
     * Helper to verify if this profile satisfies offline constraints.
     */
    fun isOfflineCapable(): Boolean =
        offlineSupport || executionLocation == ExecutionLocation.LOCAL_OFFLINE
}

/**
 * Future model optimization policy contract.
 * Governs prompt templating, quantization preferences, and resource budgets.
 */
data class ModelOptimizationPolicy(
    val quantization: String? = null,
    val maxOutputTokens: Int? = null,
    val temperature: Float = 0.7f,
    val topP: Float? = null,
    val topK: Int? = null,
    val systemPromptProfile: String? = null,
    val toolAvailability: Boolean = true,
    val cpuGpuNpuPreference: String = "AUTO",
    val latencyPreference: LatencyClass? = null,
    val qualityPreference: QualityClass? = null
)

/**
 * Model Catalog entry representing an external or discoverable model recommendation.
 * Invariant: Model catalog recommendations are purely advisory and cannot bypass Morph security.
 */
data class ModelCatalogEntry(
    val modelId: String,
    val name: String,
    val source: String, // e.g., "HuggingFace", "Google", "Local"
    val license: String,
    val version: String,
    val supportedArchitectures: List<String> = listOf("arm64-v8a"),
    val runtime: String = "onnx",
    val hardwareRequirements: String = "4GB RAM",
    val modalities: List<String> = listOf("text"),
    val downloadSizeBytes: Long? = null,
    val quantization: String? = "Q4_K_M",
    val offlineCapability: Boolean = true,
    val securityStatus: String = "VERIFIED_ADVISORY",
    val recommendedForTasks: List<String> = emptyList()
)

/**
 * Model Catalog provider contract.
 * Separates Morph core from discoverable/updated model recommendations.
 */
interface ModelCatalog {
    fun listCatalog(): List<ModelCatalogEntry>
    fun getRecommendations(taskType: String): List<ModelCatalogEntry>
}

/**
 * Default in-memory catalog containing initial advisory recommendations.
 */
class DefaultModelCatalog(
    private val entries: List<ModelCatalogEntry> = emptyList()
) : ModelCatalog {
    override fun listCatalog(): List<ModelCatalogEntry> = entries
    override fun getRecommendations(taskType: String): List<ModelCatalogEntry> =
        entries.filter { it.recommendedForTasks.contains(taskType) }
}
