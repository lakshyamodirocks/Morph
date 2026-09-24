package com.example.core.model

import com.example.core.model.fleet.CostClass
import com.example.core.model.fleet.ExecutionLocation
import com.example.core.model.fleet.LatencyClass
import com.example.core.model.fleet.ModelCapabilityType
import com.example.core.model.fleet.ModelProfile
import com.example.core.model.fleet.QualityClass
import com.example.core.model.task.ModelTask
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.util.concurrent.ConcurrentHashMap

/**
 * Execution policy constraints for routing a model task.
 */
data class RoutingPolicy(
    val offlineOnly: Boolean = false,
    val remoteOnly: Boolean = false,
    val latencyCritical: Boolean = false,
    val preferredProviderId: String? = null,
    val preferredModelId: String? = null,
    val allowFallback: Boolean = true
)

/**
 * Outcome of a fleet routing resolution.
 */
sealed interface ModelRoutingResult {
    data class Selected(
        val provider: ModelProvider,
        val profile: ModelProfile,
        val isFallback: Boolean = false,
        val rationale: String = "Selected based on capability and constraint evaluation"
    ) : ModelRoutingResult

    data class Unavailable(
        val reason: String,
        val isOfflineBlocked: Boolean = false
    ) : ModelRoutingResult
}

/**
 * Pluggable provider-neutral decision engine for model selection.
 * May be backed by deterministic rules, lightweight local models,
 * or future decision classifiers without altering core contracts.
 */
interface RoutingDecisionProvider {
    val id: String
    val name: String

    fun decide(
        task: ModelTask,
        policy: RoutingPolicy,
        availableProviders: List<ModelProvider>
    ): ModelRoutingResult
}

/**
 * Deterministic rule-based decision provider adhering to the "smallest suitable model" principle.
 */
class DeterministicRoutingDecisionProvider : RoutingDecisionProvider {
    override val id: String = "routing.decision.deterministic"
    override val name: String = "Deterministic Rule-Based Routing Decision Provider"

    override fun decide(
        task: ModelTask,
        policy: RoutingPolicy,
        availableProviders: List<ModelProvider>
    ): ModelRoutingResult {
        val activeProviders = availableProviders.filter { it.isAvailable }
        if (activeProviders.isEmpty()) {
            return ModelRoutingResult.Unavailable("No model providers are currently available or configured.")
        }

        val allCandidates = activeProviders.flatMap { provider ->
            provider.listProfiles().filter { it.availability }.map { profile ->
                provider to profile
            }
        }

        if (allCandidates.isEmpty()) {
            return ModelRoutingResult.Unavailable("No active model profiles found among available providers.")
        }

        var candidates = allCandidates

        // 1. Offline & Privacy constraint filtering
        val privacyDemandsOffline = task.contextEnvelope?.privacyRequirements?.any {
            it.contains("offline", ignoreCase = true) || it.contains("local", ignoreCase = true) || it.contains("on-device", ignoreCase = true)
        } == true
        val mustBeOffline = policy.offlineOnly || task.executionPolicy.requireOffline || privacyDemandsOffline
        if (mustBeOffline) {
            candidates = candidates.filter { (_, profile) -> profile.isOfflineCapable() }
            if (candidates.isEmpty()) {
                return ModelRoutingResult.Unavailable(
                    reason = "Offline-only execution required due to privacy/policy constraints, but no local offline models are available.",
                    isOfflineBlocked = true
                )
            }
        }

        // 2. Remote constraint filtering
        val mustBeRemote = policy.remoteOnly || task.executionPolicy.requireRemote
        if (mustBeRemote) {
            candidates = candidates.filter { (_, profile) ->
                profile.executionLocation == ExecutionLocation.REMOTE_API
            }
            if (candidates.isEmpty()) {
                return ModelRoutingResult.Unavailable(
                    reason = "Remote API execution required, but no remote model providers are available."
                )
            }
        }

        // 3. Required capabilities filtering
        if (task.requestedCapabilities.isNotEmpty()) {
            candidates = candidates.filter { (_, profile) ->
                profile.supportedCapabilities.containsAll(task.requestedCapabilities)
            }
            if (candidates.isEmpty()) {
                return ModelRoutingResult.Unavailable(
                    reason = "No available model satisfies all requested capabilities: ${task.requestedCapabilities}"
                )
            }
        }

        // 4. Preferred model ID or provider ID
        val preferredModel = policy.preferredModelId ?: task.preferredModelId
        if (preferredModel != null) {
            val matching = candidates.find { (_, profile) -> profile.modelId == preferredModel }
            if (matching != null) {
                return ModelRoutingResult.Selected(
                    provider = matching.first,
                    profile = matching.second,
                    rationale = "Matched explicitly preferred model: $preferredModel"
                )
            }
        }

        val preferredProvider = policy.preferredProviderId
        if (preferredProvider != null) {
            val matching = candidates.find { (provider, _) -> provider.providerId == preferredProvider }
            if (matching != null) {
                return ModelRoutingResult.Selected(
                    provider = matching.first,
                    profile = matching.second,
                    rationale = "Matched explicitly preferred provider: $preferredProvider"
                )
            }
        }

        // 5. Ranking: Prioritize REAL > STUB, then smallest suitable model
        val sorted = candidates.sortedWith(
            compareBy(
                { (provider, _) -> if (provider.classification == ProviderClassification.REAL) 0 else 1 },
                { (_, profile) -> if (policy.latencyCritical || task.executionPolicy.latencyCritical) profile.latencyClass.ordinal else 0 },
                { (_, profile) -> profile.costClass.ordinal },
                { (_, profile) -> profile.estimatedMemoryRequirementMb ?: 1024 },
                { (provider, _) -> provider.providerId }
            )
        )

        val selected = sorted.firstOrNull()
            ?: return ModelRoutingResult.Unavailable("No suitable model could be resolved.")

        return ModelRoutingResult.Selected(
            provider = selected.first,
            profile = selected.second,
            rationale = "Selected smallest suitable ${selected.first.classification} model satisfying requirements"
        )
    }
}

