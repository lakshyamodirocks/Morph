# Current Task: Morph Model Tool-Calling Bridge & External AI Communication Bridge

## Status: Completed (Verified via Compilation & Architecture Tests)

### Accomplishments
1. **Model Tool Execution Bridge (`ModelToolExecutionBridge`)**:
   - Enforced core invariant: **MODEL ≠ AUTHORITY**. Model-requested tool calls pass through name resolution, model addressability filtering, parameter validation, and `SecurityManager` gatekeeping.
   - Built `CapabilityToolAdapter` to dynamically convert registered `Capability` objects into provider-neutral `ModelToolDeclaration` schemas with JSON Schema parameter definitions.
   - Implemented `CapabilityArgumentValidator` to validate model-generated arguments against declared types, rejecting malformed JSON or missing required fields with structured errors (`ToolErrorClassification`).
   - Integrated timeout protection (`DEFAULT_TOOL_TIMEOUT_MS = 15000L`) and discrete audit telemetry events (`HostEvent.ModelToolRequested`, `HostEvent.ModelToolValidated`, `HostEvent.ModelToolExecutionStarted`, etc.).
2. **Model Fleet & Transport Tool Support**:
   - Updated `GeminiRestTransport` to include tool function declarations in request JSON and parse structured `functionCall` SSE parts into `ModelResponseChunk.ToolCall`.
   - Formatted multi-turn tool calling in conversation history (`role: "model"` function calls and `role: "tool"` function responses).
3. **Orchestrator & Workflow Tool-Calling Loop**:
   - Enhanced `DefaultOrchestrator` with bounded model-tool turns (up to 4 turns), executing capabilities through the bridge and feeding results back to the model for final synthesis or follow-ups.
   - Maintained user confirmation flows when capabilities return `AUTHORIZATION_REQUIRED`.
4. **External AI Communication / Automation Bridge (`ExternalCommunicationManager`)**:
   - Implemented provider-neutral `ExternalTaskEnvelope` and `ExternalResultEnvelope` with JSON serialization and round-trip fidelity.
   - Built authenticated request inbox and response outbox with correlation deduplication (`correlationId`) to prevent duplicate operations across restarts.
   - Implemented and verified the Section 39 Ideal First Automation Scenario:
     - Part 1: External AI requests `CREATE_PROJECT_NOTE` -> Morph creates note artifact in `ArtifactStore` and returns structured URI and result.
     - Part 2: External AI requests `APPEND_PROJECT_NOTE` referencing the artifact -> Morph correlates task, reads artifact, appends text, and updates artifact store.
5. **Local Model Truthfulness (Section 37)**:
   - Added `InstalledLocalModel` and `LocalModelStatus` (`DISCOVERED`, `CONFIGURATION_REQUIRED`, `READY`, `UNAVAILABLE`, etc.).
   - Truthfully reported local model status without faking weights or inference.
6. **Documentation & Decision Records**:
   - Created `.ai/architecture/model-tool-execution.md`.
   - Created `.ai/architecture/external-ai-communication-bridge.md`.
   - Recorded ADR 006 (`006-model-tool-execution.md`).
