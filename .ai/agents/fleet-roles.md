# Specialist Agent Fleet Contracts

## Fleet Architecture Roles

The Blank AI Host defines contracts for a cooperative specialist agent fleet:

1. **Director (`AgentRole.DIRECTOR`)**:
   - Oversees high-level user goals.
   - Deconstructs vague intents into concrete operational milestones.
   - Delegates tasks to the Architect and Specialist agents.

2. **Architect (`AgentRole.ARCHITECT`)**:
   - Analyzes technical requirements, component dependencies, and schema contracts.
   - Designs execution plans, capability requirements, and UI Document changes.

3. **Specialist Agent (`AgentRole.SPECIALIST`)**:
   - Domain-specific knowledge workers (e.g., Code Analyst, Device Automation Specialist, Browser Agent, File Manager).
   - Operates within restricted capability boundaries.

4. **Implementation Agent (`AgentRole.IMPLEMENTATION`)**:
   - Executes concrete workspace operations, file writes, code generation, and UI document updates.
   - Submits operations to the Operation Engine.

5. **Critic / QA Agent (`AgentRole.CRITIC_QA`)**:
   - Reviews plans, outputs, and execution results against the Constitution and Security policies.
   - Validates diffs before committing high-risk operations.