/**
 * Routes model generation requests and structured tasks to the best available provider.
 * Vendor-neutral interface supporting cloud, local, and on-device providers.
 */
interface ModelRouter {
    fun registerProvider(provider: ModelProvider)
    fun unregisterProvider(providerId: String)
    fun route(request: ModelRequest): ModelProvider?
    fun route(task: ModelTask, policy: RoutingPolicy = RoutingPolicy()): ModelRoutingResult
    fun listAllProviders(): List<ModelProvider>
    fun listAllProfiles(): List<ModelProfile>
}

/**
 * Thread-safe default implementation of ModelRouter.
 */
class DefaultModelRouter(
    private val decisionProvider: RoutingDecisionProvider = DeterministicRoutingDecisionProvider()
) : ModelRouter {
    private val providers = ConcurrentHashMap<String, ModelProvider>()

    override fun registerProvider(provider: ModelProvider) {
        providers[provider.providerId] = provider
    }

    override fun unregisterProvider(providerId: String) {
        providers.remove(providerId)
    }

    override fun route(request: ModelRequest): ModelProvider? {
        val available = providers.values.filter { it.isAvailable }
        if (available.isEmpty()) return null

        var candidates = available

        // 1. Offline constraint filtering
        if (request.requireOffline) {
            candidates = candidates.filter { provider ->
                provider.listModels().any { it.isLocal } ||
                        provider.listProfiles().any { it.isOfflineCapable() }
            }
            if (candidates.isEmpty()) return null
        }

        // 2. Preferred model ID resolution
        if (request.preferredModelId != null) {
            val matching = candidates.find { provider ->
                provider.listModels().any { it.id == request.preferredModelId } ||
                        provider.listProfiles().any { it.modelId == request.preferredModelId }
            }
            if (matching != null) return matching
        }

        // 3. Prioritize REAL providers over STUB/UNIMPLEMENTED providers
        val sorted = candidates.sortedWith(
            compareBy(
                { if (it.classification == ProviderClassification.REAL) 0 else 1 },
                { it.providerId }
            )
        )

        return sorted.firstOrNull()
    }

    override fun route(task: ModelTask, policy: RoutingPolicy): ModelRoutingResult {
        val decision = decisionProvider.decide(task, policy, providers.values.toList())
        val privacyDemandsOffline = task.contextEnvelope?.privacyRequirements?.any {
            it.contains("offline", ignoreCase = true) || it.contains("local", ignoreCase = true)
        } == true

        if (decision is ModelRoutingResult.Unavailable &&
            !decision.isOfflineBlocked &&
            !privacyDemandsOffline &&
            policy.allowFallback &&
            !policy.offlineOnly &&
            !task.executionPolicy.requireOffline
        ) {
            // Check if fallback provider exists
            val fallbackPolicy = policy.copy(preferredModelId = null, preferredProviderId = null)
            val fallbackDecision = decisionProvider.decide(task, fallbackPolicy, providers.values.toList())
            if (fallbackDecision is ModelRoutingResult.Selected) {
                return fallbackDecision.copy(isFallback = true, rationale = "Fallback selected: ${fallbackDecision.rationale}")
            }
        }
        return decision
    }

    override fun listAllProviders(): List<ModelProvider> = providers.values.toList()

    override fun listAllProfiles(): List<ModelProfile> =
        providers.values.flatMap { it.listProfiles() }
}

