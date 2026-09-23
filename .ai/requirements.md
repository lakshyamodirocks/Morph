# Blank AI Host Requirements

## Core Functional Foundations

1. **Modular Capabilities**: Every capability must have an isolated contract, schema, and lifecycle.
2. **Provider Swappability**: Providers must be bindable, replaceable at runtime, and prioritize local vs cloud without refactoring the caller.
3. **Android Security Compliance**: Standard permissions (Camera, Flashlight, Notifications, etc.) and runtime elevation must be handled strictly through declared permission contracts.
4. **Declarative UI IR**: UI modifications must be representable as immutable document structures renderable via Compose.
5. **Workspace Persistence**: The `/workspace` directory structure must be initialized in app-private storage, with robust CRUD and snapshot capabilities.
6. **Audit & Undo Support**: The Operation Engine must record full operation context (Actor, OperationType, Reason, Timestamp, BeforeState, AfterState) to enable state rollback.
7. **Testability**: All core interfaces must be fully verifiable via JVM unit tests and Robolectric without requiring a physical device or emulator.
