# ADR 004: Context Envelope Hardening, Workflow State Machine, and Provenance

## Status
Accepted

## Context
Phase 4 of Morph introduces operational hardening to the agentic workflow engine, context envelope budgeting, and memory boundaries. Unchecked agentic loops, non-reentrant deadlocks, silent remote leakage of private data, and unprovenanced artifacts represent core architectural failure modes that must be strictly prevented.

## Decision
1. **Workflow State Machine**: Enforce strict status lifecycle transitions (`CREATED` → `PLANNED` / `READY` → `RUNNING` → `PAUSED` / `WAITING_APPROVAL` / `COMPLETED` / `FAILED` / `CANCELLED`). Transitions out of terminal states (`COMPLETED`, `CANCELLED`) are disallowed and throw `IllegalStateException`.
2. **Re-entrancy & Deadlock Prevention**: The `DefaultWorkflowEngine` state mutation critical section is strictly isolated from subsequent execution invocations (`executeWorkflow`), ensuring coroutine mutex re-entrancy cannot deadlock during step retries (`retryStep`) or resumes.
3. **Execution Safety Limits**: Runtime checks strictly enforce limits (`maxWorkflowSteps`, `maxRetriesPerStep`, `maxModelCalls`, `maxCapabilityCalls`, `maxWorkflowDurationMs`). Workflows exceeding bounds fail immediately with an auditable error state.
4. **Offline Privacy Boundary**: If `requireOffline` or privacy requirements demand local execution, the `ModelRouter` and its fallback mechanism strictly forbid fallback to remote endpoints (`ExecutionLocation.REMOTE_API`).
5. **Context Envelope Budgeting & Telemetry**: `DefaultContextBuilder` enforces `ContextBudget` (token, file, artifact, message, and character limits) using priority-based pruning, sets `isTruncated`, and emits `HostEvent.ContextBuilt` and `HostEvent.ContextTruncated`.
6. **Artifact Provenance & Scoping**: `Artifact` models incorporate `ArtifactProvenance` and `ArtifactSensitivity` classification to record source model, source task, source workflow, input references, and execution location.
7. **Actor-Based Memory Authorization**: `MemoryStore` invariants disallow direct mutations by `Actor.MODEL`. Model write proposals require separate approval by `Actor.USER` or `Actor.SYSTEM`.

## Consequences
- **Positive**: Eliminates deadlocks, guarantees privacy invariants, enforces execution safety boundaries, and tracks complete data provenance.
- **Audited**: Verified via 26 comprehensive scenario unit tests in `MorphModelFleetWorkflowTest`.
