# Model Provider Audit & Real Inference Foundation

## 1. Executive Summary

This audit rigorously inspects the model subsystem of **Blank AI Host**, verifies provider contracts, traces the complete invocation pipeline from user input to ConversationCore, and confirms the implementation of a vendor-neutral, security-conscious model execution foundation.

The host now strictly differentiates between **Real Inference**, **Diagnostic Stubs**, and **System Notices**, ensuring no synthetic strings masquerade as artificial intelligence responses.

---

## 2. Current Execution Path

```
User Input ("Hello")
    ↓
ConversationCore.appendMessage(ChatMessage.user("Hello"))
    ↓
HostEvent.UserMessage emitted
    ↓
DefaultOrchestrator.createPlanForIntent("Hello")
    ↓
[Optional Planned Capability Execution via SecurityManager & CapabilityRegistry]
    ↓
ModelRequest created (prompt, conversationHistory, parameters)
    ↓
DefaultModelRouter.route(ModelRequest)
    ├── Filters available providers (isAvailable == true)
    ├── Enforces offline constraints if requested (isLocal == true)
    ├── Resolves preferred model ID if requested
    └── Prioritizes REAL providers over STUB / UNIMPLEMENTED
    ↓
Resolved ModelProvider
    ├── If null:
    │     Emits HostEvent.HostStatus(NO_MODEL_PROVIDER)
    │     Appends ChatMessage.system("No active model provider is currently connected...")
    │     Returns OrchestratorResult.Completed (System Notice)
    └── If non-null:
          Emits HostEvent.ModelStarted
          Flow<ModelResponseChunk> collected
          If ModelResponseChunk.Error:
              Emits HostEvent.Error & HostEvent.ModelFinished(success = false)
              Appends ChatMessage.system("Model provider error...")
              Returns OrchestratorResult.Error
          If Success:
              Emits HostEvent.ModelFinished(success = true)
              If classification == REAL:
                  Appends ChatMessage.assistant(fullResponse)
              If classification == STUB:
                  Appends ChatMessage.system("Provider [...] (STUB): fullResponse")
```

---

## 3. Provider Inventory & Classification

| Provider Name | Provider ID | Classification | Available | Local / Cloud | Network Required | Secret Required |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **Cloud Remote Model Provider** | `provider.model.cloud` | **REAL** (when key valid) / **STUB** (unconfigured) | Dynamic (`isConfigured`) | Cloud | Yes (`INTERNET`) | Yes (`GEMINI_API_KEY`) |
| **Android AICore Provider** | `provider.model.aicore` | **UNIMPLEMENTED** | `false` | Local (On-Device) | No | No |
| **Local Embedded Model Provider** | `provider.model.local` | **UNIMPLEMENTED** | `false` | Local (On-Device) | No | No |
| **Diagnostic Stub Provider** | `provider.model.diagnostic_stub` | **STUB** | `false` (opt-in) | Local (Synthetic) | No | No |

---

## 4. Detailed Provider Analysis

### AICoreProvider
- **Status:** `UNIMPLEMENTED`
- **Location:** `com.example.core.model.AICoreProvider` in `ModelRouter.kt`
- **Classification:** `ProviderClassification.UNIMPLEMENTED`
- **Availability:** `false`
- **Invocation Method:** `generateStream()` immediately emits `ModelResponseChunk.Error("AICore hardware service not available on this device image")`.
- **Evidence:** No Android AICore JNI bindings, Generative AI System Service binders, or on-device model binaries are loaded.
- **Limitations:** AICore requires physical Pixel 8+ / Android 14+ hardware with proprietary system image APKs. It cannot execute inside container or generic emulator environments.

### LocalModelProvider
- **Status:** `UNIMPLEMENTED`
- **Location:** `com.example.core.model.LocalModelProvider` in `ModelRouter.kt`
- **Classification:** `ProviderClassification.UNIMPLEMENTED`
- **Availability:** `false`
- **Invocation Method:** `generateStream()` immediately emits `ModelResponseChunk.Error("No local model weights found in /workspace/models")`.
- **Evidence:** Workspace `/workspace/models` directory is initialized but contains no weights (e.g., GGUF, ONNX, ExecuTorch), and no native C++ inference engine (`libllama.so`) is linked.
- **Limitations:** Packaging multiple gigabytes of quantized weights inside an APK violates size budgets. Requires explicit user model download or host runtime mount.

