package com.example.core.provider

import com.example.core.capability.CapabilityId
import com.example.core.model.ModelRequest
import com.example.core.model.ModelResponseChunk
import com.example.core.model.ModelRouter

/**
 * Capability provider bridging CapabilityRegistry to the ModelRouter.
 * Fulfills the 'model.invoke' foundation capability.
 */
class ModelCapabilityProvider(
    private val modelRouter: ModelRouter,
    override val providerId: ProviderId = ProviderId.CLOUD_REMOTE
) : CapabilityProvider {

    override val name: String = "Model Router Bridge Provider"
    override val description: String = "Bridges CapabilityRegistry 'model.invoke' execution to ModelRouter providers"
    override val supportedCapabilities: Set<CapabilityId> = setOf(CapabilityId.MODEL_INVOKE)

    override fun isAvailable(context: ExecutionContext): Boolean {
        return modelRouter.listAllProviders().any { it.isAvailable }
    }

    override suspend fun execute(
        capabilityId: CapabilityId,
        input: Map<String, Any?>,
        context: ExecutionContext
    ): CapabilityResult {
        if (capabilityId != CapabilityId.MODEL_INVOKE) {
            return CapabilityResult.Failure("Unsupported capability: $capabilityId")
        }

        val prompt = input["prompt"] as? String
            ?: return CapabilityResult.Failure("Missing required 'prompt' parameter in model.invoke")

        val systemInstruction = input["systemInstruction"] as? String
        val temperature = (input["temperature"] as? Number)?.toFloat() ?: 0.7f

        val request = ModelRequest(
            prompt = prompt,
            systemInstruction = systemInstruction,
            temperature = temperature
        )

        val selectedProvider = modelRouter.route(request)
            ?: return CapabilityResult.Failure("No available model provider could be resolved by ModelRouter")

        val responseBuilder = StringBuilder()
        var errorMessage: String? = null

        selectedProvider.generateStream(request).collect { chunk ->
            when (chunk) {
                is ModelResponseChunk.Chunk -> {
                    responseBuilder.append(chunk.text)
                }
                is ModelResponseChunk.Error -> {
                    errorMessage = chunk.message
                }
                else -> Unit
            }
        }

        return if (errorMessage != null) {
            CapabilityResult.Failure("Model invocation failed (${selectedProvider.name}): $errorMessage")
        } else {
            CapabilityResult.Success(rawText = responseBuilder.toString())
        }
    }
}
