package com.example.core.capability

import com.example.core.provider.CapabilityProvider
import com.example.core.provider.ProviderId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Registry interface for discovering, registering, and binding capabilities and providers.
 */
interface CapabilityRegistry {
    val capabilities: StateFlow<Map<CapabilityId, Capability>>
    val providers: StateFlow<Map<ProviderId, CapabilityProvider>>

    suspend fun registerCapability(capability: Capability)
    suspend fun unregisterCapability(id: CapabilityId): Boolean
    suspend fun registerProvider(provider: CapabilityProvider)
    suspend fun unregisterProvider(id: ProviderId): Boolean

    suspend fun bindProvider(capabilityId: CapabilityId, providerId: ProviderId): Boolean
    fun getCapability(id: CapabilityId): Capability?
    fun getProvider(id: ProviderId): CapabilityProvider?
    fun getBoundProvider(capabilityId: CapabilityId): CapabilityProvider?
    fun findCandidatesForCapability(id: CapabilityId): List<CapabilityProvider>
    suspend fun updateCapabilityState(id: CapabilityId, newState: CapabilityState)
}

/**
 * Thread-safe default implementation of CapabilityRegistry.
 */
class DefaultCapabilityRegistry : CapabilityRegistry {
    private val mutex = Mutex()

    private val _capabilities = MutableStateFlow<Map<CapabilityId, Capability>>(emptyMap())
    override val capabilities: StateFlow<Map<CapabilityId, Capability>> = _capabilities.asStateFlow()

    private val _providers = MutableStateFlow<Map<ProviderId, CapabilityProvider>>(emptyMap())
    override val providers: StateFlow<Map<ProviderId, CapabilityProvider>> = _providers.asStateFlow()

    override suspend fun registerCapability(capability: Capability) = mutex.withLock {
        // Find existing candidate providers for this capability
        val matchingProviderIds = _providers.value.values
            .filter { it.supportedCapabilities.contains(capability.id) }
            .map { it.providerId }

        val bound = capability.boundProviderId ?: matchingProviderIds.firstOrNull()
        val enriched = capability.copy(
            availableProviderIds = (capability.availableProviderIds + matchingProviderIds).distinct(),
            boundProviderId = bound
        )

        _capabilities.value = _capabilities.value + (capability.id to enriched)
    }

    override suspend fun unregisterCapability(id: CapabilityId): Boolean = mutex.withLock {
        if (!_capabilities.value.containsKey(id)) return false
        _capabilities.value = _capabilities.value - id
        true
    }

    override suspend fun registerProvider(provider: CapabilityProvider) = mutex.withLock {
        _providers.value = _providers.value + (provider.providerId to provider)

        // Update all capabilities supported by this new provider
        val updated = _capabilities.value.mapValues { (_, capability) ->
            if (provider.supportedCapabilities.contains(capability.id)) {
                val available = (capability.availableProviderIds + provider.providerId).distinct()
                val bound = capability.boundProviderId ?: provider.providerId
                capability.copy(availableProviderIds = available, boundProviderId = bound)
            } else {
                capability
            }
        }
        _capabilities.value = updated
    }

    override suspend fun unregisterProvider(id: ProviderId): Boolean = mutex.withLock {
        if (!_providers.value.containsKey(id)) return false
        _providers.value = _providers.value - id

        // Rebind or unbind affected capabilities
        val updated = _capabilities.value.mapValues { (_, capability) ->
            val remaining = capability.availableProviderIds - id
            val bound = if (capability.boundProviderId == id) remaining.firstOrNull() else capability.boundProviderId
            capability.copy(availableProviderIds = remaining, boundProviderId = bound)
        }
        _capabilities.value = updated
        true
    }

    override suspend fun bindProvider(capabilityId: CapabilityId, providerId: ProviderId): Boolean = mutex.withLock {
        val capability = _capabilities.value[capabilityId] ?: return false
        val provider = _providers.value[providerId] ?: return false
        if (!provider.supportedCapabilities.contains(capabilityId)) return false

        _capabilities.value = _capabilities.value + (
            capabilityId to capability.copy(boundProviderId = providerId)
        )
        true
    }

    override fun getCapability(id: CapabilityId): Capability? = _capabilities.value[id]

    override fun getProvider(id: ProviderId): CapabilityProvider? = _providers.value[id]

    override fun getBoundProvider(capabilityId: CapabilityId): CapabilityProvider? {
        val capability = _capabilities.value[capabilityId] ?: return null
        val providerId = capability.boundProviderId ?: return null
        return _providers.value[providerId]
    }

    override fun findCandidatesForCapability(id: CapabilityId): List<CapabilityProvider> {
        return _providers.value.values.filter { it.supportedCapabilities.contains(id) }
    }

    override suspend fun updateCapabilityState(id: CapabilityId, newState: CapabilityState) = mutex.withLock {
        val cap = _capabilities.value[id] ?: return@withLock
        _capabilities.value = _capabilities.value + (id to cap.copy(lifecycleState = newState))
    }
}
