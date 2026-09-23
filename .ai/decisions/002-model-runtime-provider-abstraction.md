# ADR 002: Model Runtime, Provider Classification, and Transport Decoupling

## Status
Accepted

## Context
Initial iterations of the Blank AI Host contained synthetic/stubbed model responses inside `CloudModelProvider`, which created confusion between orchestration state notices and genuine artificial intelligence inference output. Furthermore, embedding vendor-specific networking directly into core provider classes would violate the project's vendor-neutral architectural mandate.

## Decisions

1. **Vendor-Neutral Provider Contract (`ModelProvider`)**:
   Core interfaces (`ModelProvider`, `ModelRouter`, `ModelRequest`) remain strictly vendor-agnostic. No vendor-specific SDKs or URLs reside within core packages.

2. **Decoupled Transport Layer (`ModelTransport`)**:
   Network-level communication (HTTP, Server-Sent Events, WebSockets, gRPC) is encapsulated within implementations of `ModelTransport` (e.g. `GeminiRestTransport`). Providers delegate streaming generation to these transports.

3. **Explicit Provider Classification (`ProviderClassification`)**:
   All model providers declare an explicit maturity classification:
   - `REAL`: Performs genuine inference (network cloud API or on-device weights).
   - `PARTIAL`: Incomplete implementation or limited context.
   - `STUB`: Synthetic responses for testing/sandboxing.
   - `UNIMPLEMENTED`: Interface declared but runtime engine not connected.

4. **Truthful Response Attribution in Orchestrator & UI**:
   - `REAL` model outputs are delivered as `ChatMessage.assistant(...)`.
   - `STUB` model outputs are labeled as `ChatMessage.system("Provider [...] (STUB): ...")`.
   - Missing or unconfigured providers emit `HostEvent.HostStatus(NO_MODEL_PROVIDER)` and record clean System Notices rather than mock AI responses.

5. **Secrets & Security Compliance**:
   No API keys are hardcoded in source code or Git. Credentials are injected via `BuildConfig` using the Secrets Gradle Plugin and validated at runtime. Placeholders (e.g., `MY_GEMINI_API_KEY`) are rejected, safely marking the provider as unconfigured (`isAvailable = false`).