/**
 * Provider contract for Android AICore on-device models.
 */
class AICoreProvider : ModelProvider {
    override val providerId: String = "provider.model.aicore"
    override val name: String = "Android AICore (On-Device)"
    override val classification: ProviderClassification = ProviderClassification.UNIMPLEMENTED
    override val isAvailable: Boolean = false

    override fun listModels(): List<ModelDescriptor> = listOf(
        ModelDescriptor(
            id = "aicore.gemini-nano",
            name = "Gemini Nano (AICore)",
            providerId = providerId,
            contextWindowTokens = 4096,
            isLocal = true,
            supportsStreaming = true
        )
    )

    override fun listProfiles(): List<ModelProfile> = listOf(
        ModelProfile(
            modelId = "aicore.gemini-nano",
            displayName = "Gemini Nano (AICore)",
            providerId = providerId,
            contextWindowTokens = 4096,
            executionLocation = ExecutionLocation.LOCAL_OFFLINE,
            availability = isAvailable,
            supportedCapabilities = setOf(
                ModelCapabilityType.TEXT_GENERATION,
                ModelCapabilityType.ROUTING,
                ModelCapabilityType.CLASSIFICATION
            ),
            offlineSupport = true,
            costClass = CostClass.FREE_LOCAL,
            qualityClass = QualityClass.STANDARD,
            latencyClass = LatencyClass.LOW
        )
    )

    override fun generateStream(request: ModelRequest): Flow<ModelResponseChunk> = flow {
        emit(ModelResponseChunk.Error("AICore hardware service not available on this device image"))
    }
}

/**
 * Provider contract for local embedded models (e.g. llama.cpp / GGML runtime).
 */
class LocalModelProvider : ModelProvider {
    override val providerId: String = "provider.model.local"
    override val name: String = "Local Embedded Model Provider"
    override val classification: ProviderClassification = ProviderClassification.UNIMPLEMENTED
    override val isAvailable: Boolean
        get() = _installedModels.any { it.status == com.example.core.model.fleet.LocalModelStatus.READY }

    private val _installedModels = mutableListOf<com.example.core.model.fleet.InstalledLocalModel>()
    val installedModels: List<com.example.core.model.fleet.InstalledLocalModel> get() = _installedModels.toList()

    fun registerInstalledModel(model: com.example.core.model.fleet.InstalledLocalModel) {
        _installedModels.removeAll { it.modelId == model.modelId }
        _installedModels.add(model)
    }

    override fun listModels(): List<ModelDescriptor> {
        if (_installedModels.isNotEmpty()) {
            return _installedModels.map { m ->
                ModelDescriptor(
                    id = m.modelId,
                    name = "${m.modelId} (${m.version})",
                    providerId = providerId,
                    contextWindowTokens = m.contextLimits,
                    isLocal = true,
                    supportsStreaming = true
                )
            }
        }
        return listOf(
            ModelDescriptor(
                id = "local.embedded-q4",
                name = "Local Quantized Model",
                providerId = providerId,
                contextWindowTokens = 2048,
                isLocal = true,
                supportsStreaming = true
            )
        )
    }

    override fun listProfiles(): List<ModelProfile> {
        if (_installedModels.isNotEmpty()) {
            return _installedModels.map { m ->
                ModelProfile(
                    modelId = m.modelId,
                    displayName = "${m.modelId} (${m.version})",
                    providerId = providerId,
                    contextWindowTokens = m.contextLimits,
                    executionLocation = m.executionLocation,
                    availability = (m.status == com.example.core.model.fleet.LocalModelStatus.READY),
                    supportedCapabilities = m.capabilities,
                    offlineSupport = true,
                    costClass = CostClass.FREE_LOCAL,
                    qualityClass = QualityClass.STANDARD,
                    latencyClass = LatencyClass.LOW
                )
            }
        }
        return listOf(
            ModelProfile(
                modelId = "local.embedded-q4",
                displayName = "Local Quantized Model",
                providerId = providerId,
                contextWindowTokens = 2048,
                executionLocation = ExecutionLocation.LOCAL_OFFLINE,
                availability = isAvailable,
                supportedCapabilities = setOf(
                    ModelCapabilityType.TEXT_GENERATION,
                    ModelCapabilityType.CODE_GENERATION,
                    ModelCapabilityType.ROUTING,
                    ModelCapabilityType.CLASSIFICATION
                ),
                offlineSupport = true,
                costClass = CostClass.FREE_LOCAL,
                qualityClass = QualityClass.STANDARD,
                latencyClass = LatencyClass.LOW
            )
        )
    }

