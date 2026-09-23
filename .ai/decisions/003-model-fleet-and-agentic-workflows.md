# ADR 003: Morph Model Fleet, Context Envelope, and Agentic Workflow Architecture

## Status
Accepted

## Context
The Blank AI Host has evolved into "Morph" — an AI-native Android host and runtime capable of composing user intents into specialized workflows. The previous architecture routed requests to a single model provider without considering specialization, offline constraints, fine-grained context budgeting, or multi-step collaboration.

## Decision
1. **Model Fleet Abstraction**: Introduce `ModelProfile`, `ModelCapabilityType`, `ExecutionLocation`, and `ModelCatalog` to support a heterogeneous fleet of local offline, on-device, and cloud models without vendor lock-in.
2. **Context Envelope**: Introduce `ContextEnvelope`, `ContextBudget`, and `ContextBuilder`. Prohibit unbudgeted or indiscriminate passing of entire workspaces or conversation histories to models.
3. **Model Task Contract**: Decouple the Orchestrator from vendor-specific requests via `ModelTask` and `ExecutionPolicy`.
4. **Agentic Workflow Engine**: Implement `WorkflowEngine`, `WorkflowStep`, and `WorkflowState` as core platform capabilities governed by `SecurityManager` and `CapabilityRegistry`.
5. **Artifact-First Collaboration**: Establish `Artifact` and `ArtifactStore` for structured data exchange across workflow steps.
6. **Memory Invariants**: Retain persistent memory ownership strictly within Morph (`MemoryStore`). Models may read memory via context envelopes, but cannot directly mutate persistent state.

## Consequences
- **Positive**: Models are treated as swappable compute resources; token budgets are strictly controlled; multi-step workflows are structured and auditable; full offline capabilities are enforceable.
- **Negative**: Adds modular layers (`ContextBuilder`, `WorkflowEngine`, `ArtifactStore`) which require strict orchestration discipline and unit testing.
