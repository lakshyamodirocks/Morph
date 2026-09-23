# Blank AI Host — Architecture & Extension Guide

## Overview

Blank AI Host is a minimal, modular native Android application built in Kotlin with Jetpack Compose. Rather than hard-coding features into a monolithic UI, it establishes an extensible host platform supporting capabilities, pluggable providers, autonomous agents, persistent workspace, and dynamic UI rendering.

```
User / System
      ↓
Conversation Core  ──→ [Threads, Sessions, Messages]
      ↓
Orchestrator       ──→ [Planner, Intent Resolver, Routing]
      ↓
Capability Registry ──→ [Capability Contracts, Risk Ratings, Lifecycle]
      ↓
Provider Subsystem  ──→ [AICoreProvider, LocalModelProvider, CloudModelProvider, etc.]
      ↓
Workspace + Event Bus + Operation Engine + Audit Trail
```

## Architectural Modules & Extension Points

### 1. Capability System (`com.example.core.capability`)
- Every capability is identified by a dot-notated `CapabilityId` (e.g., `camera.take_photo`, `device.flashlight`, `screen.capture`, `files.read`, `files.write`, `terminal.execute`, `browser.open`, `ui.modify`, `model.invoke`, `automation.schedule`, `systemui.modify`).
- Defines strict input/output schemas, execution mode (`SYNC`, `ASYNC`, `STREAMING`, `BACKGROUND`), and `RiskLevel` (`SAFE`, `LOW`, `MEDIUM`, `HIGH`, `CRITICAL`).
- **Extension Point**: To add a new capability, define its ID and contract, then register it with `CapabilityRegistry`.

### 2. Provider System (`com.example.core.provider`)
- Capabilities are decoupled from their implementations. Multiple providers can back the same capability.
- **Example**: `model.invoke` can be fulfilled by `AICoreProvider` (on-device), `LocalModelProvider` (local GGML/Ollama), or `CloudModelProvider` (remote APIs).
- **Extension Point**: Implement `CapabilityProvider` and register it with the `CapabilityRegistry`.

### 3. Permission & Risk Model (`com.example.core.security`)
- Zero-exploit security foundation. Capabilities declare their required Android permissions and risk levels.
- Operations with high or critical risk require audited authorization tokens before execution.
- System UI modifications or elevated functions are only made available when genuine device APIs or elevated privileges are present.

### 4. UI Intermediate Representation (UI IR) (`com.example.core.ui.ir`)
- Decouples UI structure from compiled Compose code.
- Models UI as a declarative `UiDocument` containing screens, components, styles, theme, navigation, interactions, and animations.
- The `DynamicUiRenderer` Composable translates this IR into native Jetpack Compose components dynamically.

### 5. Persistent Workspace (`com.example.core.workspace`)
- Hierarchical persistent storage rooted at `/workspace`:
  - `/projects`, `/apps`, `/websites`, `/agents`, `/tools`, `/automations`, `/models`, `/memory`, `/configs`, `/logs`, `/snapshots`.
- Provides transactional file and tree management.

### 6. Event Bus (`com.example.core.event`)
- Asynchronous reactive event bus handling:
  `USER_MESSAGE`, `MODEL_STARTED`, `MODEL_FINISHED`, `TOOL_REQUESTED`, `TOOL_APPROVED`, `TOOL_EXECUTED`, `UI_CHANGED`, `FILE_CHANGED`, `AGENT_STARTED`, `AGENT_FINISHED`, `AUTOMATION_TRIGGERED`, `PERMISSION_REQUESTED`, `ERROR`.

### 7. Operation Engine & Audit Trail (`com.example.core.operation`)
- All system mutations are encapsulated as reversible operations:
  `ADD`, `REMOVE`, `UPDATE`, `MOVE`, `REORDER`, `CREATE`, `EXECUTE`, `CONFIGURE`.
- Every operation captures actor, timestamp, reason, permission context, and before/after states, enabling undo, audit, and rollback.

### 8. Agent Fleet Abstraction (`com.example.core.agent`)
- Standard contracts for `Director`, `Architect`, `Specialist Agent`, `Implementation Agent`, and `Critic/QA Agent`.
- Prepared for future autonomous multi-agent planning and verification.

### 9. Model Provider Abstraction (`com.example.core.model`)
- Vendor-agnostic model routing. Never hard-codes an AI vendor or API endpoint.

### 10. Runtime Abstraction (`com.example.core.runtime`)
- Isolated environments for Web, Scripting, and Native tasks with sandbox policies.