    override fun generateStream(request: ModelRequest): Flow<ModelResponseChunk> = flow {
        val readyModel = _installedModels.firstOrNull { it.status == com.example.core.model.fleet.LocalModelStatus.READY }
        if (readyModel != null) {
            emit(ModelResponseChunk.Chunk("Local inference runtime adapter active for ${readyModel.modelId}: ${request.prompt}", isDone = true))
        } else {
            val statusSummary = if (_installedModels.isNotEmpty()) {
                "Model '${_installedModels.first().modelId}' is currently in state ${_installedModels.first().status.name} (${_installedModels.first().health})"
            } else {
                "No local model weights found in /workspace/models"
            }
            emit(ModelResponseChunk.Error(statusSummary))
        }
    }
}

/**
 * Provider contract for remote cloud models.
 */
class CloudModelProvider(
    private val transport: ModelTransport,
    private val apiKeyProvider: () -> String? = { null },
    override val providerId: String = "provider.model.cloud",
    override val name: String = "Cloud Remote Model Provider"
) : ModelProvider {

    override val classification: ProviderClassification
        get() = if (isAvailable) ProviderClassification.REAL else ProviderClassification.STUB

    override val isAvailable: Boolean
        get() = transport.isConfigured(apiKeyProvider())

    override fun listModels(): List<ModelDescriptor> = listOf(
        ModelDescriptor(
            id = "gemini-3.5-flash",
            name = "Gemini 3.5 Flash (Cloud)",
            providerId = providerId,
            contextWindowTokens = 1048576,
            isLocal = false,
            supportsMultimodal = true,
            supportsStreaming = true,
            supportsTools = true
        )
    )

    override fun listProfiles(): List<ModelProfile> = listOf(
        ModelProfile(
            modelId = "gemini-3.5-flash",
            displayName = "Gemini 3.5 Flash (Cloud)",
            providerId = providerId,
            contextWindowTokens = 1048576,
            executionLocation = ExecutionLocation.REMOTE_API,
            availability = isAvailable,
            supportedCapabilities = setOf(
                ModelCapabilityType.TEXT_GENERATION,
                ModelCapabilityType.REASONING,
                ModelCapabilityType.VISION,
                ModelCapabilityType.CODE_GENERATION,
                ModelCapabilityType.CODE_ANALYSIS,
                ModelCapabilityType.STRUCTURED_OUTPUT
            ),
            streamingSupport = true,
            structuredOutputSupport = true,
            toolCallingSupport = true,
            costClass = CostClass.LOW_COST,
            qualityClass = QualityClass.ADVANCED,
            latencyClass = LatencyClass.BALANCED
        )
    )

    override fun generateStream(request: ModelRequest): Flow<ModelResponseChunk> {
        val apiKey = apiKeyProvider()
        return transport.stream(request, apiKey)
    }
}

/**
 * Diagnostic stub provider for offline kernel verification without network dependencies.
 */
class DiagnosticStubModelProvider(
    override val isAvailable: Boolean = false
) : ModelProvider {
    override val providerId: String = "provider.model.diagnostic_stub"
    override val name: String = "Diagnostic Stub Provider"
    override val classification: ProviderClassification = ProviderClassification.STUB

    override fun listModels(): List<ModelDescriptor> = listOf(
        ModelDescriptor(
            id = "stub.diagnostic",
            name = "Diagnostic Stub",
            providerId = providerId,
            isLocal = true
        )
    )

    override fun listProfiles(): List<ModelProfile> = listOf(
        ModelProfile(
            modelId = "stub.diagnostic",
            displayName = "Diagnostic Stub",
            providerId = providerId,
            contextWindowTokens = 2048,
            executionLocation = ExecutionLocation.LOCAL_OFFLINE,
            availability = isAvailable,
            supportedCapabilities = setOf(
                ModelCapabilityType.TEXT_GENERATION,
                ModelCapabilityType.ROUTING
            ),
            offlineSupport = true,
            costClass = CostClass.FREE_LOCAL,
            qualityClass = QualityClass.DRAFT
        )
    )

    override fun generateStream(request: ModelRequest): Flow<ModelResponseChunk> = flow {
        emit(
            ModelResponseChunk.Chunk(
                text = "[DIAGNOSTIC STUB] Kernel routing active. Mock prompt: ${request.prompt}",
                isDone = true
            )
        )
    }
}
