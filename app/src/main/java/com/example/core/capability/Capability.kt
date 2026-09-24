package com.example.core.capability

import com.example.core.provider.ProviderId
import com.example.core.security.PermissionRequirement
import com.example.core.security.RiskLevel

/**
 * First-class contract defining a capability hosted by Blank AI Host.
 */
data class Capability(
    val id: CapabilityId,
    val name: String,
    val description: String,
    val inputSchema: CapabilitySchema = CapabilitySchema.EMPTY,
    val outputSchema: CapabilitySchema = CapabilitySchema.EMPTY,
    val requiredPermissions: List<PermissionRequirement> = emptyList(),
    val riskLevel: RiskLevel = RiskLevel.LOW,
    val executionMode: ExecutionMode = ExecutionMode.ASYNC,
    val lifecycleState: CapabilityState = CapabilityState.AVAILABLE,
    val boundProviderId: ProviderId? = null,
    val availableProviderIds: List<ProviderId> = emptyList(),
    val tags: Set<String> = emptySet(),
    val isModelAddressable: Boolean = true
)
