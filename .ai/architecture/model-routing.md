# Morph Model Routing Architecture

## Overview
Model routing has evolved from simple provider lookup to intelligent, constraint-governed fleet selection:
`ModelTask + RoutingPolicy -> ModelRouter -> RoutingDecisionProvider -> Selected ModelProfile`

## Routing Criteria
1. **Offline Requirement**:
   - When `policy.offlineOnly = true` or `task.executionPolicy.requireOffline = true`, remote cloud models are strictly excluded.
   - If no local offline model is available, routing terminates with `ModelRoutingResult.Unavailable(isOfflineBlocked = true)`.
2. **Remote Requirement**:
   - When `policy.remoteOnly = true` or `task.executionPolicy.requireRemote = true`, local-only models are excluded.
3. **Capability Matching**:
   - The selected model must satisfy all `task.requestedCapabilities`.
4. **Availability & Health**:
   - Models marked unavailable or degraded are filtered out.
5. **Smallest Suitable Model Principle**:
   - "Use the smallest model that can reliably complete the task."
   - Prioritizes `FREE_LOCAL` or `LOW_COST` tiers and lower memory footprints before frontier models.
6. **Classification Ranking**:
   - `REAL` inference providers are prioritized over diagnostic `STUB` providers.
7. **Fallback Policy**:
   - When the primary model fails and `allowFallback = true`, the router transparently selects an alternate compatible provider.

## Pluggable Decision Engine (`RoutingDecisionProvider`)
Decoupled through the `RoutingDecisionProvider` interface:
- Current implementation: `DeterministicRoutingDecisionProvider`.
- Future implementations: Lightweight local classification models, Laya-style decision controllers, or specialized prompt classifiers.
