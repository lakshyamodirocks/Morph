# ADR 001: Architecture Foundation & Extensible Kernel

## Status
Accepted

## Context
Blank AI Host requires a long-term architecture that allows dynamic extension without monolithic refactorings or constant APK rebuilds for capability additions. Android imposes strict process isolation, permission boundaries, and lifecycle constraints.

## Decisions
1. **Separation of Capability Contract from Provider Implementation**:
   Capabilities define interface, risk, and schema. Multiple providers may implement the same capability. The Orchestrator queries the Registry and binds to the most appropriate provider based on hardware context, network status, and user preferences.

2. **Operation Engine with Reversibility**:
   All state modifications in workspace, UI document, or configuration are mediated through standard operations (`ADD`, `REMOVE`, `UPDATE`, `MOVE`, etc.) with captured before/after state snapshots.

3. **UI Intermediate Representation (IR)**:
   Dynamic UI updates are modeled as declarative trees (`UiDocument`, `UiScreen`, `UiComponent`), decoupling runtime UI generation from compile-time Compose layout declarations.

4. **Zero-Exploit Permission Model**:
   Privileged capabilities are modeled honestly. If an API requires privileged ROM access (e.g., custom SystemUI integration), the architecture accommodates it via provider plugs without using unstable hacks or exploits.
