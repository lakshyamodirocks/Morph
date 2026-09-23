# Morph Agentic Workflow Engine Architecture

## Invariant: Workflow Is a Core Capability
Agentic workflows in Morph are not an ad-hoc loop or an unconstrained autonomous agent. Every workflow execution is strictly governed by:
1. `CapabilityRegistry`: Bound execution providers.
2. `SecurityManager`: Mandatory permission and risk-level authorization gates.
3. `OperationEngine`: Audited, reversible state mutations.
4. `EventBus`: Real-time lifecycle transparency and event ordering.

## Workflow Structure

```
Workflow
├── WorkflowStep (Step 1: Analyze / Plan)
│    └── Task: ModelTask (Planning model) -> Produces Artifact: "plan_spec"
├── WorkflowStep (Step 2: Security Validation)
│    └── Task: Capability (System security scan)
├── WorkflowStep (Step 3: Implementation)
│    ├── DependsOn: [Step 1, Step 2]
│    └── Task: ModelTask (Code generation model consuming "plan_spec")
└── WorkflowStep (Step 4: Human-in-the-Loop Review)
     └── RequiresApproval: true
```

## Core Components
- `Workflow`: High-level graph container with ID, name, initial variables, and ordered steps.
- `WorkflowStep`: Single executable unit supporting:
  - `modelTask`: Model generation task with scoped `ContextEnvelope`.
  - `capabilityId`: Android hardware, workspace, or system capability invocation.
  - `dependsOnStepIds`: Explicit DAG dependency tracking.
  - `condition`: Lambda checking `WorkflowState` for conditional branching.
  - `artifactProducerKey`: Key under which step output is stored as an immutable `Artifact`.
  - `fallbackStepId`: Target step to execute if the primary step fails.
  - `requiresApproval`: Suspends execution to `PAUSED_FOR_APPROVAL` until confirmed.
- `WorkflowState`: Morph-maintained state surviving between steps:
  - `status`: `PENDING`, `RUNNING`, `PAUSED_FOR_APPROVAL`, `COMPLETED`, `FAILED`, `CANCELLED`.
  - `completedStepIds`: Set of executed step IDs.
  - `artifacts`: Map of produced `Artifact` instances.
  - `variables`: Workflow environment state.
  - `history`: Step execution audit records.
- `WorkflowEngine`: Primary coordinator (`DefaultWorkflowEngine`) managing execution, approval resumption, cancellation, and event publishing.
