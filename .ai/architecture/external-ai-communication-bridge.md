# External AI Communication & Automation Bridge

## Architecture

The External AI Communication Bridge enables an external AI assistant (ChatGPT, Claude, custom external agents) to communicate with running Morph instances through a controlled, authenticated, structured interface.

```
EXTERNAL AI ASSISTANT
        ↓
AUTHENTICATED COMMUNICATION BRIDGE (ExternalCommunicationManager)
        ↓
MORPH REQUEST INBOX (Correlation tracking & Deduplication)
        ↓
Morph Orchestrator / Safe Capability Execution
        ↓
Capability Registry & Security Manager (Authorization Gate)
        ↓
Artifact Store & Persistent State
        ↓
MORPH RESPONSE OUTBOX
        ↓
EXTERNAL AI ASSISTANT
```

## Contracts

- **ExternalTaskEnvelope**: Structured request containing `requestId`, `conversationId`, `projectId`, `taskId`, `source`, `intent`, `instruction`, `contextReferences`, `artifactReferences`, `constraints`, `authorizationScope`, `priority`, `createdAt`, `expirationDeadline`, and `correlationId`.
- **ExternalResultEnvelope**: Machine-readable response containing `requestId`, `taskId`, `status` (`ACCEPTED`, `RUNNING`, `WAITING`, `WAITING_FOR_AUTHORIZATION`, `COMPLETED`, `FAILED`, `CANCELLED`, `EXPIRED`), `resultSummary`, `structuredData`, `artifacts`, `changes`, `testsPassed`, `errors`, `warnings`, and `provenance`.

## Section 39 Automation Scenario Support

Supports safe end-to-end multi-turn automation:
1. `CREATE_PROJECT_NOTE`: Creates and stores a note artifact in `ArtifactStore`, returning its URI and correlation metadata.
2. `APPEND_PROJECT_NOTE`: Correlates the previous task, validates the referenced artifact URI, reads its contents, appends text, and updates the artifact safely.
