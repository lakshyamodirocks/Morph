# ADR 006: Provider-Neutral Model Tool Calling and Capability Execution Bridge

## Status
Accepted

## Context
Morph's agentic workflows and conversational orchestrator require models to request capability invocations (e.g. file operations, artifact storage, system interactions). Allowing models to directly execute capabilities would violate the core architectural invariant: **MODEL ≠ AUTHORITY**.

Furthermore, different model providers (Gemini REST, Anthropic, OpenAI, local llama.cpp) represent tools differently in their API schemas and response structures.

## Decision
1. **Decoupled Bridge Architecture**:
   Introduce `ModelToolExecutionBridge` and `CapabilityToolAdapter` to separate model tool representations (`ModelToolDeclaration`, `ModelToolCall`) from native capabilities (`Capability`, `CapabilityProvider`).

2. **Strict Gatekeeping Pipeline**:
   All model-initiated tool calls must progress through:
   - Tool name to CapabilityId resolution (supporting underscored naming schemes).
   - `isModelAddressable` and `lifecycleState` verification.
   - Argument parsing and type validation via `CapabilityArgumentValidator`.
   - Security authorization check via `SecurityManager`.
   - Bounded execution with timeout protection and structured error classification.

3. **External AI Communication Bridge**:
   Introduce `ExternalCommunicationManager` to allow external assistants to communicate with Morph using structured task/result envelopes (`ExternalTaskEnvelope`, `ExternalResultEnvelope`) with authentication, expiration, and correlation deduplication.

## Consequences
- Models cannot bypass security or authorization boundaries.
- Tool schemas are derived automatically from `CapabilityRegistry`.
- Multi-turn tool execution works consistently across cloud and local providers.