### CloudModelProvider
- **Status:** **REAL (When configured) / UNCONFIGURED BOUNDARY (When key missing)**
- **Location:** `com.example.core.model.CloudModelProvider` in `ModelRouter.kt`
- **Transport:** `com.example.core.model.transport.GeminiRestTransport` implementing `ModelTransport`
- **Classification:** `ProviderClassification.REAL` when `transport.isConfigured(apiKey)` is true; `ProviderClassification.STUB` otherwise.
- **Availability:** Dynamically bound to `transport.isConfigured(apiKeyProvider())`.
- **Target Model:** `gemini-3.5-flash` via Server-Sent Events (SSE) streaming.
- **Invocation Method:**
  - Validates API key formatting; strictly rejects placeholder `MY_GEMINI_API_KEY` and empty strings.
  - Formats JSON payload including conversation history (`takeLast(10)`), system instructions, and generation parameters (`temperature`, `maxOutputTokens`).
  - Executes HTTP POST via OkHttp to `https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash:streamGenerateContent?alt=sse&key=...`.
  - Parses real-time SSE stream lines (`data: {...}`) and emits `ModelResponseChunk.Chunk(text)`.
- **Evidence:** Verified by `ModelRuntimeArchitectureTest` with mock transports, unit tests, and live network integration logic.
- **Limitations:** Requires internet connectivity (`android.permission.INTERNET`) and a valid API key configured in the Secrets panel.

---

## 5. Actual Model Invocation Path

1. **User Request Entry:** `Orchestrator.processUserIntent(userPrompt)` receives the prompt.
2. **Conversation Context Collection:** The Orchestrator collects prior turns from `conversationCore.activeThread`.
3. **Model Request Construction:** A structured `ModelRequest` is built with conversation history, parameters, and prompt.
4. **Router Selection:** `DefaultModelRouter` evaluates candidate providers and selects the optimal available provider, prioritizing `REAL` providers.
5. **Streaming Execution:** The provider's `generateStream()` is collected.
6. **Error & Lifecycle Management:** `HostEvent.ModelStarted` and `HostEvent.ModelFinished` bracket execution. If an HTTP or network error occurs, `HostEvent.Error` is emitted and recorded as a System Notice.
7. **Attribution Integrity:**
   - If the provider is `REAL`, the response is appended as `ChatMessage.assistant(...)`.
   - If the provider is `STUB`, it is explicitly marked as `ChatMessage.system("Provider [...] (STUB): ...")`.
   - If no provider is available, a clean System Notice is recorded: `"No model provider is currently connected."`

---

## 6. Security Findings

1. **Zero Secret Leakage:** No API keys are hard-coded in Kotlin code or committed to Git.
2. **Safe Secret Injection:** Keys are read dynamically at runtime via `BuildConfig.GEMINI_API_KEY`, generated by the Secrets Gradle Plugin from the AI Studio Secrets panel.
3. **Strict Placeholder Gating:** `GeminiRestTransport.isConfigured()` explicitly checks for `MY_GEMINI_API_KEY`, `DEFAULT_KEY`, and empty strings. If the user has not configured their key, the provider reports `isAvailable = false` and never attempts unauthorized network calls.
4. **Capability Gating:** `ModelCapabilityProvider` bridges the Capability Registry to `ModelRouter`, ensuring model invocation is declared as `CapabilityId.MODEL_INVOKE` and subject to `SecurityManager` authorization.

---

## 7. Architecture Findings

1. **Vendor Neutrality Preserved:** `ModelProvider` and `ModelRouter` do not contain vendor-specific logic. Vendor mechanics are cleanly isolated inside `ModelTransport` adapters (`GeminiRestTransport`).
2. **Clean Separation of Concerns:**
   - `ModelContracts`: Pure domain interfaces and data classes.
   - `ModelRouter`: Routing and capability-matching engine.
   - `ModelTransport`: Network and protocol abstraction.
   - `Orchestrator`: Intent orchestration, planning, and event bus lifecycle.
   - `ConversationCore`: Immutable message threads and sessions.
3. **UI Fidelity:** `BlankHostScreen` renders distinct visual badges and card containers for `USER`, `ASSISTANT`, `SYSTEM NOTICE`, and `TOOL RESULT`.

---

## 8. Recommended Next Steps

1. **On-Device Quantization Spike:** Investigate integrating an on-device ONNX Runtime or MediaPipe LLM Inference engine for offline reasoning when local weights are mounted in `/workspace/models`.
2. **Function Calling / Tool Bridge:** Connect `ModelToolDeclaration` in `ModelRequest` directly to `CapabilityRegistry`, allowing models to generate structured `ModelToolCall` chunks that the Operation Engine can execute with authorization gating.
3. **Multimodal Media Ingestion:** Wire camera and screen projection capabilities into `ModelContentPart.Media` for multimodal vision requests.
