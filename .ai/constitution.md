# Blank AI Host Constitution

## Non-Negotiable Invariants

1. **Never Bypass Capability Authorization:**
   Every capability execution request must pass through the Security & Authorization Manager. No direct invocation of providers or hardware APIs from conversation or UI layers is permitted.

2. **No Privileged Assumption:**
   The host must never assume it has root, privileged system permissions, or undocumented Android bypasses. System integration must adhere to standard Android security boundaries and adapt gracefully when elevated privileges are absent.

3. **Every Capability Declares Permissions & Risk:**
   Every capability registered in the system must explicitly declare its schema, execution mode, required Android/system permissions, and risk level.

4. **Destructive Operations Require Explicit Authorization:**
   Any operation marked as `RiskLevel.HIGH` or `RiskLevel.CRITICAL` (such as file deletion, persistent modification, or device-state changes) requires explicit confirmation context or audited token approval.

5. **Reversibility & Auditability:**
   All mutable operations performed by the Operation Engine must record before/after states, timestamp, actor, and reason to support auditing, undo, and rollback.

6. **Model Vendor Neutrality:**
   The application must never hard-code an AI vendor (Gemini, OpenAI, Anthropic, Ollama, AICore). All model interactions must flow through the `ModelProvider` and `ModelRouter` abstractions.

7. **No Dynamic Loading of Untrusted Executable Code:**
   In compliance with Google Play Policy and Android security rules, untrusted executable code (.dex, .jar, .so) must never be loaded dynamically at runtime. Runtimes must execute within declared sandboxes (e.g., WebView sandboxing, interpreted domain logic).

8. **Minimal UI / Extensible Core:**
   The host UI remains intentionally uncluttered. Capabilities expand via the registry, orchestrator, and UI Intermediate Representation (IR), not hard-coded UI buttons.
