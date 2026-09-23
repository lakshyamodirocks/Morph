# Morph Model Fleet Architecture

## Overview
Morph is an AI-native Android environment that treats AI models as specialized, interchangeable execution providers. Models do not own application state, user projects, memory, or authorization policies.

## Core Architectural Invariant: Model ≠ Authority
- **Morph owns**: Intent comprehension, orchestration, capability registry, security authorization, project state, memory, context construction, and execution lifecycle.
- **Models compute**: Specialized reasoning, code generation, multimodal perception, and structured output formatting.
- **Provider neutrality**: Morph never couples to a single vendor. Gemini is currently the first real cloud implementation, but coexists with local offline models (AICore, embedded quantized models) and future specialized models.

## Model Fleet Taxonomy

### Model Capability Types (`ModelCapabilityType`)
- `TEXT_GENERATION`: Core conversational and instruction generation.
- `REASONING`: Deep multi-step chain-of-thought analysis.
- `VISION`: Image and layout comprehension.
- `IMAGE_GENERATION`: Visual asset synthesis.
- `SPEECH_TO_TEXT`: Voice transcription.
- `TEXT_TO_SPEECH`: Voice synthesis.
- `AUDIO_ANALYSIS`: Audio signal comprehension.
- `EMBEDDING`: Semantic vector representations.
- `CODE_GENERATION`: Implementation and patching.
- `CODE_ANALYSIS`: Linting, structural code auditing.
- `AGENTIC_PLANNING`: Decomposing high-level user intents into directed acyclic workflow graphs.
- `CLASSIFICATION`: Fast intent categorization.
- `ROUTING`: Decision routing between fleet candidates.
- `STRUCTURED_OUTPUT`: Schema-validated JSON or DSL emission.

### Execution Locations (`ExecutionLocation`)
- `LOCAL_OFFLINE`: Inference is purely local; zero internet connection required.
- `LOCAL_ONLINE`: Inference is local; tool calling or grounding data may optionally use network.
- `REMOTE_API`: Inference executed against cloud endpoints (e.g. Gemini REST API).
- `HYBRID`: Multi-model combination (e.g. local intent classifier + cloud frontier reasoner).

### Fleet Profiles (`ModelProfile`)
Every model in the fleet is described by a `ModelProfile`:
- `modelId`: Unique identifier (e.g. `gemini-3.5-flash`, `aicore.gemini-nano`).
- `providerId`: Bound provider contract identifier.
- `supportedCapabilities`: Set of `ModelCapabilityType`.
- `executionLocation`: Operational topology.
- `availability`: Real-time readiness check.
- `costClass`: `FREE_LOCAL`, `LOW_COST`, `PREMIUM`.
- `latencyClass`: `LOW`, `BALANCED`, `BATCH`.
- `qualityClass`: `DRAFT`, `STANDARD`, `ADVANCED`, `FRONTIER`.
- `estimatedMemoryRequirementMb`: Hardware sizing requirement.

## Model Catalog & Advisory Layer
Morph decouples catalog recommendations from core execution through `ModelCatalog`:
- Contains metadata for HuggingFace, Google, or local quantized models.
- Invariant: Catalog entries are purely advisory; they can never bypass `SecurityManager` or elevate permissions.
