# Morph Context Envelope & Budgeting Architecture

## Invariant: Do NOT Make Morph Context-Heavy
A primary architectural failure mode of AI hosts is naively concatenating the entire workspace, full chat transcript, past model outputs, and memory stores into every model invocation.

Morph strictly rejects this approach:
- Models receive **ONLY** the explicit context required for the specific task at hand.
- Context is assembled deterministically through `ContextBuilder` into an immutable `ContextEnvelope`.
- All context assembly adheres to strict `ContextBudget` boundaries.

## Context Envelope Structure (`ContextEnvelope`)
- `taskId`: Task identifier.
- `projectId`: Scoped project identifier.
- `relevantFiles`: List of explicit `FileContext` items (with truncation indicator if exceeding budget).
- `requirements`: Explicit list of functional requirements for this step.
- `references`: List of `ArtifactReference` items (URIs and summaries of artifacts produced by upstream steps).
- `previousDecisions`: Architectural decisions relevant to the step.
- `constraints`: Specific technical, security, or platform constraints.
- `expectedOutput`: Declared output format or schema.
- `selectedMessages`: Last N relevant turns (budgeted, never entire history).
- `selectedMemories`: Curated `MemoryItemContext` entries matching the task domain.
- `tools`: Declared tool specifications.
- `workflowStateSummary`: High-level summary of active workflow stage.

## Context Budgeting (`ContextBudget`)
Default limits enforced by `DefaultContextBuilder`:
- `maxTokens`: 4096 tokens
- `maxFiles`: 5 files
- `maxArtifacts`: 5 artifacts
- `maxMemoryItems`: 5 memory entries
- `maxMessages`: 4 conversation turns
- `maxFileContentChars`: 4000 characters per file

## Artifact-First Collaboration
Instead of passing large conversational logs from step to step, workflow steps produce structured `Artifact` records (e.g. `DesignSpecification`, `CodePatch`, `ImageAnalysis`). Downstream steps receive references to these artifacts via their `ContextEnvelope`, drastically reducing token consumption and reasoning ambiguity.
