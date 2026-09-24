package com.example.core.model.fleet

/**
 * Honest lifecycle states for locally installed models (Section 37).
 */
enum class LocalModelStatus {
    DISCOVERED,
    CONFIGURATION_REQUIRED,
    LOADING,
    READY,
    OFFLINE,
    UNAVAILABLE,
    ERROR,
    DISABLED
}

/**
 * Representation of a locally installed model definition.
 * Decoupled from runtime inference engine until native weights/libraries are provisioned.
 */
data class InstalledLocalModel(
    val modelId: String,
    val version: String,
    val capabilities: Set<ModelCapabilityType> = setOf(ModelCapabilityType.TEXT_GENERATION),
    val executionLocation: ExecutionLocation = ExecutionLocation.LOCAL_OFFLINE,
    val runtimeType: String = "GGUF/llama.cpp",
    val modelPath: String = "/workspace/models",
    val hardwareRequirements: String = "RAM: 4GB, CPU/NPU",
    val contextLimits: Int = 2048,
    val status: LocalModelStatus = LocalModelStatus.CONFIGURATION_REQUIRED,
    val health: String = "Awaiting weights configuration",
    val provenance: Map<String, String> = emptyMap()
)
