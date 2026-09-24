# Morph Model Tool Execution Bridge

## Overview

In Morph, **MODEL ≠ AUTHORITY**. Models are computational and reasoning providers that consume structured context and emit candidate outputs. They do not possess inherent execution permissions and cannot directly invoke Android APIs, system settings, or workspace state.

The **Model Tool Execution Bridge** provides a secure, provider-neutral adapter layer between model function/tool calls and Morph's authoritative `CapabilityRegistry` and `SecurityManager`.

```
┌──────────────────────────────────────┐
│       Model Fleet / Provider         │
│  (Gemini REST / Cloud / Local GGUF)  │
└──────────────────┬───────────────────┘
                   │ emits ModelToolCall(name, argsJson)
                   ▼
┌──────────────────────────────────────┐
│     ModelToolExecutionBridge         │
│  1. Name Resolution & Mapping        │
│  2. Schema & Argument Validation     │
│  3. SecurityManager Authorization    │
│  4. Lifecycle & Addressability Check │
│  5. Bounded Execution & Telemetry    │
└──────────────────┬───────────────────┘
                   │ invokes with ExecutionContext
                   ▼
┌──────────────────────────────────────┐
│         CapabilityProvider           │
│   (Workspace, Flashlight, Shell,     │
│    Memory, ArtifactStore, System)    │
└──────────────────┬───────────────────┘
                   │ returns CapabilityResult
                   ▼
┌──────────────────────────────────────┐
│     Structured Tool Result Loop      │
│  (Formatted back into ModelRequest   │
│   conversation history for multi-    │
│   turn reasoning / synthesis)        │
└──────────────────────────────────────┘
```

## Security Invariants

1. **Explicit Addressability (`isModelAddressable`)**:
   Capabilities marked with `isModelAddressable = false` or in non-`ACTIVE` lifecycle states are excluded by `CapabilityToolAdapter.toModelTools()` and cannot be invoked by models.

2. **Strict Schema Validation (`CapabilityArgumentValidator`)**:
   Model-generated arguments are parsed and verified against declared parameter schemas (`STRING`, `INTEGER`, `BOOLEAN`, `FLOAT`, `JSON_OBJECT`, `JSON_ARRAY`). Malformed JSON and missing required parameters are rejected with structured error classifications before any provider code executes.

3. **SecurityManager Gatekeeping**:
   Every tool call must pass `securityManager.checkCapabilityAuthorization()`. High-risk or permission-dependent operations cannot proceed without appropriate confirmation tokens or Android permissions.

4. **Event Telemetry & Auditability**:
   Every stage of the tool execution lifecycle emits discrete `HostEvent` events (`ModelToolRequested`, `ModelToolValidated`, `ModelToolExecutionStarted`, `ModelToolExecutionFinished`, `ModelToolExecutionFailed`).
