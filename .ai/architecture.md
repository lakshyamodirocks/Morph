# Blank AI Host Architecture

## Architectural Pipeline

```
User / System / External Trigger
  ↓
Conversation Core (Sessions, Threads, Multimodal Message Parts)
  ↓
Orchestrator (Intent Analysis, Planning, Provider Routing)
  ↓
Capability Registry (Schema, Risk Level, Permission Check, Providers)
  ↓
Providers / Agents / Runtimes
  ↓
Workspace + Event Bus + Operation Engine + Audit Engine
```

## Layer Definitions

1. **Conversation Core (`com.example.core.conversation`)**:
   Maintains conversation state, turns, message history, roles (User, Assistant, System, Tool), and structured payloads.

2. **Orchestrator (`com.example.core.orchestrator`)**:
   Coordinates step execution, model reasoning, agent delegation, and capability triggering.

3. **Capability Registry (`com.example.core.capability`)**:
   Central registry of all host capabilities (`CapabilityId`, schema, risk rating, execution mode, required permissions, and lifecycle states).

4. **Provider Subsystem (`com.example.core.provider`)**:
   Decoupled providers implementing capabilities. Allows multiple candidate providers per capability (e.g. `screen.capture` via `MediaProjectionProvider` or `PrivilegedProvider`; `model.invoke` via `AICoreProvider`, `LocalModelProvider`, or `CloudModelProvider`).

5. **Security & Authorization (`com.example.core.security`)**:
   Validates Android runtime permissions, device features, user authorization, and risk assessments prior to capability execution.

6. **Workspace Subsystem (`com.example.core.workspace`)**:
   Persistent filesystem tree under `/workspace` managing:
   `/projects`, `/apps`, `/websites`, `/agents`, `/tools`, `/automations`, `/models`, `/memory`, `/configs`, `/logs`, `/snapshots`.

7. **Event Bus (`com.example.core.event`)**:
   Decoupled asynchronous event channel broadcasting system events (`USER_MESSAGE`, `MODEL_STARTED`, `TOOL_REQUESTED`, `TOOL_APPROVED`, `TOOL_EXECUTED`, `UI_CHANGED`, `FILE_CHANGED`, `AGENT_STARTED`, `PERMISSION_REQUESTED`, `ERROR`, etc.).

8. **Operation Engine (`com.example.core.operation`)**:
   Standardized transaction engine supporting operations: `ADD`, `REMOVE`, `UPDATE`, `MOVE`, `REORDER`, `CREATE`, `EXECUTE`, `CONFIGURE` with recorded before/after snapshots for undo/rollback.

9. **UI Intermediate Representation (`com.example.core.ui.ir`)**:
   Declarative JSON/object schema representing dynamic screens, components, styles, theme, navigation, interactions, and animations rendered directly by Jetpack Compose.

10. **Agent Subsystem (`com.example.core.agent`)**:
    Role-based contracts for `DIRECTOR`, `ARCHITECT`, `SPECIALIST`, `IMPLEMENTATION`, and `CRITIC_QA`.

11. **Runtime Subsystem (`com.example.core.runtime`)**:
    Execution environments for Web, Scripting, and Native tasks with isolated sandboxes.
